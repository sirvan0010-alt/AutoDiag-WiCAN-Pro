package com.autodiag.core.automation

import com.autodiag.core.buttons.ButtonGesture
import com.autodiag.core.buttons.ProgrammableButtonEvent
import com.autodiag.core.buttons.ProgrammableButtonProfile

data class AutomationButtonTriggerBinding(
    val deviceId: String,
    val profileId: String,
    val profileRevision: Long,
    val gesture: ButtonGesture,
    val actionId: String,
    val workflowId: String,
    val minimumIntervalMs: Long = 250L
) {
    init {
        require(deviceId.isNotBlank() && profileId.isNotBlank())
        require(profileRevision >= 0L)
        require(actionId.isNotBlank() && workflowId.isNotBlank())
        require(minimumIntervalMs >= 0L)
    }
}

data class AutomationButtonTriggerDecision(
    val accepted: Boolean,
    val workflowId: String? = null,
    val actionId: String? = null,
    val reason: String
)

/**
 * Matches versioned button events to workflow bindings. It performs profile
 * revision checks, event freshness, event-ID deduplication and monotonic debounce.
 * Persistent replay-counter verification must run before this router.
 */
class AutomationButtonTriggerRouter(
    bindings: Collection<AutomationButtonTriggerBinding>,
    private val maxEventAgeMs: Long = 5_000L,
    private val maxFutureSkewMs: Long = 2_000L,
    private val maxRememberedEventIds: Int = 2_048
) {
    private data class Key(val deviceId: String, val profileId: String, val gesture: ButtonGesture)

    private val bindingsByKey = bindings.associateBy {
        Key(it.deviceId, it.profileId, it.gesture)
    }
    private val seenEventIds = LinkedHashSet<String>()
    private val lastTriggeredAt = mutableMapOf<Key, Long>()

    init {
        require(bindingsByKey.size == bindings.size) { "button trigger bindings must be unique" }
        require(maxEventAgeMs >= 0L && maxFutureSkewMs >= 0L)
        require(maxRememberedEventIds > 0)
    }

    @Synchronized
    fun route(
        event: ProgrammableButtonEvent,
        profile: ProgrammableButtonProfile,
        nowEpochMs: Long,
        nowMonotonicMs: Long
    ): AutomationButtonTriggerDecision {
        if (nowEpochMs <= 0L || nowMonotonicMs < 0L) return deny("INVALID_TIME")
        if (event.deviceId != profile.deviceId) return deny("DEVICE_PROFILE_MISMATCH")
        val eventProfileId = event.profileId ?: return deny("EVENT_PROFILE_ID_MISSING")
        val eventProfileRevision = event.profileRevision ?: return deny("EVENT_PROFILE_REVISION_MISSING")
        if (eventProfileId != profile.profileId || eventProfileRevision != profile.revision) {
            return deny("EVENT_PROFILE_REVISION_MISMATCH")
        }
        if (event.occurredAtEpochMs > nowEpochMs &&
            event.occurredAtEpochMs - nowEpochMs > maxFutureSkewMs
        ) return deny("EVENT_FROM_FUTURE")
        if (event.occurredAtEpochMs <= nowEpochMs &&
            nowEpochMs - event.occurredAtEpochMs > maxEventAgeMs
        ) return deny("EVENT_STALE")
        if (event.eventId in seenEventIds) return deny("DUPLICATE_EVENT")

        val key = Key(profile.deviceId, profile.profileId, event.gesture)
        val binding = bindingsByKey[key] ?: return deny("NO_WORKFLOW_BINDING")
        if (binding.profileRevision != profile.revision) return deny("BINDING_PROFILE_REVISION_MISMATCH")
        if (profile.mappings[event.gesture] != binding.actionId) return deny("PROFILE_ACTION_MAPPING_MISMATCH")

        val previous = lastTriggeredAt[key]
        if (previous != null) {
            if (nowMonotonicMs < previous || nowMonotonicMs - previous < binding.minimumIntervalMs) {
                return deny("TRIGGER_DEBOUNCED")
            }
        }

        seenEventIds += event.eventId
        while (seenEventIds.size > maxRememberedEventIds) {
            seenEventIds.remove(seenEventIds.first())
        }
        lastTriggeredAt[key] = nowMonotonicMs
        return AutomationButtonTriggerDecision(
            accepted = true,
            workflowId = binding.workflowId,
            actionId = binding.actionId,
            reason = "WORKFLOW_TRIGGER_ACCEPTED"
        )
    }

    private fun deny(reason: String) = AutomationButtonTriggerDecision(
        accepted = false,
        reason = reason
    )
}
