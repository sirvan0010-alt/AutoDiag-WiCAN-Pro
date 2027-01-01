package com.autodiag.core.control

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

enum class VehicleActionProviderKind { TESLA_FLEET_API, VERIFIED_CAN }

data class VehicleActionDefinition(
    val actionId: String,
    val vehicleScope: String,
    val definitionRevision: String,
    val verificationEvidenceId: String,
    val providerKind: VehicleActionProviderKind,
    val timeoutMs: Long = 5_000L,
    val minimumIntervalMs: Long = 2_000L
) {
    init {
        require(actionId.isNotBlank())
        require(vehicleScope.isNotBlank())
        require(definitionRevision.isNotBlank())
        require(verificationEvidenceId.isNotBlank())
        require(timeoutMs in 1L..30_000L)
        require(minimumIntervalMs >= 0L)
    }
}

data class VehicleActionAuthorization(
    val userOptIn: Boolean,
    val confirmationId: String,
    val issuedAtEpochMs: Long,
    val expiresAtEpochMs: Long
) {
    init {
        require(confirmationId.isNotBlank())
        require(issuedAtEpochMs >= 0L)
        require(expiresAtEpochMs > issuedAtEpochMs)
    }
}

data class VehicleActionPreconditionSnapshot(
    val accepted: Boolean,
    val observedAtEpochMs: Long,
    val reason: String
) {
    init {
        require(observedAtEpochMs >= 0L)
        require(reason.isNotBlank())
    }
}

data class VehicleActionRequest(
    val actionId: String,
    val vehicleScope: String,
    val definitionRevision: String,
    val evidenceId: String,
    val idempotencyKey: String,
    val authorization: VehicleActionAuthorization
) {
    init {
        require(actionId.isNotBlank())
        require(vehicleScope.isNotBlank())
        require(definitionRevision.isNotBlank())
        require(evidenceId.isNotBlank())
        require(idempotencyKey.isNotBlank())
    }
}

data class VehicleActionReceipt(
    val actionId: String,
    val providerId: String,
    val completedAtEpochMs: Long,
    val resultingStateEvidenceId: String
)

interface VehicleActionProvider {
    val providerId: String
    val kind: VehicleActionProviderKind
    val supportedActionIds: Set<String>

    suspend fun execute(request: VehicleActionRequest): Result<VehicleActionReceipt>
}

data class VehicleActionAuditEvent(
    val actionId: String,
    val providerId: String?,
    val idempotencyKey: String,
    val timestampEpochMs: Long,
    val outcome: String,
    val reason: String
)

/**
 * Fail-closed dispatcher for reviewed semantic actions. It accepts no CAN
 * identifier, payload, captured frame or arbitrary command string.
 *
 * The in-memory idempotency/rate-limit state is process-local; production
 * providers must add durable state and their own transport-bound safeguards.
 */
