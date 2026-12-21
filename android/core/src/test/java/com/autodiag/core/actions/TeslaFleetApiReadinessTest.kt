package com.autodiag.core.actions

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TeslaFleetApiReadinessTest {
    @Test
    fun readOnlyAndCommandReadinessAreSeparate() {
        val state = TeslaFleetApiAuthorizationState(
            region = "Europe",
            grantedScopes = setOf("openid", "offline_access", "vehicle_device_data"),
            accessTokenExpiresAtEpochMs = 2_000_000L,
            proxyConfigured = true,
            proxyTlsVerified = true,
            virtualKeyPaired = false,
            vehicleIdentityVerified = true
        )
        val result = TeslaFleetApiReadinessEvaluator.evaluate(state, 1_000_000L)
        assertTrue(result.readyForReadOnlyData)
        assertFalse(result.readyForVehicleCommands)
        assertTrue(result.blockers.contains("VEHICLE_COMMAND_SCOPE_MISSING"))
        assertTrue(result.blockers.contains("VIRTUAL_KEY_NOT_PAIRED"))
    }

    @Test
    fun commandReadinessRequiresEveryPrerequisite() {
        val state = TeslaFleetApiAuthorizationState(
            region = "EU",
            grantedScopes = setOf("openid", "offline_access", "vehicle_device_data", "vehicle_cmds"),
            accessTokenExpiresAtEpochMs = 2_000_000L,
            proxyConfigured = true,
            proxyTlsVerified = true,
            virtualKeyPaired = true,
            vehicleIdentityVerified = true
        )
        val result = TeslaFleetApiReadinessEvaluator.evaluate(state, 1_000_000L)
        assertTrue(result.readyForReadOnlyData)
        assertTrue(result.readyForVehicleCommands)
        assertEquals(emptyList(), result.blockers)
    }

    @Test
    fun expiredTokenAndUntrustedProxyBlockBothModes() {
        val state = TeslaFleetApiAuthorizationState(
            region = "Europe",
            grantedScopes = setOf("openid", "vehicle_device_data", "vehicle_cmds"),
            accessTokenExpiresAtEpochMs = 1_010_000L,
            proxyConfigured = true,
            proxyTlsVerified = false,
            virtualKeyPaired = true,
            vehicleIdentityVerified = true
        )
        val result = TeslaFleetApiReadinessEvaluator.evaluate(state, 1_000_000L)
        assertFalse(result.readyForReadOnlyData)
        assertFalse(result.readyForVehicleCommands)
    }
}
