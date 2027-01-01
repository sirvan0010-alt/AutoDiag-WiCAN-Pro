package com.autodiag.core.automation

/** Detects a stable transition into a satisfied read-only trigger. */
class AutomationEdgeDetector {
    private val eligibleSince = mutableMapOf<String, Long>()
    private val fired = mutableSetOf<String>()

    fun evaluate(
        rule: AutomationRule,
        signals: List<SemanticSignal>,
        timestampMs: Long = 0L
    ): AutomationEvaluation {
        val current = AutomationRuleEvaluator.evaluate(rule, signals)
        val eligible = rule.enabled &&
            current.conditionsSatisfied &&
            rule.action.policy != AutomationPolicy.WRITE_COMMAND
        if (!eligible) {
            eligibleSince.remove(rule.id)
            fired.remove(rule.id)
            return current.copy(triggered = false)
        }

        val since = eligibleSince.getOrPut(rule.id) { timestampMs }
        if (fired.contains(rule.id)) {
            return current.copy(triggered = false, reason = "ALREADY_SATISFIED")
        }
        if (timestampMs < since || timestampMs - since < rule.debounceMs) {
            return current.copy(triggered = false, reason = "DEBOUNCE_PENDING")
        }

        fired.add(rule.id)
        return current.copy(triggered = true, reason = "TRIGGERED")
    }

    fun reset(ruleId: String) {
        eligibleSince.remove(ruleId)
        fired.remove(ruleId)
    }
}