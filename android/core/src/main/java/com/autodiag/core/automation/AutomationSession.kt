package com.autodiag.core.automation

/** Runtime session for deterministic, read-only automation processing. */
class AutomationSession(
    private val rules: List<AutomationRule>,
    cooldownMs: Long = 60_000L,
    maxSignalAgeMs: Long = 30_000L,
    maxAuditEvents: Int = 500,
    private val auditSink: (AutomationAuditEvent) -> Unit = {}
) {
    init {
        require(cooldownMs >= 0L) { "cooldownMs must be non-negative" }
        require(maxSignalAgeMs >= 0L) { "maxSignalAgeMs must be non-negative" }
        rules.forEach(AutomationRuleValidator::requireValid)
        require(rules.map { it.id }.distinct().size == rules.size) {
            "Automation rule IDs must be unique"
        }
    }

    private val detectors = rules.associate { it.id to AutomationEdgeDetector() }
    private val limiter = NotificationRateLimiter(cooldownMs)
    private val dataQualityGate = AutomationDataQualityGate(maxSignalAgeMs)
    val auditHistory = AutomationAuditHistory(maxAuditEvents)
    private var cancelled = false

    fun process(sample: ReplaySample): List<AutomationNotification> {
        if (cancelled) return emptyList()
        val notifications = mutableListOf<AutomationNotification>()
        // Preserve source timestamps so the quality gate can reject stale/future data.
        val signals = sample.signals
        for (rule in rules) {
            val required = buildSet {
                add(rule.triggerSignalId)
                rule.conditions.forEach { add(it.signalId) }
            }
            val quality = dataQualityGate.validate(required, signals, sample.timestampMs)
            if (!quality.accepted) {
                record(AutomationAudit.fromQualityFailure(rule, sample.timestampMs, quality))
                continue
            }

            val detector = detectors[rule.id] ?: continue
            val evaluation = detector.evaluate(rule, signals, sample.timestampMs)
            record(AutomationAudit.from(rule, evaluation, sample.timestampMs))

            if (rule.action.policy != AutomationPolicy.NOTIFY_ALERT) continue
            if (!evaluation.triggered) continue
            if (!limiter.allow(rule.id, sample.timestampMs)) continue
            AutomationNotificationAdapter.create(evaluation, sample.timestampMs)?.let(notifications::add)
        }
        return notifications
    }

    /** Stops processing immediately. Calling cancel repeatedly is harmless. */
    fun cancel(timestampMs: Long = 0L) {
        if (cancelled) return
        cancelled = true
        rules.forEach { rule ->
            record(
                AutomationAuditEvent(
                    ruleId = rule.id,
                    ruleVersion = rule.version,
                    timestampMs = timestampMs,
                    observedValues = emptyMap(),
                    conditionResults = emptyMap(),
                    actionId = rule.action.id,
                    policy = rule.action.policy,
                    outcome = "SESSION_CANCELLED"
                )
            )
        }
        clearRuntimeState()
    }

    /** Starts a fresh logical session while retaining the audit history. */
    fun reset() {
        clearRuntimeState()
        cancelled = false
    }

    private fun clearRuntimeState() {
        rules.forEach { rule ->
            detectors[rule.id]?.reset(rule.id)
            limiter.reset(rule.id)
        }
    }

    private fun record(event: AutomationAuditEvent) {
        auditHistory.append(event)
        auditSink(event)
    }
}
