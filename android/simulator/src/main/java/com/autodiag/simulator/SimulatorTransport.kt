package com.autodiag.simulator

import com.autodiag.core.transport.ConnectionState
import com.autodiag.core.transport.TransportConfig
import com.autodiag.core.transport.TransportMetrics
import com.autodiag.core.transport.WiCanTransport
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.update

/** No-vehicle transport for UI and protocol development. Never writes to a real CAN bus. */
class SimulatorTransport : WiCanTransport {
    override val name = "Simulator"
    private var _state = ConnectionState.DISCONNECTED
    override val state: ConnectionState get() = _state
    private val _metrics = MutableStateFlow(TransportMetrics())
    override val metrics: StateFlow<TransportMetrics> = _metrics
    private val incoming = MutableSharedFlow<ByteArray>(extraBufferCapacity = 64)

    override suspend fun connect(config: TransportConfig): Result<Unit> {
        _state = ConnectionState.CONNECTING
        _metrics.value = TransportMetrics(connectedAtMs = System.currentTimeMillis())
        _state = ConnectionState.CONNECTED
        return Result.success(Unit)
    }

    override suspend fun disconnect() {
        _state = ConnectionState.DISCONNECTED
        _metrics.value = TransportMetrics()
    }

    override suspend fun sendDiagnosticRequest(request: com.autodiag.core.transport.ReadOnlyDiagnosticRequest): Result<Unit> {
        if (_state != ConnectionState.CONNECTED) {
            return Result.failure(IllegalStateException("Simulator není připojen."))
        }
        // The request is already validated and ASCII-only; count its wire representation
        // without exposing the core module's internal serialization helper.
        val requestByteCount = request.command.toByteArray(Charsets.US_ASCII).size + 1
        val response = "OK\r>".toByteArray()
        incoming.tryEmit(response)
        val now = System.currentTimeMillis()
        _metrics.update {
            it.copy(
                txChunks = it.txChunks + 1,
                txBytes = it.txBytes + requestByteCount,
                rxChunks = it.rxChunks + 1,
                rxBytes = it.rxBytes + response.size,
                lastTxAtMs = now,
                lastRxAtMs = now
            )
        }
        return Result.success(Unit)
    }

    override fun observeIncoming(): Flow<ByteArray> = incoming.asSharedFlow()
}
