package com.autodiag.core.can

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CanCaptureTest {
    private fun frame(id: Long = 0x123, value: Int = 1) = CanFrame(id, byteArrayOf(value.toByte()))

    @Test fun does_not_record_before_start() {
        val capture = CanCapture(clockNanos = { 100L })
        assertFalse(capture.record(frame()))
        assertNull(capture.stop())
    }

    @Test fun records_relative_monotonic_timestamps() {
        val capture = CanCapture(clockNanos = { 1_000L })
        capture.start()
        capture.record(frame(), 1_250L)
        capture.record(frame(value = 2), 2_000L)
        val session = capture.stop()!!
        assertEquals(2, session.frameCount)
        assertEquals(250L, session.records[0].timestampNanos)
        assertEquals(1_000L, session.records[1].timestampNanos)
        assertEquals(250L, session.records[0].frame.timestampNanos)
    }

    @Test fun bounded_capture_drops_oldest_and_counts_drops() {
        val capture = CanCapture(maxRecords = 2, clockNanos = { 0L })
        capture.start()
        capture.record(frame(value = 1), 1L)
        capture.record(frame(value = 2), 2L)
        capture.record(frame(value = 3), 3L)
        val session = capture.stop()!!
        assertEquals(2, session.frameCount)
        assertEquals(1L, session.droppedRecords)
        assertEquals(2, session.records[0].frame.data[0].toInt())
        assertEquals(3, session.records[1].frame.data[0].toInt())
    }

    @Test fun wall_clock_anchor_is_preserved_and_clock_regressions_are_counted() {
        val capture = CanCapture(clockNanos = { 0L }, wallClockMillis = { 1_700_000_000_000L })
        capture.start(nowNanos = 100L)
        capture.record(frame(value = 1), 200L)
        capture.record(frame(value = 2), 150L)
        val session = capture.stop()!!
        assertEquals(1_700_000_000_000L, session.startedAtEpochMillis)
        assertEquals(1L, session.timestampRegressions)
        assertEquals(listOf(100L, 100L), session.records.map { it.timestampNanos })
    }

    @Test fun clear_during_capture_keeps_session_active_and_resets_quality_counters() {
        val capture = CanCapture(maxRecords = 1, clockNanos = { 0L })
        capture.start(nowNanos = 0L)
        capture.record(frame(value = 1), 1L)
        capture.record(frame(value = 2), 2L)
        capture.clear()
        assertTrue(capture.isCapturing)
        capture.record(frame(value = 3), 3L)
        val session = capture.stop()!!
        assertEquals(0L, session.droppedRecords)
        assertEquals(0L, session.timestampRegressions)
        assertEquals(1, session.frameCount)
    }

    @Test fun stop_is_idempotent_after_capture_ends() {
        val capture = CanCapture(clockNanos = { 0L })
        capture.start()
        capture.record(frame(), 1L)
        assertTrue(capture.stop() != null)
        assertNull(capture.stop())
    }

    @Test
    fun imported_session_accepts_unsorted_records_and_reports_timestamp_order() {
        val session = CanCaptureSession(
            startedAtNanos = 0L,
            records = listOf(
                CanCaptureRecord(20L, frame()),
                CanCaptureRecord(10L, frame(value = 2)),
            ),
        )
        assertFalse(session.isTimestampOrdered)
        assertEquals(20L, session.durationNanos)
    }

}
