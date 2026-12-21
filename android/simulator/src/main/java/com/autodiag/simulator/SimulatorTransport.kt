package com.autodiag.simulator

import com.autodiag.core.transport.ConnectionState
import com.autodiag.core.transport.ReadOnlyDiagnosticRequest
import com.autodiag.core.transport.TransportConfig
import com.autodiag.core.transport.TransportMetrics
import com.autodiag.core.transport.WiCanTransport
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow

/** No-vehicle transport for UI and protocol development. Never writes to a real CAN bus. */
class SimulatorTransport : WiCanTransport {
    override val name = "Simulator"
    private var _state = ConnectionState.DISCONNECTED
    override val state: ConnectionState get() = _state
    private val incoming = MutableSharedFlow<ByteArray>(extraBufferCapacity = 64)
    private val mutableMetrics = MutableStateFlow(TransportMetrics())
    override val metrics: StateFlow<TransportMetrics> = mutableMetrics

    override suspend fun connect(config: TransportConfig): Result<Unit> {
        _state = ConnectionState.CONNECTING
        _state = ConnectionState.CONNECTED
        mutableMetrics.value = TransportMetrics(connectedAtMs = System.currentTimeMillis())
        return Result.success(Unit)
    }

    override suspend fun disconnect() {
        _state = ConnectionState.DISCONNECTED
        mutableMetrics.value = TransportMetrics()
    }

    override suspend fun send(request: ReadOnlyDiagnosticRequest): Result<Unit> {
        if (_state != ConnectionState.CONNECTED) {
            return Result.failure(IllegalStateException("Simulator není připojen."))
        }
        val response = "OK\r>".toByteArray()
        incoming.tryEmit(response)
        val now = System.currentTimeMillis()
        mutableMetrics.value = mutableMetrics.value.copy(
            txChunks = mutableMetrics.value.txChunks + 1,
            txBytes = mutableMetrics.value.txBytes + request.command.length + 1,
            rxChunks = mutableMetrics.value.rxChunks + 1,
            rxBytes = mutableMetrics.value.rxBytes + response.size,
            lastTxAtMs = now,
            lastRxAtMs = now
        )
        return Result.success(Unit)
    }

    override fun observeIncoming(): Flow<ByteArray> = incoming.asSharedFlow()
}
