package com.autodiag.core.actions

data class TeslaFleetApiAuthorizationState(
    val region: String,
    val grantedScopes: Set<String>,
    val accessTokenExpiresAtEpochMs: Long,
    val proxyConfigured: Boolean,
    val proxyTlsVerified: Boolean,
    val virtualKeyPaired: Boolean,
    val vehicleIdentityVerified: Boolean
)

data class TeslaFleetApiReadiness(
    val readyForReadOnlyData: Boolean,
    val readyForVehicleCommands: Boolean,
    val blockers: List<String>
)

/**
 * Evaluates prerequisites only; it does not authenticate, sign, transmit or enable
 * any action in ActionRegistry. The private key and client secret must stay server-side.
 */
object TeslaFleetApiReadinessEvaluator {
    private const val TOKEN_SAFETY_WINDOW_MS = 60_000L
    private val DATA_SCOPES = setOf("openid", "offline_access", "vehicle_device_data")
    private val COMMAND_SCOPES = setOf("vehicle_cmds")

    fun evaluate(state: TeslaFleetApiAuthorizationState, nowEpochMs: Long): TeslaFleetApiReadiness {
        val blockers = mutableListOf<String>()
        if (nowEpochMs <= 0L) {
            blockers += "INVALID_CURRENT_TIME"
        } else if (state.accessTokenExpiresAtEpochMs <= nowEpochMs ||
            state.accessTokenExpiresAtEpochMs - nowEpochMs <= TOKEN_SAFETY_WINDOW_MS
        ) blockers += "ACCESS_TOKEN_EXPIRED_OR_NEAR_EXPIRY"
        if (!state.grantedScopes.containsAll(DATA_SCOPES)) blockers += "VEHICLE_DATA_SCOPE_MISSING"
        if (!state.region.equals("EU", true) && !state.region.equals("Europe", true)) {
            blockers += "FLEET_API_REGION_UNSUPPORTED"
        }
        if (!state.proxyConfigured) blockers += "COMMAND_PROXY_NOT_CONFIGURED"
        if (!state.proxyTlsVerified) blockers += "COMMAND_PROXY_TLS_NOT_VERIFIED"
        val readOnlyBlockers = blockers.toList()
        if (!state.grantedScopes.containsAll(COMMAND_SCOPES)) blockers += "VEHICLE_COMMAND_SCOPE_MISSING"
        if (!state.virtualKeyPaired) blockers += "VIRTUAL_KEY_NOT_PAIRED"
        if (!state.vehicleIdentityVerified) blockers += "VEHICLE_IDENTITY_NOT_VERIFIED"
        return TeslaFleetApiReadiness(
            readyForReadOnlyData = readOnlyBlockers.isEmpty(),
            readyForVehicleCommands = blockers.isEmpty(),
            blockers = blockers.distinct()
        )
    }
}
