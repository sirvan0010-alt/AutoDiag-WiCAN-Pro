package com.autodiag.core.can

data class CanCaptureRecord(val timestampNanos: Long, val frame: CanFrame)

/** Immutable snapshot of a capture session and its capture-quality counters. */
data class CanCaptureSession(
    val startedAtNanos: Long,
    val records: List<CanCaptureRecord>,
    val droppedRecords: Long = 0,
    val timestampRegressions: Long = 0,
    val startedAtEpochMillis: Long? = null
) {
    val durationNanos: Long? get() = records.lastOrNull()?.timestampNanos
    val frameCount: Int get() = records.size
    init {
        require(droppedRecords >= 0) { "droppedRecords must be non-negative" }
        require(timestampRegressions >= 0) { "timestampRegressions must be non-negative" }
        require(records.all { it.timestampNanos >= 0L }) { "capture timestamps must be non-negative" }
        require(records.zipWithNext().all { (a, b) -> b.timestampNanos >= a.timestampNanos }) {
            "capture timestamps must be monotonic"
        }
    }
}

/** Bounded RX recorder. Clock regressions are counted and timestamps remain non-decreasing. */
class CanCapture(
    private val maxRecords: Int = DEFAULT_MAX_RECORDS,
    private val clockNanos: () -> Long = System::nanoTime,
    private val wallClockMillis: () -> Long = System::currentTimeMillis
) {
    private val records = ArrayDeque<CanCaptureRecord>()
    private var startedAtNanos: Long? = null
    private var startedAtEpochMillis: Long? = null
    private var droppedRecords = 0L
    private var timestampRegressions = 0L
    init { require(maxRecords > 0) { "maxRecords must be > 0" } }
    val isCapturing: Boolean get() = startedAtNanos != null

    fun start(nowNanos: Long = clockNanos(), epochMillis: Long = wallClockMillis()) {
        records.clear()
        droppedRecords = 0
        timestampRegressions = 0
        startedAtNanos = nowNanos
        startedAtEpochMillis = epochMillis
    }

    fun record(frame: CanFrame, nowNanos: Long = clockNanos()): Boolean {
        val start = startedAtNanos ?: return false
        val rawRelative = (nowNanos - start).coerceAtLeast(0L)
        val previous = records.lastOrNull()?.timestampNanos
        val relative = if (previous != null && rawRelative < previous) {
            timestampRegressions++
            previous
        } else rawRelative
        if (records.size >= maxRecords) {
            records.removeFirst()
            droppedRecords++
        }
        records.addLast(CanCaptureRecord(relative, frame.copy(timestampNanos = relative)))
        return true
    }

    fun stop(): CanCaptureSession? {
        val start = startedAtNanos ?: return null
        startedAtNanos = null
        return snapshotFor(start)
    }
    fun snapshot(): CanCaptureSession? = startedAtNanos?.let(::snapshotFor)
    private fun snapshotFor(start: Long) = CanCaptureSession(
        startedAtNanos = start,
        records = records.toList(),
        droppedRecords = droppedRecords,
        timestampRegressions = timestampRegressions,
        startedAtEpochMillis = startedAtEpochMillis
    )
    fun clear() {
        records.clear()
        droppedRecords = 0
        timestampRegressions = 0
    }
    companion object { const val DEFAULT_MAX_RECORDS = 50_000 }
}
