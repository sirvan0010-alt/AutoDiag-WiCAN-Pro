package com.autodiag.core.can

import com.autodiag.core.can.mining.CanMiningEventMarker
import com.autodiag.core.can.mining.CanMiningExperiment
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Owns the lifecycle bridge between the live SLCAN frame stream and the bounded
 * capture recorder. It supports pause/resume and timestamped operator annotations.
 *
 * The controller only records received frames. Markers annotate operator actions;
 * they do not send CAN frames or invoke vehicle commands.
 */
class SlcanCaptureController(
    private val stream: SlcanCanFrameStream,
    private val capture: CanCapture = CanCapture(),
    private val scope: CoroutineScope,
    private val clockNanos: () -> Long = System::nanoTime,
) {
    private val lock = Any()
    private var recordingJob: Job? = null
    private var connectionJob: Job? = null
    private var completedSession: CanCaptureSession? = null
    private var captureStartNanos: Long? = null
    private var paused = false
    private val markers = mutableListOf<CanMiningEventMarker>()
    private var nextMarkerId = 1L

    val isCapturing: Boolean get() = capture.isCapturing
    val isPaused: Boolean get() = synchronized(lock) { paused }

    fun start(nowNanos: Long? = null) {
        check(
            stream.connectionSession.value.state ==
                com.autodiag.core.transport.ConnectionState.CONNECTED,
        ) {
            "SLCAN transport must be connected before capture starts"
        }
        check(recordingJob == null || recordingJob?.isActive != true) {
            "SLCAN capture is already running"
        }
        val start = nowNanos ?: clockNanos()
        synchronized(lock) {
            completedSession = null
            capture.start(start)
            captureStartNanos = start
            paused = false
            markers.clear()
            nextMarkerId = 1L
        }
        recordingJob =
            scope.launch(start = CoroutineStart.UNDISPATCHED) {
                stream.frames.collect { frame ->
                    synchronized(lock) {
                        if (!paused) capture.record(frame, clockNanos())
                    }
                }
            }
        val captureGeneration = stream.connectionSession.value.generation
        connectionJob =
            scope.launch(start = CoroutineStart.UNDISPATCHED) {
                stream.connectionSession.collect { session ->
                    if (
                        session.state != com.autodiag.core.transport.ConnectionState.CONNECTED ||
                        session.generation != captureGeneration
                    ) {
                        synchronized(lock) {
                            if (capture.isCapturing) {
                                recordingJob?.cancel()
                                recordingJob = null
                                paused = false
                                captureStartNanos = null
                                completedSession = capture.stop()
                            }
                        }
                        this.cancel()
                    }
                }
            }
    }

    fun pause() {
        synchronized(lock) {
            check(capture.isCapturing) { "SLCAN capture is not running" }
            check(!paused) { "SLCAN capture is already paused" }
            paused = true
        }
    }

    fun resume() {
        synchronized(lock) {
            check(capture.isCapturing) { "SLCAN capture is not running" }
            check(paused) { "SLCAN capture is not paused" }
            paused = false
        }
    }

    fun markActionStarted(
        trialId: String,
        label: String,
        note: String? = null,
        nowNanos: Long = clockNanos(),
    ): CanMiningEventMarker =
        addMarker(
            trialId = trialId,
            kind = CanMiningEventMarker.Kind.ACTION_STARTED,
            label = label,
            note = note,
            nowNanos = nowNanos,
        )

    fun markActionCompleted(
        trialId: String,
        label: String,
        note: String? = null,
        nowNanos: Long = clockNanos(),
    ): CanMiningEventMarker =
        addMarker(
            trialId = trialId,
            kind = CanMiningEventMarker.Kind.ACTION_COMPLETED,
            label = label,
            note = note,
            nowNanos = nowNanos,
        )

    fun addNote(
        trialId: String,
        label: String,
        note: String? = null,
        nowNanos: Long = clockNanos(),
    ): CanMiningEventMarker =
        addMarker(
            trialId = trialId,
            kind = CanMiningEventMarker.Kind.NOTE,
            label = label,
            note = note,
            nowNanos = nowNanos,
        )

    private fun addMarker(
        trialId: String,
        kind: CanMiningEventMarker.Kind,
        label: String,
        note: String?,
        nowNanos: Long,
    ): CanMiningEventMarker =
        synchronized(lock) {
            check(capture.isCapturing) { "Markers require an active capture session" }
            check(!paused) { "Markers cannot be added while capture is paused" }
            val start = requireNotNull(captureStartNanos) { "Capture start timestamp is missing" }
            require(nowNanos >= start) { "Marker timestamp precedes capture start" }
            CanMiningEventMarker(
                id = "marker-${nextMarkerId++}",
                trialId = trialId,
                kind = kind,
                offsetNanos = nowNanos - start,
                label = label,
                note = note,
            ).also(markers::add)
        }

    fun snapshot(): CanCaptureSession? = synchronized(lock) { capture.snapshot() ?: completedSession }

    fun markersSnapshot(): List<CanMiningEventMarker> = synchronized(lock) { markers.toList() }

    /** Creates an experiment using a stopped or snapshotted capture and its marker copy. */
    fun createExperiment(
        id: String,
        label: String,
        session: CanCaptureSession,
    ): CanMiningExperiment =
        synchronized(lock) {
            CanMiningExperiment(
                id = id,
                label = label,
                capture = session,
                markers = markers.toList(),
            )
        }

    fun stop(): CanCaptureSession? {
        recordingJob?.cancel()
        recordingJob = null
        connectionJob?.cancel()
        connectionJob = null
        return synchronized(lock) {
            paused = false
            captureStartNanos = null
            capture.stop()?.also { completedSession = it } ?: completedSession
        }
    }
}
