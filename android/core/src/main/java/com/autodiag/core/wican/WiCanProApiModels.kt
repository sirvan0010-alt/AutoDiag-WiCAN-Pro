package com.autodiag.core.wican

import org.json.JSONObject

/**
 * Parsed identity from GET /api/info on WiCAN PRO firmware 6.
 * The API level is checked separately from the human-readable firmware string.
 */
data class WiCanProDeviceInfo(
    val deviceType: String,
    val model: String,
    val hardwareVersion: String,
    val firmwareVersion: String,
    val deviceId: String,
    val apiLevel: Int
) {
    val isWiCanPro: Boolean get() = deviceType.equals("wican_pro", ignoreCase = true)

    companion object {
        fun parse(json: String): WiCanProDeviceInfo {
            val obj = JSONObject(json)
            return WiCanProDeviceInfo(
                deviceType = obj.requiredString("device_type"),
                model = obj.requiredString("model"),
                hardwareVersion = obj.requiredString("hw_version"),
                firmwareVersion = obj.requiredString("fw_version"),
                deviceId = obj.requiredString("device_id"),
                apiLevel = obj.requiredInt("api_level")
            )
        }
    }
}

/** Selected health fields from GET /api/status; unknown future fields are ignored. */
data class WiCanProHealth(
    val firmwareVersion: String?,
    val awake: Boolean?,
    val sleep: Boolean?,
    val wifiConnected: Boolean?,
    val mqttConnected: Boolean?,
    val bleConnected: Boolean?,
    val unexpectedResets: Int?,
    val faultCount: Int?
) {
    companion object {
        fun parse(json: String): WiCanProHealth {
            val root = JSONObject(json)
            val bits = root.optJSONObject("bits")
            val health = root.optJSONObject("health")
            return WiCanProHealth(
                firmwareVersion = root.optNullableString("version"),
                awake = bits?.optNullableBoolean("awake"),
                sleep = bits?.optNullableBoolean("sleep"),
                wifiConnected = bits?.optNullableBoolean("sta_connected"),
                mqttConnected = bits?.optNullableBoolean("mqtt_connected"),
                bleConnected = bits?.optNullableBoolean("ble_connected"),
                unexpectedResets = root.optNullableInt("unexpected_resets"),
                faultCount = health?.optNullableInt("faults")
            )
        }
    }
}

data class WiCanCompatibility(
    val supported: Boolean,
    val reason: String
)

object WiCanProCompatibility {
    const val MINIMUM_DOCUMENTED_API_LEVEL = 6

    fun evaluate(info: WiCanProDeviceInfo): WiCanCompatibility = when {
        !info.isWiCanPro -> WiCanCompatibility(false, "DEVICE_IS_NOT_WICAN_PRO")
        info.apiLevel < MINIMUM_DOCUMENTED_API_LEVEL ->
            WiCanCompatibility(false, "API_LEVEL_UNSUPPORTED")
        info.firmwareVersion.isBlank() ->
            WiCanCompatibility(false, "FIRMWARE_VERSION_MISSING")
        else -> WiCanCompatibility(true, "WICAN_PRO_API_LEVEL_SUPPORTED")
    }
}

private fun JSONObject.requiredString(key: String): String {
    val value = optString(key, "").trim()
    require(value.isNotEmpty()) { "Missing required WiCAN field: $key" }
    return value
}

private fun JSONObject.requiredInt(key: String): Int {
    require(has(key) && !isNull(key)) { "Missing required WiCAN field: $key" }
    return getInt(key)
}

private fun JSONObject.optNullableString(key: String): String? =
    if (!has(key) || isNull(key)) null else optString(key).takeIf { it.isNotBlank() }

private fun JSONObject.optNullableInt(key: String): Int? =
    if (!has(key) || isNull(key)) null else optInt(key)

private fun JSONObject.optNullableBoolean(key: String): Boolean? =
    if (!has(key) || isNull(key)) null else optBoolean(key)
