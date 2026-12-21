package com.autodiag.core.buttons

import java.util.UUID

/** HID usage identity, not an arbitrary command or payload. */
data class HidUsage(val usagePage: Int, val usageId: Int) {
    init {
        require(usagePage in 0..0xFFFF)
        require(usageId in 0..0xFFFF)
    }
}

data class HidButtonDeviceProfile(
    val deviceId: String,
    val profileId: String,
    val usageMappings: Map<HidUsage, ButtonGesture>,
    val revision: Long
) {
    init {
        require(deviceId.isNotBlank())
        require(profileId.isNotBlank())
        require(usageMappings.isNotEmpty())
        require(revision >= 0L)
    }
}

enum class HidInputRejection { DEVICE_NOT_ALLOWLISTED, USAGE_NOT_MAPPED, RELEASE_IGNORED }

data class HidInputResult(
    val event: ProgrammableButtonEvent? = null,
    val rejection: HidInputRejection? = null
)

/**
 * Converts allowlisted BLE HID usages into semantic button events.
 * Pairing/bond verification is owned by the Android BLE transport and must be
 * checked before calling this adapter. This class never accepts CAN data.
 */
class BleHidInputAdapter(
    profiles: Collection<HidButtonDeviceProfile>,
    private val initialCounter: (String) -> Long? = { null }
) {
    private val profilesByDevice = profiles.associateBy { it.deviceId }
    private val counters = mutableMapOf<String, Long>()

    init {
        require(profilesByDevice.size == profiles.size) { "HID device IDs must be unique" }
    }

    @Synchronized
    fun onUsage(
        deviceId: String,
        usage: HidUsage,
        pressed: Boolean,
        occurredAtEpochMs: Long
    ): HidInputResult {
        val profile = profilesByDevice[deviceId]
            ?: return HidInputResult(rejection = HidInputRejection.DEVICE_NOT_ALLOWLISTED)
        val mappedGesture = profile.usageMappings[usage]
            ?: return HidInputResult(rejection = HidInputRejection.USAGE_NOT_MAPPED)
        val gesture = if (pressed) mappedGesture else ButtonGesture.RELEASE
        val previous = counters[deviceId] ?: initialCounter(deviceId) ?: 0L
        val next = Math.addExact(previous, 1L)
        counters[deviceId] = next
        return HidInputResult(
            event = ProgrammableButtonEvent(
                deviceId = deviceId,
                eventId = UUID.randomUUID().toString(),
                monotonicCounter = next,
                gesture = gesture,
                occurredAtEpochMs = occurredAtEpochMs,
                profileId = profile.profileId,
                profileRevision = profile.revision
            )
        )
    }
}
