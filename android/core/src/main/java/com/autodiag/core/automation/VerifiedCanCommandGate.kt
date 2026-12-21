package com.autodiag.core.automation

/**
 * Verification level for a semantic vehicle command.
 *
 * Only APPROVED_FOR_TX can pass the policy gate. Earlier states are evidence
 * collection states, not permission to transmit.
 */
enum class CanCommandVerification {
    UNKNOWN,
    OBSERVED,
    DECODED,
    BENCH_VERIFIED,
    VEHICLE_VERIFIED,
    APPROVED_FOR_TX
}

enum class CanBusChannel {
    HIGH_SPEED_CAN,
    MEDIUM_SPEED_CAN,
    CAN_3,
    SINGLE_WIRE_CAN,
    UNKNOWN
}

/** Narrow applicability scope; do not store a complete VIN here. */
data class CanVehicleScope(
    val make: String,
    val model: String,
    val modelYear: Int,
    val vinPrefix: String,
    val softwareVersion: String
) {
    fun matches(identity: CanVehicleIdentity): Boolean =
        make.equals(identity.make, ignoreCase = true) &&
            model.equals(identity.model, ignoreCase = true) &&
            modelYear == identity.modelYear &&
            vinPrefix.equals(identity.vinPrefix, ignoreCase = true) &&
            softwareVersion == identity.softwareVersion
}

data class CanVehicleIdentity(
    val make: String,
    val model: String,
    val modelYear: Int,
    val vinPrefix: String,
    val softwareVersion: String
)

/**
 * Evidence for one semantic action. Deliberately contains no CAN identifier,
 * DLC or payload bytes: those belong in a separately reviewed transport
 * implementation and must never be supplied by UI or automation rules.
 */
data class VerifiedCanCommandDefinition(
    val actionId: String,
    val verification: CanCommandVerification,
    val vehicleScope: CanVehicleScope,
    val bus: CanBusChannel,
    val bitrate: Int,
    val sourceUri: String,
    val sourceRevision: String,
    val readBackSignalId: String,
    val safetyReviewId: String
)

data class CanCommandIntent(
    val actionId: String,
    val requestId: String,
    val vehicle: CanVehicleIdentity,
    val preconditionsFresh: Boolean,
    val preconditionsSatisfied: Boolean,
    val operatorConfirmed: Boolean,
    val txModeExplicitlyEnabled: Boolean,
    val transportHealthy: Boolean
)

data class CanCommandDecision(
    val allowed: Boolean,
    val reason: String
)

/**
 * Policy-only gate. It does not send CAN traffic and exposes no raw-frame API.
 *
 * A real transport must remain behind a separate provider which accepts only
 * a gate-approved semantic action and resolves its own reviewed definition.
 */
class VerifiedCanCommandGate internal constructor(
    definitions: Collection<VerifiedCanCommandDefinition>,
    private val minimumIntervalMs: Long = 1_000L,
    private val maxRememberedRequestIds: Int = 4_096
) {
    private val definitionsById = definitions.associateBy { it.actionId }
    private val consumedRequestIds = LinkedHashSet<String>()
    private val lastAcceptedAtByAction = mutableMapOf<String, Long>()

    init {
        require(minimumIntervalMs >= 0L) { "minimumIntervalMs must be non-negative" }
        require(maxRememberedRequestIds > 0) { "maxRememberedRequestIds must be positive" }
        require(definitionsById.size == definitions.size) { "CAN action IDs must be unique" }
        definitions.forEach(::validateDefinition)
    }

    @Synchronized
    fun authorize(intent: CanCommandIntent, nowMs: Long): CanCommandDecision {
        val definition = definitionsById[intent.actionId]
            ?: return deny("COMMAND_NOT_REGISTERED")

        if (intent.requestId.isBlank()) return deny("REQUEST_ID_REQUIRED")
        if (intent.requestId in consumedRequestIds) return deny("DUPLICATE_REQUEST")
        if (!definition.vehicleScope.matches(intent.vehicle)) return deny("VEHICLE_SCOPE_MISMATCH")
        if (definition.verification != CanCommandVerification.APPROVED_FOR_TX) {
            return deny("COMMAND_NOT_APPROVED_FOR_TX")
        }
        if (definition.bus == CanBusChannel.UNKNOWN || definition.bitrate <= 0) {
            return deny("BUS_CONFIGURATION_UNVERIFIED")
        }
        if (!definition.sourceUri.startsWith("https://") || definition.sourceRevision.isBlank()) {
            return deny("EVIDENCE_PROVENANCE_INCOMPLETE")
        }
        if (definition.readBackSignalId.isBlank() || definition.safetyReviewId.isBlank()) {
            return deny("READBACK_OR_SAFETY_REVIEW_MISSING")
        }
        if (!intent.preconditionsFresh) return deny("PRECONDITIONS_STALE")
        if (!intent.preconditionsSatisfied) return deny("PRECONDITIONS_NOT_SATISFIED")
        if (!intent.operatorConfirmed) return deny("OPERATOR_CONFIRMATION_REQUIRED")
        if (!intent.txModeExplicitlyEnabled) return deny("TX_MODE_NOT_EXPLICITLY_ENABLED")
        if (!intent.transportHealthy) return deny("TRANSPORT_UNHEALTHY")
        if (nowMs < 0L) return deny("INVALID_MONOTONIC_TIME")

        val previous = lastAcceptedAtByAction[intent.actionId]
        if (previous != null && nowMs - previous < minimumIntervalMs) {
            return deny("ACTION_RATE_LIMITED")
        }

        // Consume only after all checks pass. This is a policy reservation,
        // not evidence that a command was transmitted or executed.
        consumedRequestIds += intent.requestId
        while (consumedRequestIds.size > maxRememberedRequestIds) {
            consumedRequestIds.remove(consumedRequestIds.first())
        }
        lastAcceptedAtByAction[intent.actionId] = nowMs
        return CanCommandDecision(true, "POLICY_APPROVED_NOT_EXECUTED")
    }

    companion object {
        /** Public construction is fail-closed: no command definitions are approved in this build. */
        fun createDefault(): VerifiedCanCommandGate = VerifiedCanCommandGate(emptyList())
    }

    private fun validateDefinition(definition: VerifiedCanCommandDefinition) {
        require(definition.actionId.isNotBlank()) { "actionId must not be blank" }
        require(definition.vehicleScope.make.isNotBlank()) { "vehicle make is required" }
        require(definition.vehicleScope.model.isNotBlank()) { "vehicle model is required" }
        require(definition.vehicleScope.modelYear > 0) { "model year must be positive" }
        require(definition.vehicleScope.vinPrefix.isNotBlank()) { "VIN prefix scope is required" }
        require(definition.vehicleScope.softwareVersion.isNotBlank()) { "software scope is required" }
    }

    private fun deny(reason: String) = CanCommandDecision(false, reason)
}
