package com.autodiag.core.control

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketTimeoutException
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

class TcpSlcanTxCommandChannelTest {
    @Test
    fun sendsOnlyAcknowledgedOpenAndValidatedDataCommands() = runBlocking {
        val server = ServerSocket(0)
        val received = LinkedBlockingQueue<String>()
        val peerThread = Thread {
            try {
                server.accept().use { peer ->
                    repeat(2) {
                        received.offer(readCommand(peer))
                        peer.getOutputStream().write(13)
                        peer.getOutputStream().flush()
                    }
                }
            } catch (_: Exception) {
                // The test closes the listener/peer during cleanup.
            }
        }.apply {
            isDaemon = true
            start()
        }
        val channel = TcpSlcanTxCommandChannel()

        try {
            assertTrue(channel.connect("127.0.0.1", server.localPort).isSuccess)
            assertTrue(channel.writeCommandAndAwaitAck("X\r", 500L).isFailure)
            assertTrue(channel.isConnected)

            assertTrue(channel.writeCommandAndAwaitAck("O\r", 500L).isSuccess)
            assertTrue(channel.writeCommandAndAwaitAck("t12320AABB\r", 500L).isSuccess)
            assertEquals("O\r", received.poll(2, TimeUnit.SECONDS))
            assertEquals("t12320AABB\r", received.poll(2, TimeUnit.SECONDS))
        } finally {
            channel.disconnect()
            runCatching { server.close() }
            peerThread.join(1_000L)
        }
    }

    @Test
    fun rejectsRemoteFramesBeforeWritingToSocket() = runBlocking {
        val server = ServerSocket(0)
        val channel = TcpSlcanTxCommandChannel()
        var peer: Socket? = null

        try {
            assertTrue(channel.connect("127.0.0.1", server.localPort).isSuccess)
            peer = server.accept().apply { soTimeout = 150 }
            assertTrue(channel.writeCommandAndAwaitAck("r1238\r", 500L).isFailure)
            assertTrue(channel.isConnected)

            var timedOut = false
            try {
                peer.getInputStream().read()
            } catch (_: SocketTimeoutException) {
                timedOut = true
            }
            assertTrue("A rejected remote-frame command must not reach the socket", timedOut)
        } finally {
            channel.disconnect()
            runCatching { peer?.close() }
            runCatching { server.close() }
        }
    }

    @Test
    fun malformedAcknowledgementClosesChannelWithoutRetry() = runBlocking {
        val server = ServerSocket(0)
        val received = LinkedBlockingQueue<String>()
        val peerThread = Thread {
            try {
                server.accept().use { peer ->
                    received.offer(readCommand(peer))
                    peer.getOutputStream().write("OK\r".toByteArray(Charsets.US_ASCII))
                    peer.getOutputStream().flush()
                }
            } catch (_: Exception) {
                // Expected when the client closes after rejecting the response.
            }
        }.apply {
            isDaemon = true
            start()
        }
        val channel = TcpSlcanTxCommandChannel()

        try {
            assertTrue(channel.connect("127.0.0.1", server.localPort).isSuccess)
            assertTrue(channel.writeCommandAndAwaitAck("O\r", 500L).isFailure)
            assertFalse(channel.isConnected)
            assertEquals("O\r", received.poll(2, TimeUnit.SECONDS))
        } finally {
            channel.disconnect()
            runCatching { server.close() }
            peerThread.join(1_000L)
        }
    }

    @Test
    fun acknowledgementTimeoutClosesChannelAndDoesNotRetry() = runBlocking {
        val server = ServerSocket(0)
        val received = LinkedBlockingQueue<String>()
        val peerThread = Thread {
            try {
                server.accept().use { peer ->
                    received.offer(readCommand(peer))
                    Thread.sleep(500L)
                }
            } catch (_: Exception) {
                // Expected when the client closes after the ACK timeout.
            }
        }.apply {
            isDaemon = true
            start()
        }
        val channel = TcpSlcanTxCommandChannel()

        try {
            assertTrue(channel.connect("127.0.0.1", server.localPort).isSuccess)
            assertTrue(channel.writeCommandAndAwaitAck("O\r", 100L).isFailure)
            assertFalse(channel.isConnected)
            assertEquals("O\r", received.poll(2, TimeUnit.SECONDS))
        } finally {
            channel.disconnect()
            runCatching { server.close() }
            peerThread.join(1_000L)
        }
    }

    private fun readCommand(socket: Socket): String {
        val bytes = ArrayList<Byte>()
        while (true) {
            val value = socket.getInputStream().read()
            check(value >= 0) { "Client closed before terminating the SLCAN command" }
            bytes += value.toByte()
            if (value == 13) return bytes.toByteArray().toString(Charsets.US_ASCII)
            check(bytes.size <= 32) { "SLCAN command exceeded the test bound" }
        }
    }
}
