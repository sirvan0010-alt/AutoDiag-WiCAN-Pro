package com.autodiag.core.automation

// CI regression fixture: a re-trigger must occur after the configured cooldown.

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class AutomationSessionTest {
    @Test
    fun notifyRuleIsEdgeAndCooldownLimited() {
        val rule = AutomationRule(
            id = "battery.low.notify",
            triggerSignalId = "battery.usable_soc",
            triggerOperator = ComparisonOperator.LTE,
            triggerThreshold = 20.0,
            action = AutomationAction("lowBattery", AutomationPolicy.NOTIFY_ALERT),
            enabled = true
        )
        val session = AutomationSession(listOf(rule), cooldownMs = 60_000)
        val low = { t: Long -> ReplaySample(t, listOf(SemanticSignal("battery.usable_soc", 15.0, timestampMs = t))) }
        val high = { t: Long -> ReplaySample(t, listOf(SemanticSignal("battery.usable_soc", 30.0, timestampMs = t))) }
        assertEquals(1, session.process(low(100_000)).size)
        assertEquals(0, session.process(low(110_000)).size)
        assertEquals(0, session.process(high(120_000)).size)
        assertEquals(1, session.process(low(170_000)).size)
    }

    @Test
    fun resetClearsEdgeAndCooldownState() {
        val rule = AutomationRule(
            id = "battery.low.notify",
            triggerSignalId = "battery.usable_soc",
            triggerOperator = ComparisonOperator.LTE,
            triggerThreshold = 20.0,
            action = AutomationAction("lowBattery", AutomationPolicy.NOTIFY_ALERT),
            enabled = true
        )
        val session = AutomationSession(listOf(rule), cooldownMs = 60_000)
        val sample = { t: Long -> ReplaySample(t, listOf(SemanticSignal("battery.usable_soc", 15.0, timestampMs = t))) }
        assertEquals(1, session.process(sample(100_000)).size)
        session.reset()
        assertEquals(1, session.process(sample(110_000)).size)
    }

    @Test
    fun staleSignalIsRejectedBeforeTriggerEvaluation() {
        val rule = AutomationRule(
            id = "battery.low.notify",
            triggerSignalId = "battery.usable_soc",
            triggerOperator = ComparisonOperator.LTE,
            triggerThreshold = 20.0,
            action = AutomationAction("lowBattery", AutomationPolicy.NOTIFY_ALERT),
            enabled = true
        )
        val session = AutomationSession(listOf(rule), maxSignalAgeMs = 30_000)
        val stale = ReplaySample(
            100_000,
            listOf(SemanticSignal("battery.usable_soc", 15.0, timestampMs = 60_000))
        )
        assertEquals(0, session.process(stale).size)
    }

    @Test
    fun duplicateRuleIdsAreRejected() {
        val rule = AutomationRule(
            id = "duplicate",
            triggerSignalId = "battery.usable_soc",
            triggerOperator = ComparisonOperator.LTE,
            triggerThreshold = 20.0,
            action = AutomationAction("notify", AutomationPolicy.NOTIFY_ALERT)
        )
        assertFailsWith<IllegalArgumentException> {
            AutomationSession(listOf(rule, rule))
        }
    }

    @Test
    fun debounceRequiresContinuousSatisfiedWindow() {
        val rule = AutomationRule(
            id = "battery.low.debounced",
            triggerSignalId = "battery.usable_soc",
            triggerOperator = ComparisonOperator.LTE,
            triggerThreshold = 20.0,
            action = AutomationAction("lowBattery", AutomationPolicy.NOTIFY_ALERT),
            enabled = true,
            debounceMs = 5_000L
        )
        val session = AutomationSession(listOf(rule))
        val low = { t: Long -> ReplaySample(t, listOf(SemanticSignal("battery.usable_soc", 15.0, timestampMs = t))) }
        val high = { t: Long -> ReplaySample(t, listOf(SemanticSignal("battery.usable_soc", 30.0, timestampMs = t))) }

        assertEquals(0, session.process(low(100_000L)).size)
        assertEquals("DEBOUNCE_PENDING", session.auditHistory.snapshot().last().outcome)
        assertEquals(0, session.process(high(102_000L)).size)
        assertEquals(0, session.process(low(103_000L)).size)
        assertEquals(1, session.process(low(108_000L)).size)
        assertEquals(0, session.process(low(109_000L)).size)
    }

    @Test
    fun cancellationStopsProcessingUntilReset() {
        val rule = AutomationRule(
            id = "battery.low.cancel",
            triggerSignalId = "battery.usable_soc",
            triggerOperator = ComparisonOperator.LTE,
            triggerThreshold = 20.0,
            action = AutomationAction("lowBattery", AutomationPolicy.NOTIFY_ALERT),
            enabled = true
        )
        val session = AutomationSession(listOf(rule))
        val sample = ReplaySample(100_000L, listOf(SemanticSignal("battery.usable_soc", 15.0, timestampMs = 100_000L)))

        assertEquals(1, session.process(sample).size)
        session.cancel(101_000L)
        assertEquals("SESSION_CANCELLED", session.auditHistory.snapshot().last().outcome)
        assertEquals(0, session.process(sample).size)
        session.reset()
        assertEquals(1, session.process(sample).size)
    }

    @Test
    fun auditHistoryIsBoundedAndKeepsNewestEvents() {
        val rule = AutomationRule(
            id = "audit.bounded",
            triggerSignalId = "battery.usable_soc",
            triggerOperator = ComparisonOperator.LTE,
            triggerThreshold = 20.0,
            action = AutomationAction("log", AutomationPolicy.READ_LOG_ANALYZE),
            enabled = true
        )
        val session = AutomationSession(listOf(rule), maxAuditEvents = 2)
        for (t in 100_000L..102_000L step 1_000L) {
            session.process(ReplaySample(t, listOf(SemanticSignal("battery.usable_soc", 30.0, timestampMs = t))))
        }
        val history = session.auditHistory.snapshot()
        assertEquals(2, history.size)
        assertEquals(listOf(101_000L, 102_000L), history.map { it.timestampMs })
    }

}
