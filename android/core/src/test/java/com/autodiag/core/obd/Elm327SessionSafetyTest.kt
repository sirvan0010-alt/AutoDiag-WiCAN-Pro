package com.autodiag.core.obd

import com.autodiag.core.transport.ConnectionState
import com.autodiag.core.transport.ReadOnlyDiagnosticRequest
import com.autodiag.core.transport.TransportConfig
import com.autodiag.core.transport.TransportConnectionSession
import com.autodiag.core.transport.TransportMetrics
import com.autodiag.core.transport.WiCanTransport
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class Elm327SessionSafetyTest {
    @Test
    fun writeServiceIsRejectedBeforeTransportIsCalled() = runBlocking {
        val transport = RecordingTransport()
        val session = Elm327Session(transport)

        assertFailsWith<IllegalArgumentException> { session.command("04") }
        assertFailsWith<IllegalArgumentException> { session.command("2EF190") }
        assertEquals(0, transport.sentRequests)
    }

    private class RecordingTransport : WiCanTransport {
        private val incoming = MutableSharedFlow<ByteArray>(extraBufferCapacity = 4)
        override val name = "recording"
        override val state = ConnectionState.CONNECTED
        override val connectionSession: StateFlow<TransportConnectionSession> =
            MutableStateFlow(TransportConnectionSession(ConnectionState.CONNECTED, 1L))
        override val metrics: StateFlow<TransportMetrics> = MutableStateFlow(TransportMetrics())
        var sentRequests = 0

        override suspend fun connect(config: TransportConfig) = Result.success(Unit)
        override suspend fun disconnect() = Unit
        override suspend fun sendDiagnosticRequest(request: ReadOnlyDiagnosticRequest): Result<Unit> {
            sentRequests++
            incoming.emit("OK\\r>".toByteArray())
            return Result.success(Unit)
        }
        override fun observeIncoming(): Flow<ByteArray> = incoming
    }
}
