package com.autodiag.core.automation

import com.autodiag.core.actions.ActionExecutionRequest
import com.autodiag.core.actions.ActionExecutionResult
import com.autodiag.core.actions.ActionExecutionStatus
import com.autodiag.core.actions.ActionProvider
import com.autodiag.core.actions.ActionValue

data class ActionExecutionTemplate(
    val actionId: String,
    val provider: ActionProvider,
    val parameters: Map<String, ActionValue> = emptyMap()
) {
    init { require(actionId.isNotBlank()) }
}

sealed interface AutomationWorkflowStep {
    data class Delay(val durationMs: Long) : AutomationWorkflowStep {
        init { require(durationMs in 1..86_400_000L) }
    }
    data class RequireSignal(
        val signalId: String,
        val operator: ComparisonOperator,
        val threshold: Double,
        val maxAgeMs: Long
    ) : AutomationWorkflowStep {
        init {
            require(signalId.isNotBlank())
            require(threshold.isFinite())
            require(maxAgeMs >= 0L)
        }
    }
    data class RequirePrecondition(
        val key: String,
        val expectedValue: ActionValue,
        val maxAgeMs: Long
    ) : AutomationWorkflowStep {
        init {
            require(key.isNotBlank())
            require(maxAgeMs >= 0L)
        }
    }
    data object RequireTransportHealthy : AutomationWorkflowStep
    data object RequireOperatorConfirmation : AutomationWorkflowStep
    data class Execute(val action: ActionExecutionTemplate) : AutomationWorkflowStep
}

data class WorkflowPreconditionSignal(
    val key: String,
    val value: ActionValue,
    val timestampMs: Long
) {
    init {
        require(key.isNotBlank())
        require(timestampMs >= 0L)
    }
}

data class AutomationWorkflow(
    val id: String,
    val version: Int = 1,
    val enabled: Boolean = false,
    val steps: List<AutomationWorkflowStep>
) {
    init {
        require(id.isNotBlank())
        require(version >= 1)
        require(steps.isNotEmpty())
    }
}

enum class WorkflowRunStatus {
    RUNNING,
    WAITING,
    WAITING_FOR_CONFIRMATION,
    ACTION_READY,
    COMPLETED,
    CANCELLED,
    FAILED
}

data class WorkflowRunSnapshot(
    val runId: String,
    val workflowId: String,
    val workflowVersion: Int,
    val stepIndex: Int,
    val status: WorkflowRunStatus,
    val dueAtMs: Long? = null,
    val pendingAction: ActionExecutionRequest? = null,
    val failureReason: String? = null
)

/**
 * Deterministic, in-memory ordered workflow runtime.
 * It only emits typed semantic action requests; callers must pass them through
 * ActionExecutionRouter. It has no transport or CAN dependency.
 */
class AutomationWorkflowEngine {
    private data class Run(
        val workflow: AutomationWorkflow,
        var stepIndex: Int = 0,
        var status: WorkflowRunStatus = WorkflowRunStatus.RUNNING,
        var dueAtMs: Long? = null,
        var pendingAction: ActionExecutionRequest? = null,
        var failureReason: String? = null,
        var operatorConfirmed: Boolean = false,
        val preconditions: MutableMap<String, ActionValue> = mutableMapOf(),
        val preconditionFreshness: MutableMap<String, Pair<Long, Long>> = mutableMapOf(),
        var transportHealthyRequired: Boolean = false
    )

    private val runs = mutableMapOf<String, Run>()

    @Synchronized
    fun start(workflow: AutomationWorkflow, runId: String, nowMs: Long): WorkflowRunSnapshot {
        require(runId.isNotBlank())
        require(nowMs >= 0L)
        require(workflow.enabled) { "WORKFLOW_DISABLED" }
        require(runId !in runs) { "DUPLICATE_RUN_ID" }
        val run = Run(workflow)
        runs[runId] = run
        return snapshot(runId, run)
    }

