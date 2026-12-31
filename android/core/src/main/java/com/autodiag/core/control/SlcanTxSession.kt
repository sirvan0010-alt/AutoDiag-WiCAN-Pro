package com.autodiag.core.control

import com.autodiag.core.can.CanFrame
import com.autodiag.core.can.SlcanCodec
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Narrow SLCAN command-session state machine.
 *
 * This is a protocol/bench foundation only. It is not wired to the app or a live
 * vehicle. A future production provider must resolve an opaque verified semantic
 * command, enforce the complete authorization policy, and supply a channel whose
 * ACK handling is bound to the active TCP session.
 */
internal interface SlcanTxCommandChannel {
    val isConnected: Boolean

    suspend fun writeCommandAndAwaitAck(
        command: String,
        timeoutMs: Long,
    ): Result<Unit>
}

internal enum class SlcanTxSessionState {
    CLOSED,
    OPENING,
    OPEN,
    CLOSING,
    FAULTED,
}

internal class SlcanTxSession(
    private val channel: SlcanTxCommandChannel,
    private val acknowledgementTimeoutMs: Long = 1_500L,
) {
    private val mutex = Mutex()

    @Volatile
    var state: SlcanTxSessionState = SlcanTxSessionState.CLOSED
        private set

    init {
        require(acknowledgementTimeoutMs > 0L)
    }

    suspend fun open(): Result<Unit> =
        mutex.withLock {
            if (state != SlcanTxSessionState.CLOSED) {
                return@withLock failure("SLCAN session is not closed")
            }
            state = SlcanTxSessionState.OPENING
            val result = exchange("O\\r")
            state =
                if (result.isSuccess) {
                    SlcanTxSessionState.OPEN
                } else {
                    SlcanTxSessionState.FAULTED
                }
            result
        }

    /**
     * Sends one classic-CAN data frame after the channel has acknowledged O.
     * Remote frames are intentionally excluded from this vehicle-control path.
     * An uncertain ACK faults the session; the command is never retried.
     */
    suspend fun sendDataFrame(frame: CanFrame): Result<Unit> =
        mutex.withLock {
            if (state != SlcanTxSessionState.OPEN) {
                return@withLock failure("SLCAN session is not open")
            }
            if (frame.isRemote) {
                return@withLock failure("Remote CAN frames are not allowed for controlled TX")
            }
            val result = exchange(SlcanCodec.encode(frame))
            if (result.isFailure) state = SlcanTxSessionState.FAULTED
            result
        }

    suspend fun close(): Result<Unit> =
        mutex.withLock {
            if (state == SlcanTxSessionState.CLOSED) {
                return@withLock Result.success(Unit)
            }
            if (state != SlcanTxSessionState.OPEN) {
                return@withLock failure("SLCAN session cannot be closed from state $state")
            }
            state = SlcanTxSessionState.CLOSING
            val result = exchange("C\\r")
            state =
                if (result.isSuccess) {
                    SlcanTxSessionState.CLOSED
                } else {
                    SlcanTxSessionState.FAULTED
                }
            result
        }

    /**
     * Recovery is permitted only after the underlying channel is disconnected.
     * This method does not reconnect or replay any command.
     */
    suspend fun resetAfterChannelDisconnect() =
        mutex.withLock {
            check(!channel.isConnected) {
                "SLCAN session can only reset after the channel is disconnected"
            }
            state = SlcanTxSessionState.CLOSED
        }

    private suspend fun exchange(command: String): Result<Unit> =
        try {
            check(channel.isConnected) { "SLCAN command channel is disconnected" }
            channel.writeCommandAndAwaitAck(command, acknowledgementTimeoutMs)
        } catch (cancelled: CancellationException) {
            state = SlcanTxSessionState.FAULTED
            throw cancelled
        } catch (failure: Throwable) {
            Result.failure(failure)
        }

    private fun failure(message: String): Result<Unit> = Result.failure(IllegalStateException(message))
}
