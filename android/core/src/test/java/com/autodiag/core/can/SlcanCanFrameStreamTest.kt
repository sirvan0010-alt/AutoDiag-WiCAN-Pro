package com.autodiag.core.can

import com.autodiag.core.transport.ConnectionState
import com.autodiag.core.transport.TransportConfig
import com.autodiag.core.transport.TransportConnectionSession
import com.autodiag.core.transport.TransportMetrics
import com.autodiag.core.transport.WiCanTransport
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

class SlcanCanFrameStreamTest {
    @Test fun publishesDecodedFramesFromTransportChunks() = runTest {
        val incoming = MutableSharedFlow<ByteArray>(extraBufferCapacity = 4)
        val bridge = SlcanCanFrameStream(FakeTransport(incoming), backgroundScope)
        val received = mutableListOf<CanFrame>()
        val errors = mutableListOf<SlcanParser.Event.Error>()
        val collector = backgroundScope.launch(start = CoroutineStart.UNDISPATCHED) { bridge.frames.collect { received += it } }
        val errorCollector = backgroundScope.launch(start = CoroutineStart.UNDISPATCHED) { bridge.errors.collect { errors += it } }
        testScheduler.runCurrent()
        assertEquals(1, incoming.subscriptionCount.value)
        incoming.emit("t12322A55\r".toByteArray())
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
        val bridge = SlcanCanFrameStream(FakeTransport(incoming), backgroundScope)
        val errors = mutableListOf<SlcanParser.Event.Error>()
        val collector = backgroundScope.launch { bridge.errors.collect { errors += it } }
        testScheduler.runCurrent()
        incoming.emit("t1239\r".toByteArray())
        testScheduler.advanceUntilIdle()
        assertEquals(1, errors.size)
        collector.cancel()
        bridge.stop()
    }

    @Test fun partialFrameIsDiscardedWhenRapidReconnectChangesGeneration() = runTest {
        val incoming = MutableSharedFlow<ByteArray>(extraBufferCapacity = 8)
        val transport = FakeTransport(incoming)
        val bridge = SlcanCanFrameStream(transport, this)
        val received = mutableListOf<CanFrame>()
        val collector = backgroundScope.launch { bridge.frames.collect { received += it } }
        testScheduler.runCurrent()

        // This is a deliberately incomplete frame from session 1.
        incoming.emit("t1232A".toByteArray())
        testScheduler.runCurrent()

        // Intermediate DISCONNECTED/RECONNECTING values are intentionally not
        // published: StateFlow may conflate them. The generation must still reset.
        transport.setSession(ConnectionState.CONNECTED, generation = 2L)
        testScheduler.runCurrent()

        // The remainder from the old socket must not complete the old frame.
        incoming.emit("B5C\r".toByteArray())
        incoming.emit("t1241BB\r".toByteArray())
        testScheduler.advanceUntilIdle()

        assertEquals(1, received.size)
        assertEquals(0x124L, received.single().id)
        assertEquals("BB", received.single().hex())
        collector.cancel()
        bridge.stop()
    }

    @Test fun incomingBytesWhileDisconnectedAreIgnored() = runTest {
        val incoming = MutableSharedFlow<ByteArray>(extraBufferCapacity = 8)
        val transport = FakeTransport(incoming)
        val bridge = SlcanCanFrameStream(transport, this)
        val received = mutableListOf<CanFrame>()
        val collector = backgroundScope.launch { bridge.frames.collect { received += it } }
        testScheduler.runCurrent()

        transport.setSession(ConnectionState.DISCONNECTED, generation = 1L)
        testScheduler.runCurrent()
        incoming.emit("t1231AA\r".toByteArray())
        testScheduler.runCurrent()

        transport.setSession(ConnectionState.CONNECTED, generation = 2L)
        testScheduler.runCurrent()
        incoming.emit("t1241BB\r".toByteArray())
        testScheduler.advanceUntilIdle()

        assertEquals(1, received.size)
        assertEquals(0x124L, received.single().id)
        collector.cancel()
        bridge.stop()
    }

    private class FakeTransport(private val incoming: Flow<ByteArray>) : WiCanTransport {
        override val name = "test"
        private val mutableSession = MutableStateFlow(
            TransportConnectionSession(ConnectionState.CONNECTED, generation = 1L)
        )
        override val state: ConnectionState get() = mutableSession.value.state
        override val connectionSession: StateFlow<TransportConnectionSession> = mutableSession
        override val metrics: StateFlow<TransportMetrics> = MutableStateFlow(TransportMetrics())

        fun setSession(state: ConnectionState, generation: Long) {
            mutableSession.value = TransportConnectionSession(state, generation)
        }

        override suspend fun connect(config: TransportConfig) = Result.success(Unit)
        override suspend fun disconnect() = Unit
        override suspend fun sendDiagnosticRequest(request: com.autodiag.core.transport.ReadOnlyDiagnosticRequest) = Result.success(Unit)
        override fun observeIncoming(): Flow<ByteArray> = incoming
    }
}