    @Synchronized
    fun advance(
        runId: String,
        nowMs: Long,
        signals: List<SemanticSignal> = emptyList(),
        operatorConfirmed: Boolean = false,
        preconditionSignals: List<WorkflowPreconditionSignal> = emptyList(),
        transportHealthy: Boolean = false
    ): WorkflowRunSnapshot {
        require(nowMs >= 0L)
        val run = runs[runId] ?: throw IllegalArgumentException("UNKNOWN_RUN")
        if (run.status in setOf(
                WorkflowRunStatus.COMPLETED,
                WorkflowRunStatus.CANCELLED,
                WorkflowRunStatus.FAILED
            )
        ) return snapshot(runId, run)
        if (run.pendingAction != null) {
            run.status = WorkflowRunStatus.ACTION_READY
            return snapshot(runId, run)
        }

        while (run.stepIndex < run.workflow.steps.size) {
            when (val step = run.workflow.steps[run.stepIndex]) {
                is AutomationWorkflowStep.Delay -> {
                    val due = run.dueAtMs
                    if (due == null) {
                        run.dueAtMs = try { Math.addExact(nowMs, step.durationMs) } catch (_: ArithmeticException) {
                            run.status = WorkflowRunStatus.FAILED
                            run.failureReason = "DELAY_OVERFLOW"
                            return snapshot(runId, run)
                        }
                        run.status = WorkflowRunStatus.WAITING
                        return snapshot(runId, run)
                    }
                    if (nowMs < due) {
                        run.status = WorkflowRunStatus.WAITING
                        return snapshot(runId, run)
                    }
                    run.dueAtMs = null
                    run.stepIndex++
                }
                is AutomationWorkflowStep.RequireSignal -> {
                    val signal = signals.filter { it.id == step.signalId }.maxByOrNull { it.timestampMs }
                    if (signal == null || signal.value == null || !signal.value.isFinite() ||
                        signal.timestampMs > nowMs ||
                        nowMs - signal.timestampMs > step.maxAgeMs ||
                        !compare(signal.value, step.operator, step.threshold)
                    ) {
                        run.status = WorkflowRunStatus.FAILED
                        run.failureReason = "REQUIRED_SIGNAL_MISSING_STALE_OR_UNSATISFIED:" + step.signalId
                        return snapshot(runId, run)
                    }
                    run.stepIndex++
                }
                is AutomationWorkflowStep.RequirePrecondition -> {
                    val signal = preconditionSignals.filter { it.key == step.key }
                        .maxByOrNull { it.timestampMs }
                    if (signal == null || signal.value != step.expectedValue ||
                        signal.timestampMs > nowMs || nowMs - signal.timestampMs > step.maxAgeMs
                    ) {
                        run.status = WorkflowRunStatus.FAILED
                        run.failureReason = "REQUIRED_PRECONDITION_MISSING_STALE_OR_UNSATISFIED:" + step.key
                        return snapshot(runId, run)
                    }
                    val deadline = try {
                        Math.addExact(signal.timestampMs, step.maxAgeMs)
                    } catch (_: ArithmeticException) {
                        run.status = WorkflowRunStatus.FAILED
                        run.failureReason = "PRECONDITION_DEADLINE_OVERFLOW:" + step.key
                        return snapshot(runId, run)
                    }
                    run.preconditions[step.key] = signal.value
                    run.preconditionFreshness[step.key] = signal.timestampMs to deadline
                    run.stepIndex++
                }
                AutomationWorkflowStep.RequireTransportHealthy -> {
                    if (!transportHealthy) {
                        run.status = WorkflowRunStatus.FAILED
                        run.failureReason = "TRANSPORT_UNHEALTHY"
                        return snapshot(runId, run)
                    }
                    run.transportHealthyRequired = true
                    run.stepIndex++
                }
                AutomationWorkflowStep.RequireOperatorConfirmation -> {
                    if (!operatorConfirmed) {
                        run.status = WorkflowRunStatus.WAITING_FOR_CONFIRMATION
                        return snapshot(runId, run)
                    }
                    run.operatorConfirmed = true
                    run.stepIndex++
                }
                is AutomationWorkflowStep.Execute -> {
                    if (run.transportHealthyRequired && !transportHealthy) {
                        run.status = WorkflowRunStatus.FAILED
                        run.failureReason = "TRANSPORT_UNHEALTHY_AT_ACTION_TIME"
                        return snapshot(runId, run)
                    }
                    val action = step.action
                    val observedAt = run.preconditionFreshness.values.minOfOrNull { it.first }
                    val deadline = run.preconditionFreshness.values.minOfOrNull { it.second }
                    if (deadline != null && nowMs > deadline) {
                        run.status = WorkflowRunStatus.FAILED
                        run.failureReason = "PRECONDITION_EXPIRED_BEFORE_ACTION"
                        return snapshot(runId, run)
                    }
                    val effectiveMaxAge = if (observedAt != null && deadline != null) deadline - observedAt else null
                    run.pendingAction = ActionExecutionRequest(
                        requestId = runId + ":" + run.stepIndex,
                        actionId = action.actionId,
                        provider = action.provider,
                        parameters = action.parameters,
                        operatorConfirmed = run.operatorConfirmed || operatorConfirmed,
                        stateObservedAtMs = observedAt,
                        stateMaxAgeMs = effectiveMaxAge,
                        preconditions = run.preconditions.toMap(),
                        transportHealthy = transportHealthy
                    )
                    run.status = WorkflowRunStatus.ACTION_READY
                    return snapshot(runId, run)
                }
            }
        }
        run.status = WorkflowRunStatus.COMPLETED
        return snapshot(runId, run)
    }

