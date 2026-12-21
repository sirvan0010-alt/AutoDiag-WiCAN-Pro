package com.autodiag.core.buttons

enum class ButtonGesture {
    SINGLE_PRESS,
    DOUBLE_PRESS,
    LONG_PRESS,
    RELEASE
}

data class ProgrammableButtonProfile(
    val schemaVersion: Int = CURRENT_SCHEMA_VERSION,
    val deviceId: String,
    val profileId: String,
    val displayName: String,
    val mappings: Map<ButtonGesture, String>,
    val revision: Long
) {
    init {
        require(schemaVersion == CURRENT_SCHEMA_VERSION) { "unsupported profile schema version" }
        require(deviceId.isNotBlank()) { "deviceId is required" }
        require(profileId.isNotBlank()) { "profileId is required" }
        require(displayName.isNotBlank()) { "displayName is required" }
        require(revision >= 0L) { "revision must be non-negative" }
        require(mappings.values.all { it.isNotBlank() }) { "mapped action IDs must not be blank" }
    }

    companion object {
        const val CURRENT_SCHEMA_VERSION = 1
    }
}

/**
 * Button events carry a semantic gesture only. They never contain CAN IDs,
 * frame payloads, ELM commands, or arbitrary executable strings.
 */
data class ProgrammableButtonEvent(
    val schemaVersion: Int = ProgrammableButtonProfile.CURRENT_SCHEMA_VERSION,
    val deviceId: String,
    val eventId: String,
    val monotonicCounter: Long,
    val gesture: ButtonGesture,
    val occurredAtEpochMs: Long,
    val profileId: String? = null,
    val profileRevision: Long? = null
) {
    init {
        require(schemaVersion == CURRENT_EVENT_SCHEMA_VERSION) {
            "unsupported event schema version"
        }
        require(deviceId.isNotBlank()) { "deviceId is required" }
        require(eventId.isNotBlank()) { "eventId is required" }
        require(monotonicCounter >= 0L) { "monotonicCounter must be non-negative" }
        require(occurredAtEpochMs > 0L) { "occurredAtEpochMs must be positive" }
        require((profileId == null) == (profileRevision == null)) { "profile identity fields must be supplied together" }
        require(profileId == null || profileId.isNotBlank()) { "profileId must not be blank" }
        require(profileRevision == null || profileRevision >= 0L) { "profileRevision must be non-negative" }
    }

    companion object {
        const val CURRENT_EVENT_SCHEMA_VERSION = 2
    }
}

enum class ButtonEventRejection {
    UNKNOWN_DEVICE,
    DUPLICATE_EVENT,
    STALE_COUNTER,
    INVALID_TIMESTAMP,
    FUTURE_TIMESTAMP
}

data class ButtonEventDecision(
    val accepted: Boolean,
    val rejection: ButtonEventRejection? = null
)

/**
 * In-memory replay guard for a live session. Persistent counter storage and
 * authenticated BLE GATT transport are separate follow-up work.
 */
class ButtonEventReplayGuard(
    private val maxClockSkewMs: Long = 30_000L,
    private val maxRememberedEventIds: Int = 2_048
) {
    private val lastCounterByDevice = mutableMapOf<String, Long>()
    private val seenEventIds = LinkedHashSet<String>()

    init {
        require(maxClockSkewMs >= 0L)
        require(maxRememberedEventIds > 0)
    }

    @Synchronized
    fun accept(
        event: ProgrammableButtonEvent,
        pairedDeviceIds: Set<String>,
        nowEpochMs: Long
    ): ButtonEventDecision {
        if (event.deviceId !in pairedDeviceIds) {
            return reject(ButtonEventRejection.UNKNOWN_DEVICE)
        }
        if (event.eventId in seenEventIds) {
            return reject(ButtonEventRejection.DUPLICATE_EVENT)
        }
        if (event.occurredAtEpochMs <= 0L || nowEpochMs <= 0L) {
            return reject(ButtonEventRejection.INVALID_TIMESTAMP)
        }
        if (event.occurredAtEpochMs > nowEpochMs + maxClockSkewMs) {
            return reject(ButtonEventRejection.FUTURE_TIMESTAMP)
        }
        val previous = lastCounterByDevice[event.deviceId]
        if (previous != null && event.monotonicCounter <= previous) {
            return reject(ButtonEventRejection.STALE_COUNTER)
        }

        lastCounterByDevice[event.deviceId] = event.monotonicCounter
        seenEventIds += event.eventId
        while (seenEventIds.size > maxRememberedEventIds) {
            val oldest = seenEventIds.firstOrNull() ?: break
            seenEventIds.remove(oldest)
        }
        return ButtonEventDecision(accepted = true)
    }

    @Synchronized
    fun resetDevice(deviceId: String) {
        lastCounterByDevice.remove(deviceId)
        // Event IDs are globally unique; resetDevice deliberately does not
        // clear the global replay set and therefore cannot reopen old events.
    }

    private fun reject(reason: ButtonEventRejection) =
        ButtonEventDecision(accepted = false, rejection = reason)
}
