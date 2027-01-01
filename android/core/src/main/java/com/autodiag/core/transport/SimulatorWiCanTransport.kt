package com.autodiag.core.transport

// Dedicated simulator discovery regression coverage is maintained in SimulatorPathTest.

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/**
 * Deterministic in-process ELM327-like transport for UI and CI tests.
 * No sockets and no real vehicle data. Simulator responses are explicitly synthetic.
 */
class SimulatorWiCanTransport : WiCanTransport {
    override val name: String = "Simulator"

    private val _state = MutableStateFlow(ConnectionState.DISCONNECTED)
    override val state: ConnectionState get() = _state.value

    private val _connectionSession = MutableStateFlow(
        TransportConnectionSession(ConnectionState.DISCONNECTED, generation = 0L)
    )
    override val connectionSession: StateFlow<TransportConnectionSession> =
        _connectionSession.asStateFlow()

    private val _metrics = MutableStateFlow(TransportMetrics())
    override val metrics: StateFlow<TransportMetrics> = _metrics.asStateFlow()

    private val stream = MutableSharedFlow<ByteArray>(extraBufferCapacity = 64)

    override suspend fun connect(config: TransportConfig): Result<Unit> {
        updateState(ConnectionState.CONNECTED, newSession = true)
        _metrics.value = TransportMetrics(connectedAtMs = System.currentTimeMillis())
        return Result.success(Unit)
    }

    override suspend fun disconnect() {
        updateState(ConnectionState.DISCONNECTED)
        _metrics.value = TransportMetrics()
    }

    override suspend fun sendDiagnosticRequest(request: ReadOnlyDiagnosticRequest): Result<Unit> = runCatching {
        val bytes = request.toWireBytes()
        val body = responseFor(request.command)
        val response = (body + "\r\n>").toByteArray(Charsets.US_ASCII)
        stream.emit(response)
        val now = System.currentTimeMillis()
        _metrics.update {
            it.copy(
                txChunks = it.txChunks + 1,
                txBytes = it.txBytes + bytes.size,
                rxChunks = it.rxChunks + 1,
                rxBytes = it.rxBytes + response.size,
                lastTxAtMs = now,
                lastRxAtMs = now
            )
        }
    }

    override fun observeIncoming(): Flow<ByteArray> = stream.asSharedFlow()

    private fun updateState(state: ConnectionState, newSession: Boolean = false) {
        _state.value = state
        val current = _connectionSession.value
        _connectionSession.value = TransportConnectionSession(
            state,
            current.generation + if (newSession) 1L else 0L
        )
    }

    private fun responseFor(cmd: String): String = when {
        cmd == "ATZ" || cmd == "ATD" -> "ELM327 v1.5"
        cmd == "ATE0" || cmd == "ATL0" || cmd == "ATH1" || cmd == "ATSP0" -> "OK"
        cmd == "ATI" -> "ELM327 v1.5"
        cmd == "ATRV" -> "12.6V"
        cmd == "ATDP" -> "AUTO, ISO 15765-4 (CAN 11/500)"
        cmd == "ATDPN" -> "A6"
        cmd == "0902" -> "49 02 01 53 31 4D 54 45 53 54 30 41 55 54 43 44 41 47 30 31"
        cmd == "03" -> "43 00"
        cmd == "010C" -> "41 0C 00 00"
        cmd.startsWith("AT") -> "OK"
        else -> "NO DATA"
    }
}
