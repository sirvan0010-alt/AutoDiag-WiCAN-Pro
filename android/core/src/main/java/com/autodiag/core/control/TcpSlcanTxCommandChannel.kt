package com.autodiag.core.control

import com.autodiag.core.can.SlcanCodec
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.EOFException
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException

/**
 * Dedicated TCP command channel for isolated SLCAN bench integration.
 *
 * It deliberately owns a separate socket: the ELM327/RX reader must never race
 * this channel for acknowledgement bytes. Only O, C and validated classic-CAN
 * data-frame commands are accepted. Any uncertain ACK closes the socket and
 * requires an explicit reconnect; commands are never retried.
 *
 * This is not a production vehicle provider and is not wired to automation.
 */
internal class TcpSlcanTxCommandChannel : SlcanTxCommandChannel {
    private val mutex = Mutex()

    @Volatile
    private var socket: Socket? = null

    override val isConnected: Boolean
        get() = socket?.let {
            it.isConnected && !it.isClosed && !it.isInputShutdown && !it.isOutputShutdown
        } == true

    suspend fun connect(
        host: String,
        port: Int,
        connectTimeoutMs: Long = DEFAULT_CONNECT_TIMEOUT_MS,
    ): Result<Unit> =
        mutex.withLock {
            if (isConnected) return@withLock Result.failure(IllegalStateException("SLCAN channel is already connected"))
            if (host.isBlank() || port !in 1..65_535 || connectTimeoutMs !in 1L..30_000L) {
                return@withLock Result.failure(IllegalArgumentException("Invalid SLCAN TCP endpoint or timeout"))
            }

            try {
                withContext(Dispatchers.IO) {
                    val candidate = Socket()
                    try {
                        candidate.tcpNoDelay = true
                        candidate.connect(InetSocketAddress(host, port), connectTimeoutMs.toInt())
                        socket = candidate
                    } catch (failure: Throwable) {
                        runCatching { candidate.close() }
                        throw failure
                    }
                }
                Result.success(Unit)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                closeSocket()
                Result.failure(failure)
            }
        }

    override suspend fun writeCommandAndAwaitAck(
        command: String,
        timeoutMs: Long,
    ): Result<Unit> =
        mutex.withLock {
            if (!isSupportedCommand(command)) {
                return@withLock Result.failure(IllegalArgumentException("Unsupported SLCAN command"))
            }
            if (timeoutMs !in 1L..30_000L) {
                return@withLock Result.failure(IllegalArgumentException("Invalid SLCAN acknowledgement timeout"))
            }
            val current = socket
                ?: return@withLock Result.failure(IllegalStateException("SLCAN TCP channel is disconnected"))

            try {
                withContext(Dispatchers.IO) {
                    current.soTimeout = timeoutMs.toInt()
                    current.getOutputStream().write(command.toByteArray(Charsets.US_ASCII))
                    current.getOutputStream().flush()

                    // The inspected WiCAN firmware acknowledges a complete SLCAN
                    // command with a single CR. Any payload/echo is ambiguous and
                    // is rejected rather than being mistaken for a successful ACK.
                    val acknowledgement = current.getInputStream().read()
                    when {
                        acknowledgement < 0 -> throw EOFException("SLCAN peer closed before acknowledgement")
                        acknowledgement != CR_CODE -> throw IOException("Unexpected SLCAN acknowledgement byte")
                    }
                }
                Result.success(Unit)
            } catch (cancelled: CancellationException) {
                closeSocketIfCurrent(current)
                throw cancelled
            } catch (failure: Exception) {
                // Timeout, malformed ACK, EOF and I/O errors all make command
                // completion uncertain. Tear down the session; never retry.
                closeSocketIfCurrent(current)
                Result.failure(failure)
            }
        }

    suspend fun disconnect() {
        mutex.withLock { closeSocket() }
    }

    private fun isSupportedCommand(command: String): Boolean {
        if (command == "O\r" || command == "C\r") return true
        if (!command.endsWith("\r") || command.count { it == '\r' } != 1) return false
        val frame = SlcanCodec.decode(command) ?: return false
        return !frame.isRemote
    }

    private fun closeSocketIfCurrent(expected: Socket) {
        if (socket === expected) closeSocket() else runCatching { expected.close() }
    }

    private fun closeSocket() {
        runCatching { socket?.close() }
        socket = null
    }

    private companion object {
        const val DEFAULT_CONNECT_TIMEOUT_MS = 3_000L
        const val CR_CODE = 13
    }
}
