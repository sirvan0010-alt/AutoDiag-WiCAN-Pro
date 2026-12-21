package com.autodiag.core.buttons

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class BleHidInputAdapterTest {
    @Test
    fun allowlistedUsageProducesOnlySemanticEvent() {
        val adapter = BleHidInputAdapter(listOf(
            HidButtonDeviceProfile(
                deviceId = "paired-remote-1",
                profileId = "remote",
                usageMappings = mapOf(HidUsage(0x0C, 0x00E9) to ButtonGesture.SINGLE_PRESS),
                revision = 1
            )
        ))
        val result = adapter.onUsage("paired-remote-1", HidUsage(0x0C, 0x00E9), true, 1_800_000_000_000)
        val event = assertNotNull(result.event)
        assertEquals(ButtonGesture.SINGLE_PRESS, event.gesture)
        assertEquals(1L, event.monotonicCounter)
        assertNull(result.rejection)

        val release = adapter.onUsage("paired-remote-1", HidUsage(0x0C, 0x00E9), false, 1_800_000_000_001)
        assertEquals(ButtonGesture.RELEASE, assertNotNull(release.event).gesture)
        assertEquals(2L, release.event!!.monotonicCounter)
    }

    @Test
    fun eventCounterResumesFromDurableStoreValue() {
        val adapter = BleHidInputAdapter(
            listOf(
                HidButtonDeviceProfile(
                    deviceId = "paired-remote-2",
                    profileId = "remote",
                    usageMappings = mapOf(HidUsage(0x0C, 0x00E9) to ButtonGesture.SINGLE_PRESS),
                    revision = 2
                )
            ),
            initialCounter = { deviceId -> if (deviceId == "paired-remote-2") 41L else null }
        )
        val event = adapter.onUsage(
            "paired-remote-2",
            HidUsage(0x0C, 0x00E9),
            true,
            1_800_000_000_002
        ).event!!
        assertEquals(42L, event.monotonicCounter)
    }

    @Test
    fun unknownDeviceAndUnmappedUsageAreRejected() {
        val adapter = BleHidInputAdapter(emptyList())
        assertEquals(
            HidInputRejection.DEVICE_NOT_ALLOWLISTED,
            adapter.onUsage("unknown", HidUsage(0x0C, 0x00E9), true, 1_800_000_000_000).rejection
        )
    }
}
