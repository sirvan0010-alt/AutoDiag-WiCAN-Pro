package com.autodiag.core.wican

import org.json.JSONObject
import java.net.URI

data class WiCanProHttpResponse(
    val statusCode: Int,
    val body: String,
    /** SHA-256 of the peer's leaf certificate, observed by the TLS transport. */
    val peerCertificateSha256: String
)

/**
 * The implementation must use HTTPS, validate the actual peer certificate
 * against expectedCertificateSha256, retain hostname validation and enforce
 * bounded connect/read timeouts. It must never downgrade to HTTP.
 */
interface WiCanProPinnedHttpsTransport {
    fun get(
        url: String,
        bearerToken: String,
        expectedCertificateSha256: String
    ): WiCanProHttpResponse
}

data class WiCanProReadOnlySnapshot(
    val info: WiCanProDeviceInfo,
    val health: WiCanProHealth,
    val certificateSha256: String
)

/**
 * Read-only firmware-6 client. The user must verify the fingerprint out of band
 * in WiCAN's Web server settings before storing it. Only fixed GET routes exist.
 */
class WiCanProReadOnlyClient(
    baseUrl: String,
    private val appToken: String,
    certificateSha256: String,
    private val transport: WiCanProPinnedHttpsTransport
) {
    private val base = normalizeBaseUrl(baseUrl)
    private val pinnedFingerprint = normalizeFingerprint(certificateSha256)

    init {
        require(appToken.matches(Regex("wct_[0-9a-fA-F]{32}"))) {
            "A WiCAN per-app token is required; admin passwords are not accepted here"
        }
    }

    fun readSnapshot(): WiCanProReadOnlySnapshot {
        val auth = get("/api/auth/state")
        val root = JSONObject(auth.body)
        val https = root.optJSONObject("https")
            ?: throw IllegalStateException("WiCAN HTTPS state is missing")
        val reportedFingerprint = normalizeFingerprint(https.optString("fingerprint", ""))
        require(https.optBoolean("enabled", false) && https.optBoolean("running", false)) {
            "WiCAN HTTPS is not enabled and running"
        }
        require(https.optBoolean("secure", false)) {
            "WiCAN auth-state request did not arrive over HTTPS"
        }
        require(reportedFingerprint == pinnedFingerprint) {
            "WiCAN certificate fingerprint differs from the user-approved pin"
        }

        val infoResponse = get("/api/info")
        val statusResponse = get("/api/status")
        val info = WiCanProDeviceInfo.parse(infoResponse.body)
        require(info.isWiCanPro) { "Connected device is not WiCAN PRO" }
        val compatibility = WiCanProCompatibility.evaluate(info)
        require(compatibility.supported) { compatibility.reason }
        return WiCanProReadOnlySnapshot(
            info = info,
            health = WiCanProHealth.parse(statusResponse.body),
            certificateSha256 = pinnedFingerprint
        )
    }

    private fun get(path: String): WiCanProHttpResponse {
        val response = transport.get(
            url = base + path,
            bearerToken = appToken,
            expectedCertificateSha256 = pinnedFingerprint
        )
        require(response.peerCertificateSha256.equals(pinnedFingerprint, ignoreCase = true)) {
            "TLS peer certificate pin mismatch"
        }
        require(response.statusCode in 200..299) {
            "WiCAN API request failed with HTTP " + response.statusCode
        }
        return response
    }

    companion object {
        private fun normalizeBaseUrl(value: String): String {
            val uri = URI(value.trim())
            require(uri.scheme.equals("https", ignoreCase = true)) { "WiCAN API requires HTTPS" }
            require(!uri.host.isNullOrBlank()) { "WiCAN host is required" }
            require(uri.userInfo == null && uri.query == null && uri.fragment == null) {
                "WiCAN URL must not contain credentials, query or fragment"
            }
            require(uri.rawPath.isNullOrEmpty() || uri.rawPath == "/") {
                "WiCAN base URL must not include a path"
            }
            val port = if (uri.port == -1 || uri.port == 443) "" else ":" + uri.port
            return "https://" + uri.host + port
        }

        private fun normalizeFingerprint(value: String): String {
            val normalized = value.replace(":", "").replace(" ", "").lowercase()
            require(normalized.matches(Regex("[0-9a-f]{64}"))) {
                "A verified SHA-256 certificate fingerprint is required"
            }
            return normalized
        }
    }
}
