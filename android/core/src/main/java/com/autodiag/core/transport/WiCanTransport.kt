package com.autodiag.core.transport

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

enum class ConnectionState { DISCONNECTED, CONNECTING, CONNECTED, RECONNECTING, ERROR }

enum class TransportMode { ELM327, SLCAN_RAW, SIMULATOR }

/**
 * Atomic connection state and monotonically increasing generation for each
 * successfully established transport session. The generation changes even
 * when a very fast reconnect causes intermediate states to be conflated by StateFlow.
 */
data class TransportConnectionSession(
    val state: ConnectionState,
    val generation: Long
)

data class TransportConfig(
    val host: String,
    val port: Int,
    val mode: TransportMode = TransportMode.ELM327,
    val connectTimeoutMs: Long = 5_000,
    val readTimeoutMs: Long = 3_000,
    val autoReconnect: Boolean = true
)

/**
 * Live diagnostic transport. Its public write surface accepts only validated
 * read-only ELM327 requests, never arbitrary bytes or raw CAN frames.
 */
interface WiCanTransport {
    val name: String
    val state: ConnectionState

    /**
     * Emits a new generation for every successfully established connection.
     * Consumers must use the generation, not only state transitions, to reset
     * session-scoped parsers across rapid reconnects.
     */
    val connectionSession: StateFlow<TransportConnectionSession>

    val metrics: StateFlow<TransportMetrics>
    suspend fun connect(config: TransportConfig): Result<Unit>
    suspend fun disconnect()
    suspend fun sendDiagnosticRequest(request: ReadOnlyDiagnosticRequest): Result<Unit>
    fun observeIncoming(): Flow<ByteArray>
}
