package com.autodiag.core.wican

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class WiCanProReadOnlyClientTest {
    private val fingerprint = "a".repeat(64)

    @Test
    fun readsOnlyDocumentedIdentityAndHealthRoutesOverPinnedHttps() {
        val transport = FakeTransport(fingerprint)
        val client = WiCanProReadOnlyClient(
            "https://192.168.1.23",
            "wct_" + "b".repeat(32),
            fingerprint,
            transport
        )
        val snapshot = client.readSnapshot()
        assertEquals("WiCAN-PRO", snapshot.info.hardwareVersion)
        assertEquals("6.0.0-beta.19", snapshot.info.firmwareVersion)
        assertEquals(listOf("/api/auth/state", "/api/info", "/api/status"), transport.paths)
    }

    @Test
    fun rejectsCleartextAndUnpinnedCertificate() {
        assertFailsWith<IllegalArgumentException> {
            WiCanProReadOnlyClient(
                "http://192.168.1.23",
                "wct_" + "b".repeat(32),
                fingerprint,
                FakeTransport(fingerprint)
            )
        }
        val client = WiCanProReadOnlyClient(
            "https://192.168.1.23",
            "wct_" + "b".repeat(32),
            fingerprint,
            FakeTransport("c".repeat(64))
        )
        assertFailsWith<IllegalArgumentException> { client.readSnapshot() }
    }

    private class FakeTransport(
        private val peerFingerprint: String
    ) : WiCanProPinnedHttpsTransport {
        val paths = mutableListOf<String>()

        override fun get(
            url: String,
            bearerToken: String,
            expectedCertificateSha256: String
        ): WiCanProHttpResponse {
            check(bearerToken.startsWith("wct_"))
            paths += url.substringAfter("192.168.1.23")
            val body = when (paths.last()) {
                "/api/auth/state" -> """{"https":{"enabled":true,"running":true,"secure":true,"fingerprint":"$peerFingerprint"}}"""
                "/api/info" -> """{"device_type":"wican_pro","model":"WiCAN Pro","hw_version":"WiCAN-PRO","fw_version":"6.0.0-beta.19","device_id":"0123456789ab","api_level":6}"""
                "/api/status" -> """{"version":"6.0.0-beta.19","bits":{"awake":true,"sta_connected":true},"health":{"faults":0}}"""
                else -> error("Unexpected route")
            }
            return WiCanProHttpResponse(200, body, peerFingerprint)
        }
    }
}
