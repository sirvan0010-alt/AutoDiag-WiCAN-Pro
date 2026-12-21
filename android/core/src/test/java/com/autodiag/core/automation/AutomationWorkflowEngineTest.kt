package com.autodiag.core.automation

import com.autodiag.core.actions.ActionExecutionStatus
import com.autodiag.core.actions.ActionExecutionResult
import com.autodiag.core.actions.ActionProvider
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

class AutomationWorkflowEngineTest {
    @Test
    fun delayThenFreshSignalAndConfirmationProduceTypedAction() {
        val workflow = AutomationWorkflow(
            id = "rear-trunk-delay",
            enabled = true,
            steps = listOf(
                AutomationWorkflowStep.Delay(5_000),
                AutomationWorkflowStep.RequireSignal("vehicle.parked", ComparisonOperator.EQ, 1.0, 2_000),
                AutomationWorkflowStep.RequireOperatorConfirmation,
                AutomationWorkflowStep.Execute(
                    ActionExecutionTemplate("tesla.trunk.rear.close", ActionProvider.TESLA_FLEET_API)
                )
            )
        )
        val engine = AutomationWorkflowEngine()
        engine.start(workflow, "run-1", 10_000)
        assertEquals(WorkflowRunStatus.WAITING, engine.advance("run-1", 10_000).status)
        assertEquals(WorkflowRunStatus.WAITING, engine.advance("run-1", 14_999).status)
        val signals = listOf(SemanticSignal("vehicle.parked", 1.0, timestampMs = 14_900))
        assertEquals(
            WorkflowRunStatus.WAITING_FOR_CONFIRMATION,
            engine.advance("run-1", 15_000, signals).status
        )
        val ready = engine.advance("run-1", 15_001, signals, operatorConfirmed = true)
        assertEquals(WorkflowRunStatus.ACTION_READY, ready.status)
        assertNotNull(ready.pendingAction)
    }

    @Test
    fun staleSignalFailsClosedAndCancelStopsDelay() {
        val workflow = AutomationWorkflow(
            id = "guarded",
            enabled = true,
            steps = listOf(
                AutomationWorkflowStep.Delay(1_000),
                AutomationWorkflowStep.RequireSignal("vehicle.parked", ComparisonOperator.EQ, 1.0, 100)
            )
        )
        val engine = AutomationWorkflowEngine()
        engine.start(workflow, "run-2", 1_000)
        engine.advance("run-2", 1_000)
        val cancelled = engine.cancel("run-2")
        assertEquals(WorkflowRunStatus.CANCELLED, cancelled.status)

        engine.start(workflow, "run-3", 1_000)
        engine.advance("run-3", 1_000)
        val failed = engine.advance(
            "run-3",
            2_000,
            listOf(SemanticSignal("vehicle.parked", 1.0, timestampMs = 1_000))
        )
        assertEquals(WorkflowRunStatus.FAILED, failed.status)
    }

    @Test
    fun actionCompletionMustMatchPendingRequest() {
        val workflow = AutomationWorkflow(
            id = "action",
            enabled = true,
            steps = listOf(AutomationWorkflowStep.Execute(
                ActionExecutionTemplate("local.report.create", ActionProvider.LOCAL_ANDROID)
            ))
        )
        val engine = AutomationWorkflowEngine()
        engine.start(workflow, "run-4", 1)
        val ready = engine.advance("run-4", 1)
        val request = assertNotNull(ready.pendingAction)
        val complete = engine.completeAction(
            "run-4",
            ActionExecutionResult(
                requestId = request.requestId,
                actionId = request.actionId,
                provider = request.provider,
                status = ActionExecutionStatus.SIMULATED,
                reason = "test"
            )
        )
        assertEquals(WorkflowRunStatus.COMPLETED, engine.advance("run-4", 2).status)
        assertEquals(WorkflowRunStatus.RUNNING, complete.status)
    }
}
