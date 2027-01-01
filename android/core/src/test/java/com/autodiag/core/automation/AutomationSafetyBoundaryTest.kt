package com.autodiag.core.automation

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

class AutomationSafetyBoundaryTest {
    @Test
    fun writeCommandCannotTriggerEvenWhenRuleAndConditionsAreEnabled() {
        val rule = AutomationRule(
            id = "unverified-can-candidate",
            enabled = true,
            triggerSignalId = "can.candidate.0x123",
            triggerOperator = ComparisonOperator.EQ,
            triggerThreshold = 1.0,
            action = AutomationAction("send-candidate", AutomationPolicy.WRITE_COMMAND)
        )
        val result = AutomationRuleEvaluator.evaluate(
            rule,
            listOf(SemanticSignal("can.candidate.0x123", 1.0, source = "unverified CAN mining candidate"))
        )
        assertFalse(result.triggered)
        assertEquals("WRITE_COMMAND_REQUIRES_SEPARATE_SAFETY_GATE", result.reason)
    }

    @Test
    fun automationRulesRemainDisabledByDefault() {
        val rule = AutomationRule(
            id = "default-disabled",
            triggerSignalId = "vehicle.speed",
            triggerOperator = ComparisonOperator.GT,
            triggerThreshold = 0.0,
            action = AutomationAction("notify")
        )
        assertFalse(rule.enabled)
        assertEquals(AutomationPolicy.READ_LOG_ANALYZE, rule.action.policy)
    }
}
