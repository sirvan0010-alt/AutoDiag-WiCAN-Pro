package com.autodiag.core.wican

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.test.assertFailsWith

class WiCanProApiModelsTest {
    @Test
    fun parsesWiCanProIdentityAndApiLevel() {
        val info = WiCanProDeviceInfo.parse(
            """{"device_type":"wican_pro","model":"WiCAN Pro","hw_version":"WiCAN-PRO","fw_version":"v6.00p-beta.19","device_id":"abc123","api_level":6}"""
        )
        assertTrue(info.isWiCanPro)
        assertEquals(6, info.apiLevel)
        assertTrue(WiCanProCompatibility.evaluate(info).supported)
    }

    @Test
    fun rejectsOtherWiCanHardware() {
        val info = WiCanProDeviceInfo.parse(
            """{"device_type":"wican_obd","model":"WiCAN","hw_version":"ESP32-C3","fw_version":"v4.52","device_id":"abc123","api_level":1}"""
        )
        val result = WiCanProCompatibility.evaluate(info)
        assertFalse(result.supported)
        assertEquals("DEVICE_IS_NOT_WICAN_PRO", result.reason)
    }

    @Test
    fun rejectsMissingIdentityFields() {
        assertFailsWith<IllegalArgumentException> {
            WiCanProDeviceInfo.parse("""{"device_type":"wican_pro"}""")
        }
    }

    @Test
    fun parsesOptionalHealthWithoutInventingMissingValues() {
        val health = WiCanProHealth.parse(
            """{"version":"v6.00p-beta.19","bits":{"awake":true,"sleep":false,"sta_connected":true},"unexpected_resets":0,"health":{"faults":2}}"""
        )
        assertEquals(true, health.awake)
        assertEquals(true, health.wifiConnected)
        assertEquals(null, health.mqttConnected)
        assertEquals(2, health.faultCount)
    }
}
