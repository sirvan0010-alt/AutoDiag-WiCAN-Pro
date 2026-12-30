package com.autodiag.core.transport

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.EOFException
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException

class TcpWiCanTransport : WiCanTransport {
    override val name: String = "WiCAN TCP"

    private val _state = MutableStateFlow(ConnectionState.DISCONNECTED)
    override val state: ConnectionState get() = _connectionSession.value.state
    val stateFlow: StateFlow<ConnectionState> = _state.asStateFlow()

    private val _connectionSession = MutableStateFlow(
        TransportConnectionSession(ConnectionState.DISCONNECTED, generation = 0L)
    )
    override val connectionSession: StateFlow<TransportConnectionSession> =
        _connectionSession.asStateFlow()

    private val _metrics = MutableStateFlow(TransportMetrics())
    override val metrics: StateFlow<TransportMetrics> = _metrics.asStateFlow()

    private val stream = MutableSharedFlow<ByteArray>(extraBufferCapacity = 256)
    private var socket: Socket? = null
    private var readerJob: Job? = null
    @Volatile
    private var activeConfig: TransportConfig? = null

    override suspend fun connect(config: TransportConfig): Result<Unit> = runCatching {
        activeConfig = config
        readerJob?.cancel()
        readerJob = null
        closeSocket()
        updateState(ConnectionState.CONNECTING)

        try {
            val connectedSocket = openSocket(config)
            _metrics.value = TransportMetrics(connectedAtMs = System.currentTimeMillis())
            updateState(ConnectionState.CONNECTED, newSession = true)
            startReader(config, connectedSocket)
        } catch (failure: Throwable) {
            activeConfig = null
            closeSocket()
            updateState(ConnectionState.ERROR)
            throw failure
        }
    }

    override suspend fun disconnect() {
        activeConfig = null
        readerJob?.cancel()
        readerJob = null
        closeSocket()
        updateState(ConnectionState.DISCONNECTED)
        _metrics.value = TransportMetrics()
    }

    override suspend fun sendDiagnosticRequest(request: ReadOnlyDiagnosticRequest): Result<Unit> = runCatching {
        check(activeConfig?.mode == TransportMode.ELM327) {
            "Read-only ELM327 requests are disabled outside ELM327 transport mode"
        }
        val bytes = request.toWireBytes()
        val current = socket ?: error("WiCAN není připojen.")
        withContext(Dispatchers.IO) {
            current.getOutputStream().write(bytes)
            current.getOutputStream().flush()
        }
        _metrics.update {
            it.copy(
                txChunks = it.txChunks + 1,
                txBytes = it.txBytes + bytes.size,
                lastTxAtMs = System.currentTimeMillis()
            )
        }
    }

    override fun observeIncoming(): Flow<ByteArray> = stream.asSharedFlow()

    private suspend fun openSocket(config: TransportConfig): Socket = withContext(Dispatchers.IO) {
        val newSocket = Socket()
        try {
            newSocket.connect(
                InetSocketAddress(config.host, config.port),
                config.connectTimeoutMs.toInt()
            )
            newSocket.soTimeout = config.readTimeoutMs.toInt()
            socket = newSocket
            newSocket
        } catch (failure: Throwable) {
            runCatching { newSocket.close() }
            throw failure
        }
    }

    private fun startReader(config: TransportConfig, initialSocket: Socket) {
        readerJob?.cancel()
        readerJob = CoroutineScope(Dispatchers.IO).launch {
            val buffer = ByteArray(4096)
            var readerSocket = initialSocket
            var reconnectDelayMs = 500L

            while (isActive && activeConfig != null) {
                try {
                    // Bind each read to the socket for this session. Never fetch the
                    // mutable socket property mid-read and accidentally cross sessions.
                    val count = readerSocket.getInputStream().read(buffer)
                    if (!isActive || activeConfig == null) return@launch
                    if (count < 0) throw EOFException("WiCAN ukončil TCP spojení.")
                    if (count > 0) {
                        stream.emit(buffer.copyOf(count))
                        _metrics.update {
                            it.copy(
                                rxChunks = it.rxChunks + 1,
                                rxBytes = it.rxBytes + count,
                                lastRxAtMs = System.currentTimeMillis()
                            )
                        }
                    }
                } catch (_: SocketTimeoutException) {
                    // A read timeout is not a disconnect. Keep the link alive.
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Throwable) {
                    // A manually cancelled/closed reader must not overwrite the
                    // state of a newer connection attempt.
                    if (!isActive || activeConfig == null) return@launch

                    if (activeConfig?.autoReconnect != true || !config.autoReconnect) {
                        closeSocketIfCurrent(readerSocket)
                        updateState(ConnectionState.ERROR)
                        return@launch
                    }

                    updateState(ConnectionState.RECONNECTING)
                    closeSocketIfCurrent(readerSocket)

                    var reconnected = false
                    while (isActive && activeConfig != null && !reconnected) {
                        try {
                            val newSocket = openSocket(config)
                            readerSocket = newSocket
                            reconnectDelayMs = 500L
                            _metrics.update {
                                it.copy(
                                    reconnects = it.reconnects + 1,
                                    connectedAtMs = System.currentTimeMillis()
                                )
                            }
                            // The generation change is the durable reconnect signal:
                            // StateFlow may conflate RECONNECTING -> CONNECTED.
                            updateState(ConnectionState.CONNECTED, newSession = true)
                            reconnected = true
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (_: Throwable) {
                            if (!isActive || activeConfig == null) return@launch
                            delay(reconnectDelayMs)
                            reconnectDelayMs = (reconnectDelayMs * 2).coerceAtMost(8_000L)
                        }
                    }
                }
            }
        }
    }

    private fun updateState(state: ConnectionState, newSession: Boolean = false) {
        _state.value = state
        val current = _connectionSession.value
        _connectionSession.value = TransportConnectionSession(
            state = state,
            generation = current.generation + if (newSession) 1L else 0L
        )
    }

    private fun closeSocketIfCurrent(expected: Socket) {
        if (socket === expected) {
            closeSocket()
        } else {
            runCatching { expected.close() }
        }
    }

    private fun closeSocket() {
        runCatching { socket?.close() }
        socket = null
    }
}
