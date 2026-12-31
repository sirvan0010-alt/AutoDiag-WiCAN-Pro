package com.autodiag.core.can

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
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SlcanCaptureControllerTest {
    @Test
    fun captures_frames_from_live_slcan_stream_and_returns_immutable_session() =
        runTest {
            val incoming = MutableSharedFlow<ByteArray>(extraBufferCapacity = 4)
            val stream = SlcanCanFrameStream(FakeTransport(incoming), backgroundScope)
            val controller =
                SlcanCaptureController(
                    stream = stream,
                    capture = CanCapture(clockNanos = { 1_000L }),
                    scope = backgroundScope,
                )

            controller.start(nowNanos = 1_000L)
            testScheduler.runCurrent()
            incoming.emit("t12322A55\r".toByteArray())
            testScheduler.runCurrent()

            val session = controller.stop()
            assertNotNull(session)
            assertEquals(1, session!!.frameCount)
            assertEquals(
                0x123L,
                session.records
                    .single()
                    .frame.id,
            )
            assertEquals(
                "2A 55",
                session.records
                    .single()
                    .frame
                    .hex(),
            )
            assertFalse(controller.isCapturing)
            stream.stop()
        }

    @Test
    fun pause_and_resume_exclude_only_the_paused_frames() =
        runTest {
            var now = 1_000L
            val incoming = MutableSharedFlow<ByteArray>(extraBufferCapacity = 4)
            val stream = SlcanCanFrameStream(FakeTransport(incoming), backgroundScope)
            val controller =
                SlcanCaptureController(
                    stream = stream,
                    capture = CanCapture(clockNanos = { now }),
                    scope = backgroundScope,
                    clockNanos = { now },
                )

            controller.start(nowNanos = now)
            testScheduler.runCurrent()
            controller.pause()
            assertTrue(controller.isPaused)
            now = 1_100L
            incoming.emit("t1231AA\r".toByteArray())
            testScheduler.runCurrent()

            controller.resume()
            assertFalse(controller.isPaused)
            now = 1_200L
            incoming.emit("t1231BB\r".toByteArray())
            testScheduler.runCurrent()

            val session = controller.stop()
            assertNotNull(session)
            assertEquals(1, session!!.frameCount)
            assertEquals(
                "BB",
                session.records
                    .single()
                    .frame
                    .hex(),
            )
            stream.stop()
        }

    @Test
    fun action_markers_create_windows_for_the_existing_diff_engine() =
        runTest {
            var now = 1_000L
            val incoming = MutableSharedFlow<ByteArray>(extraBufferCapacity = 4)
            val stream = SlcanCanFrameStream(FakeTransport(incoming), backgroundScope)
            val controller =
                SlcanCaptureController(
                    stream = stream,
                    capture = CanCapture(clockNanos = { now }),
                    scope = backgroundScope,
                    clockNanos = { now },
                )

            controller.start(nowNanos = now)
            testScheduler.runCurrent()
            now = 1_100L
            val started = controller.markActionStarted("trial-1", "Pressed vehicle unlock")
            now = 1_200L
            val completed = controller.markActionCompleted("trial-1", "Vehicle responded")
            val session = controller.stop()
            assertNotNull(session)

            val experiment =
                controller.createExperiment(
                    "exp-1",
                    "Unlock observation",
                    session!!,
                )
            val windows = experiment.windowsFor("trial-1", 50L, 50L)
            assertNotNull(windows)
            assertEquals(started.id, windows!!.startMarkerId)
            assertEquals(completed.id, windows.completionMarkerId)
            assertEquals(100L, windows.event.startNanos)
            assertEquals(200L, windows.event.endNanos)
            assertEquals(2, experiment.markers.size)
            stream.stop()
        }

    @Test
    fun rejects_markers_while_capture_is_paused() =
        runTest {
            val incoming = MutableSharedFlow<ByteArray>(extraBufferCapacity = 4)
            val stream = SlcanCanFrameStream(FakeTransport(incoming), backgroundScope)
            val controller =
                SlcanCaptureController(
                    stream = stream,
                    capture = CanCapture(),
                    scope = backgroundScope,
                )

            controller.start(nowNanos = 1_000L)
            testScheduler.runCurrent()
            controller.pause()

            try {
                controller.markActionStarted("trial-1", "Unlock")
                throw AssertionError("Expected paused marker rejection")
            } catch (expected: IllegalStateException) {
                assertTrue(expected.message.orEmpty().contains("paused"))
            } finally {
                controller.stop()
                stream.stop()
            }
        }

    @Test
    fun disconnect_stops_capture_and_reconnect_does_not_resume_it_implicitly() =
        runTest {
            val incoming = MutableSharedFlow<ByteArray>(extraBufferCapacity = 4)
            val transport = FakeTransport(incoming)
            val stream = SlcanCanFrameStream(transport, backgroundScope)
            val controller =
                SlcanCaptureController(
                    stream = stream,
                    capture = CanCapture(clockNanos = { 1_000L }),
                    scope = backgroundScope,
                )

            controller.start(nowNanos = 1_000L)
            testScheduler.runCurrent()
            incoming.emit("t1231AA\r".toByteArray())
            testScheduler.runCurrent()
            transport.mutableConnectionSession.value =
                TransportConnectionSession(ConnectionState.DISCONNECTED, 2L)
            transport.mutableConnectionSession.value =
                TransportConnectionSession(ConnectionState.CONNECTED, 3L)
            testScheduler.runCurrent()

            assertFalse(controller.isCapturing)
            val stopped = controller.stop()
            assertNotNull(stopped)
            assertEquals(1, stopped!!.frameCount)

            assertFalse(controller.isCapturing)
            stream.stop()
        }

    private class FakeTransport(
        private val incoming: Flow<ByteArray>,
    ) : WiCanTransport {
        override val name = "test"
        override val state = ConnectionState.CONNECTED
        val mutableConnectionSession =
            MutableStateFlow(TransportConnectionSession(ConnectionState.CONNECTED, 1L))
        override val connectionSession: StateFlow<TransportConnectionSession> =
            mutableConnectionSession
        override val metrics: StateFlow<TransportMetrics> = MutableStateFlow(TransportMetrics())

        override suspend fun connect(config: TransportConfig) = Result.success(Unit)

        override suspend fun disconnect() = Unit

        override suspend fun sendDiagnosticRequest(request: ReadOnlyDiagnosticRequest) = Result.success(Unit)

        override fun observeIncoming(): Flow<ByteArray> = incoming
    }
}