    @Synchronized
    fun completeAction(runId: String, result: ActionExecutionResult): WorkflowRunSnapshot {
        val run = runs[runId] ?: throw IllegalArgumentException("UNKNOWN_RUN")
        val expected = run.pendingAction ?: throw IllegalStateException("NO_PENDING_ACTION")
        require(result.requestId == expected.requestId && result.actionId == expected.actionId &&
            result.provider == expected.provider) { "ACTION_RESULT_MISMATCH" }
        if (result.status != ActionExecutionStatus.SUCCEEDED &&
            result.status != ActionExecutionStatus.SIMULATED
        ) {
            run.status = WorkflowRunStatus.FAILED
            run.failureReason = "ACTION_FAILED:" + result.reason
            run.pendingAction = null
            return snapshot(runId, run)
        }
        run.pendingAction = null
        run.stepIndex++
        run.status = WorkflowRunStatus.RUNNING
        return snapshot(runId, run)
    }

    @Synchronized
    fun cancel(runId: String): WorkflowRunSnapshot {
        val run = runs[runId] ?: throw IllegalArgumentException("UNKNOWN_RUN")
        if (run.status !in setOf(WorkflowRunStatus.COMPLETED, WorkflowRunStatus.FAILED)) {
            run.pendingAction = null
            run.dueAtMs = null
            run.status = WorkflowRunStatus.CANCELLED
        }
        return snapshot(runId, run)
    }

    @Synchronized
    fun get(runId: String): WorkflowRunSnapshot? = runs[runId]?.let { snapshot(runId, it) }

    private fun snapshot(runId: String, run: Run) = WorkflowRunSnapshot(
        runId = runId,
        workflowId = run.workflow.id,
        workflowVersion = run.workflow.version,
        stepIndex = run.stepIndex,
        status = run.status,
        dueAtMs = run.dueAtMs,
        pendingAction = run.pendingAction,
        failureReason = run.failureReason
    )

    private fun compare(value: Double, operator: ComparisonOperator, threshold: Double): Boolean =
        when (operator) {
            ComparisonOperator.LT -> value < threshold
            ComparisonOperator.LTE -> value <= threshold
            ComparisonOperator.GT -> value > threshold
            ComparisonOperator.GTE -> value >= threshold
            ComparisonOperator.EQ -> value == threshold
            ComparisonOperator.NEQ -> value != threshold
        }
}
