package com.autodiag.core.obd

import com.autodiag.core.transport.ConnectionState
import com.autodiag.core.transport.ReadOnlyDiagnosticRequest
import com.autodiag.core.transport.TransportConfig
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

class Elm327ReadOnlyGuardTest {
    @Test
    fun writeServicesAreRejectedBeforeTransportSend() = runBlocking {
        val transport = FakeTransport()
        val session = Elm327Session(transport)
        assertFailsWith<IllegalArgumentException> { session.command("04") }
        assertFailsWith<IllegalArgumentException> { session.command("2E1234") }
        assertFailsWith<IllegalArgumentException> { session.command("ATSH7E0") }
        assertEquals(0, transport.sentCount)
    }

    private class FakeTransport : WiCanTransport {
        private val incoming = MutableSharedFlow<ByteArray>(extraBufferCapacity = 4)
        override val name = "guard-test"
        override val state = ConnectionState.CONNECTED
        override val metrics: StateFlow<TransportMetrics> = MutableStateFlow(TransportMetrics())
        var sentCount = 0

        override suspend fun connect(config: TransportConfig) = Result.success(Unit)
        override suspend fun disconnect() = Unit
        override suspend fun send(request: ReadOnlyDiagnosticRequest): Result<Unit> {
            sentCount++
            incoming.emit("41 0C 00 00\r>".toByteArray())
            return Result.success(Unit)
        }
        override fun observeIncoming(): Flow<ByteArray> = incoming
    }
}
