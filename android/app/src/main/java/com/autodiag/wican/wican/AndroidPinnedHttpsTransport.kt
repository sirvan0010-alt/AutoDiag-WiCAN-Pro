package com.autodiag.wican.wican

import com.autodiag.core.wican.WiCanProHttpResponse
import com.autodiag.core.wican.WiCanProPinnedHttpsTransport
import java.net.URL
import java.security.MessageDigest
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager

/**
 * HTTPS-only WiCAN transport with explicit SHA-256 leaf-certificate pinning.
 * The default hostname verifier remains enabled; redirects and cleartext fallback are disabled.
 */
class AndroidPinnedHttpsTransport : WiCanProPinnedHttpsTransport {
    override fun get(
        url: String,
        bearerToken: String,
        expectedCertificateSha256: String
    ): WiCanProHttpResponse {
        require(url.startsWith("https://", ignoreCase = true)) { "HTTPS is required" }
        require(expectedCertificateSha256.matches(Regex("[0-9a-fA-F]{64}"))) {
            "A SHA-256 certificate pin is required"
        }
        require(bearerToken.matches(Regex("wct_[0-9a-fA-F]{32}"))) {
            "A WiCAN per-app token is required"
        }

        val pin = expectedCertificateSha256.lowercase()
        val trustManager = object : X509TrustManager {
            override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()

            override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?) {
                throw CertificateException("Client certificates are not used")
            }

            override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) {
                val leaf = chain?.firstOrNull() ?: throw CertificateException("Missing TLS certificate")
                leaf.checkValidity()
                val actual = MessageDigest.getInstance("SHA-256")
                    .digest(leaf.encoded)
                    .joinToString("") { "%02x".format(it) }
                if (actual != pin) throw CertificateException("WiCAN certificate fingerprint mismatch")
            }
        }
        val context = SSLContext.getInstance("TLS")
        context.init(null, arrayOf<TrustManager>(trustManager), null)

        val connection = URL(url).openConnection() as? HttpsURLConnection
            ?: throw IllegalArgumentException("WiCAN endpoint is not HTTPS")
        try {
            connection.requestMethod = "GET"
            connection.connectTimeout = 5_000
            connection.readTimeout = 5_000
            connection.instanceFollowRedirects = false
            connection.setRequestProperty("Accept", "application/json")
            connection.setRequestProperty("Authorization", "Bearer " + bearerToken)
            connection.sslSocketFactory = context.socketFactory
            connection.connect()

            val peer = connection.serverCertificates.firstOrNull() as? X509Certificate
                ?: throw CertificateException("Missing WiCAN peer certificate")
            val peerFingerprint = MessageDigest.getInstance("SHA-256")
                .digest(peer.encoded)
                .joinToString("") { "%02x".format(it) }
            if (peerFingerprint != pin) throw CertificateException("WiCAN certificate fingerprint mismatch")

            val status = connection.responseCode
            val stream = if (status in 200..299) connection.inputStream else connection.errorStream
            val body = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            return WiCanProHttpResponse(status, body, peerFingerprint)
        } finally {
            connection.disconnect()
        }
    }
}
