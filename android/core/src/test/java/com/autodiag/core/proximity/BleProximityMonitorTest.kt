package com.autodiag.core.proximity

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class BleProximityMonitorTest {
    private val allowed = BleScanPermissionResult(true, emptySet(), "ALLOWED")
    private val denied = BleScanPermissionResult(
        false,
        setOf(BleScanPermissionPolicy.BLUETOOTH_SCAN),
        "PERMISSION_MISSING"
    )

    @Test
    fun permissionPolicyUsesApiSpecificRequirements() {
        assertEquals(
            setOf(BleScanPermissionPolicy.ACCESS_FINE_LOCATION),
            BleScanPermissionPolicy.requiredPermissions(28, backgroundScan = true)
        )
        assertEquals(
            setOf(
                BleScanPermissionPolicy.ACCESS_FINE_LOCATION,
                BleScanPermissionPolicy.ACCESS_BACKGROUND_LOCATION
            ),
            BleScanPermissionPolicy.requiredPermissions(30, backgroundScan = true)
        )
        assertEquals(
            setOf(BleScanPermissionPolicy.BLUETOOTH_SCAN),
            BleScanPermissionPolicy.requiredPermissions(35, backgroundScan = true)
        )
    }

    @Test
    fun missingPermissionAndUnavailableBackgroundExecutionFailClosed() {
        val missing = BleScanPermissionPolicy.evaluate(
            apiLevel = 35,
            grantedPermissions = emptySet(),
            appInBackground = false,
            backgroundExecutionAllowed = true
        )
        assertFalse(missing.allowed)
        assertEquals("PERMISSION_MISSING", missing.reason)

        val backgroundBlocked = BleScanPermissionPolicy.evaluate(
            apiLevel = 35,
            grantedPermissions = setOf(BleScanPermissionPolicy.BLUETOOTH_SCAN),
            appInBackground = true,
            backgroundExecutionAllowed = false
        )
        assertFalse(backgroundBlocked.allowed)
        assertEquals("BACKGROUND_EXECUTION_UNAVAILABLE", backgroundBlocked.reason)
    }

    @Test
    fun proximityRequiresDwellAndBothOptInAndSecondaryCondition() {
        val monitor = BleProximityMonitor(BleProximityConfig(dwellTimeMs = 2_000L))
        assertEquals(
            BleProximityState.ENTER_PENDING,
            monitor.evaluate(1_000L, -60, allowed, true, true).state
        )
        val nearWithoutOptIn = monitor.evaluate(3_000L, -61, allowed, false, true)
        assertEquals(BleProximityState.NEAR, nearWithoutOptIn.state)
        assertFalse(nearWithoutOptIn.eligibleForAutomation)
        assertEquals("USER_OPT_IN_REQUIRED", nearWithoutOptIn.reason)

        val nearWithoutSecondCondition = monitor.evaluate(4_000L, -62, allowed, true, false)
        assertFalse(nearWithoutSecondCondition.eligibleForAutomation)
        assertEquals("SECONDARY_CONDITION_REQUIRED", nearWithoutSecondCondition.reason)

        val eligible = monitor.evaluate(5_000L, -63, allowed, true, true)
        assertTrue(eligible.eligibleForAutomation)
        assertEquals("ELIGIBLE", eligible.reason)
    }

    @Test
    fun hysteresisPreventsFlappingAndExitRequiresDwell() {
        val monitor = BleProximityMonitor(BleProximityConfig(dwellTimeMs = 1_000L))
        monitor.evaluate(0L, -60, allowed, true, true)
        assertEquals(BleProximityState.NEAR, monitor.evaluate(1_000L, -60, allowed, true, true).state)
        assertEquals(BleProximityState.NEAR, monitor.evaluate(1_500L, -70, allowed, true, true).state)
        assertEquals(BleProximityState.EXIT_PENDING, monitor.evaluate(2_000L, -80, allowed, true, true).state)
        assertEquals(BleProximityState.NEAR, monitor.evaluate(2_500L, -70, allowed, true, true).state)
        assertEquals(BleProximityState.EXIT_PENDING, monitor.evaluate(3_000L, -80, allowed, true, true).state)
        assertEquals(BleProximityState.FAR, monitor.evaluate(4_000L, -80, allowed, true, true).state)
    }

    @Test
    fun missingSignalExpiresProximityAndPermissionRevocationBlocksIt() {
        val monitor = BleProximityMonitor(
            BleProximityConfig(dwellTimeMs = 1_000L, lostSignalTimeoutMs = 2_000L)
        )
        monitor.evaluate(0L, -60, allowed, true, true)
        monitor.evaluate(1_000L, -60, allowed, true, true)
        val lost = monitor.evaluate(3_000L, null, allowed, true, true)
        assertEquals(BleProximityState.LOST, lost.state)
        assertFalse(lost.eligibleForAutomation)

        val blocked = monitor.evaluate(4_000L, -60, denied, true, true)
        assertEquals(BleProximityState.BLOCKED, blocked.state)
        assertFalse(blocked.eligibleForAutomation)
    }

    @Test
    fun timestampRegressionFailsClosedAndRequiresFreshDwell() {
        val monitor = BleProximityMonitor(BleProximityConfig(dwellTimeMs = 1_000L))
        monitor.evaluate(2_000L, -60, allowed, true, true)
        val regressed = monitor.evaluate(1_000L, -60, allowed, true, true)
        assertEquals("CLOCK_REGRESSION", regressed.reason)
        assertFalse(regressed.eligibleForAutomation)
        assertEquals(BleProximityState.ENTER_PENDING, monitor.evaluate(2_000L, -60, allowed, true, true).state)
    }

    @Test
    fun invalidThresholdsAreRejected() {
        kotlin.test.assertFailsWith<IllegalArgumentException> {
            BleProximityConfig(enterRssiDbm = -80, exitRssiDbm = -70)
        }
    }
}
