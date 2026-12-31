package com.autodiag.core.control

import com.autodiag.core.can.CanFrame
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SlcanTxSessionTest {
    private class FakeChannel(
        private val outcomes: MutableList<Result<Unit>> = mutableListOf(),
    ) : SlcanTxCommandChannel {
        override var isConnected: Boolean = true
        val commands = mutableListOf<String>()

        override suspend fun writeCommandAndAwaitAck(
            command: String,
            timeoutMs: Long,
        ): Result<Unit> {
            commands += command
            assertTrue(timeoutMs > 0L)
            return if (outcomes.isEmpty()) Result.success(Unit) else outcomes.removeAt(0)
        }
    }

    @Test
    fun requiresAcknowledgedOpenBeforeSending() =
        runBlocking {
            val channel = FakeChannel()
            val session = SlcanTxSession(channel)

            assertTrue(session.sendDataFrame(CanFrame(0x123, byteArrayOf(0x01))).isFailure)
            assertTrue(channel.commands.isEmpty())
            assertEquals(SlcanTxSessionState.CLOSED, session.state)

            assertTrue(session.open().isSuccess)
            assertEquals(listOf("O\r"), channel.commands)
            assertEquals(SlcanTxSessionState.OPEN, session.state)
        }

    @Test
    fun sendsOneStandardFrameAndClosesInOrder() =
        runBlocking {
            val channel = FakeChannel()
            val session = SlcanTxSession(channel)

            assertTrue(session.open().isSuccess)
            val sent =
                session.sendDataFrame(
                    CanFrame(0x123, byteArrayOf(0x0A, 0xBB.toByte())),
                )
            assertTrue(sent.isSuccess)
            assertTrue(session.close().isSuccess)

            assertEquals(listOf("O\r", "t12320ABB\r", "C\r"), channel.commands)
            assertTrue(channel.commands.all { it.last() == '\r' })
            assertEquals(SlcanTxSessionState.CLOSED, session.state)
        }

    @Test
    fun rejectsRemoteFramesWithoutWritingToChannel() =
        runBlocking {
            val channel = FakeChannel()
            val session = SlcanTxSession(channel)
            assertTrue(session.open().isSuccess)

            val result =
                session.sendDataFrame(
                    CanFrame(0x123, isRemote = true, remoteDlc = 8),
                )

            assertTrue(result.isFailure)
            assertEquals(listOf("O\r"), channel.commands)
            assertEquals(SlcanTxSessionState.OPEN, session.state)
        }

    @Test
    fun uncertainFrameAcknowledgementFaultsSessionAndIsNeverRetried() =
        runBlocking {
            val channel =
                FakeChannel(
                    mutableListOf(
                        Result.success(Unit),
                        Result.failure(IllegalStateException("ACK timeout")),
                    ),
                )
            val session = SlcanTxSession(channel)
            assertTrue(session.open().isSuccess)

            assertTrue(session.sendDataFrame(CanFrame(0x123, byteArrayOf(0x01))).isFailure)
            assertEquals(SlcanTxSessionState.FAULTED, session.state)
            assertTrue(session.sendDataFrame(CanFrame(0x123, byteArrayOf(0x02))).isFailure)
            assertEquals(listOf("O\r", "t123101\r"), channel.commands)
        }

    @Test
    fun failedOpenFaultsSessionAndDoesNotAttemptFrame() =
        runBlocking {
            val channel =
                FakeChannel(
                    mutableListOf(Result.failure(IllegalStateException("open rejected"))),
                )
            val session = SlcanTxSession(channel)

            assertTrue(session.open().isFailure)
            assertEquals(SlcanTxSessionState.FAULTED, session.state)
            assertFalse(session.sendDataFrame(CanFrame(0x123, byteArrayOf(0x01))).isSuccess)
            assertEquals(listOf("O\r"), channel.commands)
        }

    @Test
    fun recoveryRequiresDisconnectedChannelAndNeverReplays() =
        runBlocking {
            val channel =
                FakeChannel(
                    mutableListOf(
                        Result.success(Unit),
                        Result.failure(IllegalStateException("ACK timeout")),
                    ),
                )
            val session = SlcanTxSession(channel)
            assertTrue(session.open().isSuccess)
            assertTrue(session.sendDataFrame(CanFrame(0x123, byteArrayOf(0x01))).isFailure)
            assertEquals(SlcanTxSessionState.FAULTED, session.state)

            var resetRejectedWhileConnected = false
            try {
                session.resetAfterChannelDisconnect()
            } catch (_: IllegalStateException) {
                resetRejectedWhileConnected = true
            }
            assertTrue(resetRejectedWhileConnected)

            channel.isConnected = false
            session.resetAfterChannelDisconnect()
            assertEquals(SlcanTxSessionState.CLOSED, session.state)
            assertEquals(listOf("O\r", "t123101\r"), channel.commands)
        }
}
