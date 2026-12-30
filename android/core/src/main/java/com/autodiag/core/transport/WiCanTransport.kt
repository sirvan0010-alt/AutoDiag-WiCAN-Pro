package com.autodiag.core.transport

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

enum class ConnectionState { DISCONNECTED, CONNECTING, CONNECTED, RECONNECTING, ERROR }

enum class TransportMode { ELM327, SLCAN_RAW, SIMULATOR }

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
    val metrics: StateFlow<TransportMetrics>
    suspend fun connect(config: TransportConfig): Result<Unit>
    suspend fun disconnect()
    suspend fun sendDiagnosticRequest(request: ReadOnlyDiagnosticRequest): Result<Unit>
    fun observeIncoming(): Flow<ByteArray>
}
