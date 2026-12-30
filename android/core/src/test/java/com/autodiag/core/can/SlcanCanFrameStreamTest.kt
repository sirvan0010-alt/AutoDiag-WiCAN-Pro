package com.autodiag.core.can

import com.autodiag.core.transport.ConnectionState
import com.autodiag.core.transport.TransportConfig
import com.autodiag.core.transport.TransportMetrics
import com.autodiag.core.transport.WiCanTransport
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

class SlcanCanFrameStreamTest {
    @Test fun publishesDecodedFramesFromTransportChunks() = runTest {
        val incoming = MutableSharedFlow<ByteArray>(extraBufferCapacity = 4)
        val bridge = SlcanCanFrameStream(FakeTransport(incoming), this)
        val received = mutableListOf<CanFrame>()
        val errors = mutableListOf<SlcanParser.Event.Error>()
        val collector = backgroundScope.launch { bridge.frames.collect { received += it } }
        val errorCollector = backgroundScope.launch { bridge.errors.collect { errors += it } }
        testScheduler.runCurrent()
        incoming.emit("t1232A55\r".toByteArray())
        testScheduler.advanceUntilIdle()
        assertEquals(1, received.size)
        assertEquals(0x123L, received.single().id)
        assertTrue(errors.isEmpty())
        collector.cancel()
        errorCollector.cancel()
        bridge.stop()
    }

    @Test fun malformedInputIsVisibleThroughErrorFlow() = runTest {
        val incoming = MutableSharedFlow<ByteArray>(extraBufferCapacity = 4)
        val bridge = SlcanCanFrameStream(FakeTransport(incoming), this)
        val errors = mutableListOf<SlcanParser.Event.Error>()
        val collector = backgroundScope.launch { bridge.errors.collect { errors += it } }
        testScheduler.runCurrent()
        incoming.emit("t1239\r".toByteArray())
        testScheduler.advanceUntilIdle()
        assertEquals(1, errors.size)
        collector.cancel()
        bridge.stop()
    }

    private class FakeTransport(private val incoming: Flow<ByteArray>) : WiCanTransport {
        override val name = "test"
        override val state = ConnectionState.CONNECTED
        override val metrics: StateFlow<TransportMetrics> = MutableStateFlow(TransportMetrics())
        override suspend fun connect(config: TransportConfig) = Result.success(Unit)
        override suspend fun disconnect() = Unit
        override suspend fun sendDiagnosticRequest(request: com.autodiag.core.transport.ReadOnlyDiagnosticRequest) = Result.success(Unit)
        override fun observeIncoming(): Flow<ByteArray> = incoming
    }
}
