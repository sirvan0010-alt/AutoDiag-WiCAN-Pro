package com.autodiag.core.buttons

import org.json.JSONObject
import java.security.MessageDigest

data class ButtonProfileEnvelope(
    val profile: ProgrammableButtonProfile,
    val sha256: String
)

/** Stable JSON encoding and SHA-256 profile identity for read-back verification. */
object ButtonProfileCodec {
    fun encode(profile: ProgrammableButtonProfile): String {
        val mappings = JSONObject()
        profile.mappings.toSortedMap(compareBy<ButtonGesture> { it.name }).forEach { (gesture, actionId) ->
            mappings.put(gesture.name, actionId)
        }
        return JSONObject()
            .put("schemaVersion", profile.schemaVersion)
            .put("deviceId", profile.deviceId)
            .put("profileId", profile.profileId)
            .put("displayName", profile.displayName)
            .put("revision", profile.revision)
            .put("mappings", mappings)
            .toString()
    }

    fun decode(json: String): ProgrammableButtonProfile {
        val root = JSONObject(json)
        val version = root.getInt("schemaVersion")
        require(version == ProgrammableButtonProfile.CURRENT_SCHEMA_VERSION) {
            "unsupported profile schema version: " + version
        }
        val mappingJson = root.getJSONObject("mappings")
        val mappings = mutableMapOf<ButtonGesture, String>()
        val keys = mappingJson.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            val gesture = ButtonGesture.valueOf(key)
            val actionId = mappingJson.getString(key)
            require(actionId.isNotBlank()) { "action ID must not be blank" }
            mappings[gesture] = actionId
        }
        return ProgrammableButtonProfile(
            schemaVersion = version,
            deviceId = root.getString("deviceId"),
            profileId = root.getString("profileId"),
            displayName = root.getString("displayName"),
            mappings = mappings,
            revision = root.getLong("revision")
        )
    }

    fun envelope(profile: ProgrammableButtonProfile): ButtonProfileEnvelope {
        val encoded = encode(profile)
        return ButtonProfileEnvelope(profile, sha256(encoded))
    }

    fun verifyReadBack(expectedSha256: String, readBackJson: String): Boolean {
        if (!expectedSha256.matches(Regex("[0-9a-f]{64}"))) return false
        return runCatching { sha256(encode(decode(readBackJson))) == expectedSha256 }.getOrDefault(false)
    }

    private fun sha256(value: String): String =
        MessageDigest.getInstance("SHA-256")
            .digest(value.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
}

/**
 * Implementations must persist the update atomically and durably before returning true.
 * The storage backend must reject duplicate event IDs and non-increasing counters.
 */
interface ButtonReplayStateStore {
    fun lastCounter(deviceId: String): Long?
    fun acceptIfNew(deviceId: String, monotonicCounter: Long, eventId: String): Boolean
}

/** Persistent replay guard. Store implementations own atomicity and durable commit semantics. */
class PersistentButtonEventReplayGuard(
    private val store: ButtonReplayStateStore,
    private val maxClockSkewMs: Long = 30_000L
) {
    init { require(maxClockSkewMs >= 0L) }

    fun accept(
        event: ProgrammableButtonEvent,
        pairedDeviceIds: Set<String>,
        nowEpochMs: Long
    ): ButtonEventDecision {
        if (event.deviceId !in pairedDeviceIds) {
            return ButtonEventDecision(false, ButtonEventRejection.UNKNOWN_DEVICE)
        }
        if (event.occurredAtEpochMs <= 0L || nowEpochMs <= 0L) {
            return ButtonEventDecision(false, ButtonEventRejection.INVALID_TIMESTAMP)
        }
        if (event.occurredAtEpochMs > nowEpochMs + maxClockSkewMs) {
            return ButtonEventDecision(false, ButtonEventRejection.FUTURE_TIMESTAMP)
        }
        if (!store.acceptIfNew(event.deviceId, event.monotonicCounter, event.eventId)) {
            return ButtonEventDecision(false, ButtonEventRejection.STALE_COUNTER)
        }
        return ButtonEventDecision(true)
    }
}
