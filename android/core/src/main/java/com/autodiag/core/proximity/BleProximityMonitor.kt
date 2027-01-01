package com.autodiag.core.proximity

/**
 * Platform-neutral policy for BLE scan permission and coarse proximity evidence.
 *
 * RSSI is not a distance measurement. This component only exposes an eligibility
 * signal; it never executes an automation or sends a vehicle command.
 */
object BleScanPermissionPolicy {
    const val BLUETOOTH_SCAN = "android.permission.BLUETOOTH_SCAN"
    const val ACCESS_FINE_LOCATION = "android.permission.ACCESS_FINE_LOCATION"
    const val ACCESS_BACKGROUND_LOCATION = "android.permission.ACCESS_BACKGROUND_LOCATION"

    fun requiredPermissions(apiLevel: Int, backgroundScan: Boolean): Set<String> {
        require(apiLevel >= 26) { "Android API 26 or newer is required" }
        return when {
            apiLevel >= 31 -> setOf(BLUETOOTH_SCAN)
            apiLevel >= 29 -> buildSet {
                add(ACCESS_FINE_LOCATION)
                if (backgroundScan) add(ACCESS_BACKGROUND_LOCATION)
            }
            else -> setOf(ACCESS_FINE_LOCATION)
        }
    }

    fun evaluate(
        apiLevel: Int,
        grantedPermissions: Set<String>,
        appInBackground: Boolean,
        backgroundExecutionAllowed: Boolean
    ): BleScanPermissionResult {
        val required = requiredPermissions(apiLevel, appInBackground)
        val missing = required - grantedPermissions
        val reason = when {
            missing.isNotEmpty() -> "PERMISSION_MISSING"
            appInBackground && !backgroundExecutionAllowed -> "BACKGROUND_EXECUTION_UNAVAILABLE"
            else -> "ALLOWED"
        }
        return BleScanPermissionResult(missing.isEmpty() && reason == "ALLOWED", missing, reason)
    }
}

data class BleScanPermissionResult(
    val allowed: Boolean,
    val missingPermissions: Set<String>,
    val reason: String
)

enum class BleProximityState { UNKNOWN, FAR, ENTER_PENDING, NEAR, EXIT_PENDING, LOST, BLOCKED }

data class BleProximityConfig(
    val enterRssiDbm: Int = -65,
    val exitRssiDbm: Int = -75,
    val dwellTimeMs: Long = 3_000L,
    val lostSignalTimeoutMs: Long = 10_000L
) {
    init {
        require(enterRssiDbm > exitRssiDbm) { "Enter threshold must be stronger than exit threshold" }
        require(dwellTimeMs > 0L)
        require(lostSignalTimeoutMs > 0L)
    }
}

data class BleProximitySnapshot(
    val state: BleProximityState,
    val eligibleForAutomation: Boolean,
    val reason: String,
    val lastRssiDbm: Int?,
    val lastSeenAtMs: Long?
)

/**
 * Hysteresis + dwell-time state machine. Caller supplies monotonic timestamps,
 * permission status, explicit opt-in and an independent secondary condition.
 */
class BleProximityMonitor(
    private val config: BleProximityConfig = BleProximityConfig()
) {
    private var state = BleProximityState.UNKNOWN
    private var lastSeenAtMs: Long? = null
    private var lastRssiDbm: Int? = null
    private var transitionStartedAtMs: Long? = null
    private var lastEvaluatedAtMs: Long? = null

    fun reset() {
        state = BleProximityState.UNKNOWN
        lastSeenAtMs = null
        lastRssiDbm = null
        transitionStartedAtMs = null
        lastEvaluatedAtMs = null
    }

    fun evaluate(
        timestampMs: Long,
        rssiDbm: Int?,
        permission: BleScanPermissionResult,
        userOptIn: Boolean,
        secondaryConditionSatisfied: Boolean
    ): BleProximitySnapshot {
        require(timestampMs >= 0L) { "Timestamp must be non-negative" }

        if (!permission.allowed) {
            state = BleProximityState.BLOCKED
            transitionStartedAtMs = null
            lastEvaluatedAtMs = timestampMs
            return snapshot(false, permission.reason)
        }

        if (lastEvaluatedAtMs != null && timestampMs < lastEvaluatedAtMs!!) {
            reset()
            lastEvaluatedAtMs = timestampMs
            return snapshot(false, "CLOCK_REGRESSION")
        }
        lastEvaluatedAtMs = timestampMs

        val previousSeen = lastSeenAtMs
        if (previousSeen != null && timestampMs - previousSeen >= config.lostSignalTimeoutMs) {
            state = BleProximityState.LOST
            transitionStartedAtMs = null
        }

        if (rssiDbm == null) {
            val eligible = state == BleProximityState.NEAR && userOptIn && secondaryConditionSatisfied
            return snapshot(eligible, if (eligible) "ELIGIBLE" else "NO_SCAN_RESULT")
        }

        lastSeenAtMs = timestampMs
        lastRssiDbm = rssiDbm

        when (state) {
            BleProximityState.UNKNOWN,
            BleProximityState.FAR,
            BleProximityState.LOST,
            BleProximityState.BLOCKED -> {
                if (rssiDbm >= config.enterRssiDbm) {
                    state = BleProximityState.ENTER_PENDING
                    transitionStartedAtMs = timestampMs
                } else {
                    state = BleProximityState.FAR
                    transitionStartedAtMs = null
                }
            }
            BleProximityState.ENTER_PENDING -> {
                if (rssiDbm < config.enterRssiDbm) {
                    state = BleProximityState.FAR
                    transitionStartedAtMs = null
                } else if (elapsed(timestampMs) >= config.dwellTimeMs) {
                    state = BleProximityState.NEAR
                    transitionStartedAtMs = null
                }
            }
            BleProximityState.NEAR,
            BleProximityState.EXIT_PENDING -> {
                if (rssiDbm < config.exitRssiDbm) {
                    if (state != BleProximityState.EXIT_PENDING) {
                        state = BleProximityState.EXIT_PENDING
                        transitionStartedAtMs = timestampMs
                    } else if (elapsed(timestampMs) >= config.dwellTimeMs) {
                        state = BleProximityState.FAR
                        transitionStartedAtMs = null
                    }
                } else {
                    state = BleProximityState.NEAR
                    transitionStartedAtMs = null
                }
            }
        }

        val eligible = state == BleProximityState.NEAR && userOptIn && secondaryConditionSatisfied
        val reason = when {
            state != BleProximityState.NEAR -> state.name
            !userOptIn -> "USER_OPT_IN_REQUIRED"
            !secondaryConditionSatisfied -> "SECONDARY_CONDITION_REQUIRED"
            else -> "ELIGIBLE"
        }
        return snapshot(eligible, reason)
    }

    private fun elapsed(nowMs: Long): Long = nowMs - (transitionStartedAtMs ?: nowMs)

    private fun snapshot(eligible: Boolean, reason: String) = BleProximitySnapshot(
        state = state,
        eligibleForAutomation = eligible,
        reason = reason,
        lastRssiDbm = lastRssiDbm,
        lastSeenAtMs = lastSeenAtMs
    )
}
