package com.autodiag.core.actions

sealed interface ActionValue {
    data class BooleanValue(val value: Boolean) : ActionValue
    data class IntegerValue(val value: Int) : ActionValue
    data class EnumValue(val value: String) : ActionValue
}

/** Semantic request only: no CAN frames, payload bytes, ELM commands or scripts. */
data class ActionExecutionRequest(
    val requestId: String,
    val actionId: String,
    val provider: ActionProvider,
    val parameters: Map<String, ActionValue> = emptyMap(),
    val operatorConfirmed: Boolean = false,
    val stateObservedAtMs: Long? = null,
    val stateMaxAgeMs: Long? = null,
    val preconditions: Map<String, ActionValue> = emptyMap(),
    val transportHealthy: Boolean = false
) {
    init {
        require(requestId.isNotBlank()) { "requestId is required" }
        require(actionId.isNotBlank()) { "actionId is required" }
        require(stateMaxAgeMs == null || stateMaxAgeMs >= 0L) { "stateMaxAgeMs must be non-negative" }
    }
}

enum class ActionExecutionStatus { SUCCEEDED, SIMULATED, REJECTED, UNAVAILABLE, FAILED }

data class ActionExecutionResult(
    val requestId: String,
    val actionId: String,
    val provider: ActionProvider,
    val status: ActionExecutionStatus,
    val reason: String,
    val observedState: Map<String, ActionValue> = emptyMap()
)

/** Executors accept semantic actions only; there is deliberately no raw-frame sender. */
interface ActionProviderExecutor {
    val provider: ActionProvider
    suspend fun execute(request: ActionExecutionRequest): ActionExecutionResult
}

/** Exact-provider dispatch with registry, availability, confirmation and parameter validation. */
class ActionExecutionRouter(
    private val registry: ActionRegistry,
    executors: Collection<ActionProviderExecutor>
) {
    private val executorsByProvider = executors.associateBy { it.provider }

    init {
        require(executorsByProvider.size == executors.size) { "only one executor per provider is allowed" }
    }

    suspend fun execute(request: ActionExecutionRequest, nowMs: Long): ActionExecutionResult {
        if (nowMs < 0L) return rejected(request, ActionExecutionStatus.REJECTED, "INVALID_MONOTONIC_TIME")
        val definition = registry.get(request.actionId)
            ?: return rejected(request, ActionExecutionStatus.REJECTED, "ACTION_NOT_REGISTERED")
        if (definition.provider != request.provider) {
            return rejected(request, ActionExecutionStatus.REJECTED, "PROVIDER_MISMATCH")
        }
        if (definition.availability != ActionAvailability.AVAILABLE) {
            return rejected(request, ActionExecutionStatus.UNAVAILABLE, "ACTION_NOT_AVAILABLE")
        }
        if (definition.requiresExplicitConfirmation && !request.operatorConfirmed) {
            return rejected(request, ActionExecutionStatus.REJECTED, "OPERATOR_CONFIRMATION_REQUIRED")
        }
        if (definition.requiresFreshVehicleState) {
            val observedAt = request.stateObservedAtMs
                ?: return rejected(request, ActionExecutionStatus.REJECTED, "VEHICLE_STATE_TIMESTAMP_MISSING")
            val maxAge = request.stateMaxAgeMs
                ?: return rejected(request, ActionExecutionStatus.REJECTED, "VEHICLE_STATE_MAX_AGE_MISSING")
            if (observedAt < 0L || observedAt > nowMs || nowMs - observedAt > maxAge) {
                return rejected(request, ActionExecutionStatus.REJECTED, "VEHICLE_STATE_STALE")
            }
            if (!definition.requiredPreconditions.all { (key, value) -> request.preconditions[key] == value }) {
                return rejected(request, ActionExecutionStatus.REJECTED, "VEHICLE_PRECONDITIONS_NOT_SATISFIED")
            }
            if (!request.transportHealthy) {
                return rejected(request, ActionExecutionStatus.REJECTED, "TRANSPORT_UNHEALTHY")
            }
        }
        val error = validateParameters(definition.parameters, request.parameters)
        if (error != null) return rejected(request, ActionExecutionStatus.REJECTED, error)
        val executor = executorsByProvider[definition.provider]
            ?: return rejected(request, ActionExecutionStatus.UNAVAILABLE, "PROVIDER_NOT_CONNECTED")
        return executor.execute(request)
    }

    private fun validateParameters(
        definitions: List<ActionParameter>,
        values: Map<String, ActionValue>
    ): String? {
        val byKey = definitions.associateBy { it.key }
        if (values.keys.any { it !in byKey }) return "UNKNOWN_PARAMETER"
        for (definition in definitions) {
            val value = values[definition.key]
            if (value == null) {
                if (definition.required) return "REQUIRED_PARAMETER_MISSING:" + definition.key
                continue
            }
            val valid = when {
                definition is ActionParameter.BooleanValue && value is ActionValue.BooleanValue -> true
                definition is ActionParameter.IntegerRange && value is ActionValue.IntegerValue ->
                    definition.accepts(value.value)
                definition is ActionParameter.EnumValue && value is ActionValue.EnumValue ->
                    definition.accepts(value.value)
                else -> false
            }
            if (!valid) return "INVALID_PARAMETER:" + definition.key
        }
        return null
    }

    private fun rejected(
        request: ActionExecutionRequest,
        status: ActionExecutionStatus,
        reason: String
    ) = ActionExecutionResult(
        requestId = request.requestId,
        actionId = request.actionId,
        provider = request.provider,
        status = status,
        reason = reason
    )
}

/** Explicitly simulator-only; this implementation has no vehicle transport dependency. */
class SimulatorActionExecutor : ActionProviderExecutor {
    override val provider: ActionProvider = ActionProvider.LOCAL_ANDROID

    override suspend fun execute(request: ActionExecutionRequest) = ActionExecutionResult(
        requestId = request.requestId,
        actionId = request.actionId,
        provider = provider,
        status = ActionExecutionStatus.SIMULATED,
        reason = "SIMULATOR_ONLY_NO_HARDWARE_IO"
    )
}
