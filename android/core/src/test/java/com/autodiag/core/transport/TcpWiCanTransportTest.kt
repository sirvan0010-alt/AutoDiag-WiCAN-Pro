package com.autodiag.core.transport

import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

class TcpWiCanTransportTest {
    @Test
    fun automaticReconnectPublishesANewConnectionGeneration() = runBlocking {
        val server = ServerSocket(0)
        val acceptedSockets = LinkedBlockingQueue<Socket>()
        val acceptThread = Thread {
            try {
                repeat(2) {
                    acceptedSockets.put(server.accept())
                }
            } catch (_: Exception) {
                // Closing the server socket ends the accept loop during cleanup.
            }
        }.apply {
            isDaemon = true
            start()
        }
        val transport = TcpWiCanTransport()

        try {
            val config = TransportConfig(
                host = "127.0.0.1",
                port = server.localPort,
                connectTimeoutMs = 1_000,
                readTimeoutMs = 1_000,
                autoReconnect = true
            )

            assertTrue(transport.connect(config).isSuccess)
            val firstSocket = acceptedSockets.poll(3, TimeUnit.SECONDS)
            assertNotNull("The first TCP session was not accepted", firstSocket)
            assertEquals(1L, transport.connectionSession.value.generation)
            assertEquals(ConnectionState.CONNECTED, transport.connectionSession.value.state)

            // Closing the peer forces the real reader/reconnect path.
            firstSocket!!.close()

            withTimeout(8_000L) {
                while (transport.connectionSession.value.generation < 2L) {
                    delay(20L)
                }
            }

            assertEquals(2L, transport.connectionSession.value.generation)
            assertEquals(ConnectionState.CONNECTED, transport.connectionSession.value.state)
            val secondSocket = acceptedSockets.poll(3, TimeUnit.SECONDS)
            assertNotNull("The reconnect did not establish a second TCP session", secondSocket)
        } finally {
            transport.disconnect()
            while (true) {
                val socket = acceptedSockets.poll() ?: break
                runCatching { socket.close() }
            }
            runCatching { server.close() }
            acceptThread.join(1_000L)
        }
    }

    @Test
    fun refusesValidatedDiagnosticRequestOutsideElm327Mode() = runBlocking {
        val server = ServerSocket(0)
        val transport = TcpWiCanTransport()
        var peer: Socket? = null
        try {
            assertTrue(
                transport.connect(
                    TransportConfig(
                        host = "127.0.0.1",
                        port = server.localPort,
                        mode = TransportMode.SLCAN_RAW,
                        readTimeoutMs = 1_000
                    )
                ).isSuccess
            )
            peer = server.accept()
            assertTrue(
                transport.sendDiagnosticRequest(ReadOnlyDiagnosticRequest.parse("010C")).isFailure
            )
            assertEquals(0, peer.getInputStream().available())
        } finally {
            transport.disconnect()
            runCatching { peer?.close() }
            runCatching { server.close() }
        }
    }

    @Test
    fun sendsValidatedReadOnlyRequestAsElm327Text() = runBlocking {
        val server = ServerSocket(0)
        val transport = TcpWiCanTransport()
        var peer: Socket? = null
        try {
            assertTrue(
                transport.connect(
                    TransportConfig(
                        host = "127.0.0.1",
                        port = server.localPort,
                        mode = TransportMode.ELM327,
                        readTimeoutMs = 1_000
                    )
                ).isSuccess
            )
            peer = server.accept().apply { soTimeout = 2_000 }
            assertTrue(
                transport.sendDiagnosticRequest(ReadOnlyDiagnosticRequest.parse("010C")).isSuccess
            )

            val received = ByteArray(5)
            var offset = 0
            while (offset < received.size) {
                val count = peer.getInputStream().read(received, offset, received.size - offset)
                check(count >= 0) { "TCP peer closed before the complete ELM327 request arrived" }
                offset += count
            }
            assertEquals("010C\r", String(received, Charsets.US_ASCII))
        } finally {
            transport.disconnect()
            runCatching { peer?.close() }
            runCatching { server.close() }
        }
    }
}