class VehicleActionDispatcher(
    definitions: List<VehicleActionDefinition>,
    providers: List<VehicleActionProvider>,
    private val nowEpochMs: () -> Long,
    private val readPreconditions: (VehicleActionDefinition) -> VehicleActionPreconditionSnapshot,
    private val auditSink: (VehicleActionAuditEvent) -> Unit = {}
) {
    private val definitionsById = definitions.associateBy { it.actionId }
    private val providersByKind = providers.associateBy { it.kind }
    private val mutex = Mutex()
    private val consumedKeys = mutableSetOf<String>()
    private val lastExecutionByAction = mutableMapOf<String, Long>()

    init {
        require(definitionsById.size == definitions.size) { "Action IDs must be unique" }
        require(providersByKind.size == providers.size) { "Only one provider per provider kind is allowed" }
        require(providers.all { it.providerId.isNotBlank() && it.supportedActionIds.isNotEmpty() })
        definitions.forEach { definition ->
            val provider = providersByKind[definition.providerKind]
            require(provider == null || definition.actionId in provider.supportedActionIds) {
                "Provider does not declare support for ${definition.actionId}"
            }
        }
    }

    suspend fun execute(request: VehicleActionRequest): Result<VehicleActionReceipt> =
        mutex.withLock {
            val now = nowEpochMs()
            val definition = definitionsById[request.actionId]
                ?: return@withLock reject(request, now, "ACTION_NOT_ALLOWLISTED")
            val provider = providersByKind[definition.providerKind]
                ?: return@withLock reject(request, now, "PROVIDER_UNAVAILABLE")
            if (request.actionId !in provider.supportedActionIds) {
                return@withLock reject(request, now, "PROVIDER_ACTION_UNSUPPORTED", provider.providerId)
            }
            if (request.vehicleScope != definition.vehicleScope ||
                request.definitionRevision != definition.definitionRevision ||
                request.evidenceId != definition.verificationEvidenceId
            ) {
                return@withLock reject(request, now, "VEHICLE_OR_DEFINITION_SCOPE_MISMATCH", provider.providerId)
            }
            if (request.authorization.userOptIn.not()) {
                return@withLock reject(request, now, "USER_OPT_IN_REQUIRED", provider.providerId)
            }
            if (request.authorization.issuedAtEpochMs > now ||
                request.authorization.expiresAtEpochMs <= now
            ) {
                return@withLock reject(request, now, "AUTHORIZATION_EXPIRED_OR_INVALID", provider.providerId)
            }
            if (request.idempotencyKey in consumedKeys) {
                return@withLock reject(request, now, "DUPLICATE_OR_UNCERTAIN_REQUEST", provider.providerId)
            }
            val lastExecution = lastExecutionByAction[request.actionId]
            if (lastExecution != null && now - lastExecution < definition.minimumIntervalMs) {
                return@withLock reject(request, now, "ACTION_RATE_LIMITED", provider.providerId)
            }

            val preconditions = try {
                readPreconditions(definition)
            } catch (failure: Exception) {
                return@withLock reject(request, now, "PRECONDITION_READ_FAILED", provider.providerId)
            }
            if (!preconditions.accepted ||
                preconditions.observedAtEpochMs > now ||
                now - preconditions.observedAtEpochMs > 2_000L
            ) {
                return@withLock reject(request, now, "PRECONDITION_FAILED_OR_STALE", provider.providerId)
            }

            // Consume before dispatch. Timeout or transport uncertainty must never
            // cause an automatic retry of a possibly executed vehicle action.
            consumedKeys += request.idempotencyKey
            lastExecutionByAction[request.actionId] = now
            try {
                val result = withTimeout(definition.timeoutMs) { provider.execute(request) }
                val receipt = result.getOrNull()
                if (receipt != null &&
                    receipt.actionId == request.actionId &&
                    receipt.providerId == provider.providerId &&
                    receipt.resultingStateEvidenceId.isNotBlank() &&
                    receipt.completedAtEpochMs >= 0L
                ) {
                    audit(request, provider.providerId, nowEpochMs(), "COMPLETED", "PROVIDER_RETURNED_VALID_RECEIPT")
                    result
                } else {
                    audit(
                        request,
                        provider.providerId,
                        nowEpochMs(),
                        "FAILED_UNCERTAIN",
                        if (result.isFailure) "PROVIDER_REPORTED_FAILURE_NO_RETRY" else "INVALID_PROVIDER_RECEIPT_NO_RETRY"
                    )
                    Result.failure(
                        result.exceptionOrNull()
                            ?: IllegalStateException("Provider receipt did not match the requested action")
                    )
                }
            } catch (timeout: TimeoutCancellationException) {
                audit(request, provider.providerId, nowEpochMs(), "FAILED_UNCERTAIN", "TIMEOUT_NO_RETRY")
                Result.failure(timeout)
            } catch (cancelled: CancellationException) {
                audit(request, provider.providerId, nowEpochMs(), "FAILED_UNCERTAIN", "CANCELLED_NO_RETRY")
                throw cancelled
            } catch (failure: Exception) {
                audit(request, provider.providerId, nowEpochMs(), "FAILED_UNCERTAIN", "PROVIDER_EXCEPTION_NO_RETRY")
                Result.failure(failure)
            }
        }

    private fun reject(
        request: VehicleActionRequest,
        timestamp: Long,
        reason: String,
        providerId: String? = null
    ): Result<VehicleActionReceipt> {
        audit(request, providerId, timestamp, "REJECTED", reason)
        return Result.failure(IllegalStateException(reason))
    }

    private fun audit(
        request: VehicleActionRequest,
        providerId: String?,
        timestamp: Long,
        outcome: String,
        reason: String
    ) {
        runCatching {
            auditSink(
                VehicleActionAuditEvent(
                actionId = request.actionId,
                providerId = providerId,
                idempotencyKey = request.idempotencyKey,
                timestampEpochMs = timestamp,
                outcome = outcome,
                    reason = reason
                )
            )
        }
    }
}
