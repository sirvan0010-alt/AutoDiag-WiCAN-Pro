package com.autodiag.core.can

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CanMiningDiffTest {
    private fun record(time: Long, id: Long, vararg bytes: Int, extended: Boolean = false) =
        CanCaptureRecord(time, CanFrame(id = id, data = bytes.map { it.toByte() }.toByteArray(), isExtended = extended, timestampNanos = time))

    @Test
    fun reports_event_only_identifier_without_claiming_signal_semantics() {
        val session = CanCaptureSession(
            startedAtNanos = 0L,
            records = listOf(record(10, 0x100, 0x01), record(20, 0x100, 0x01), record(110, 0x200, 0xA5, 0x5A)),
        )
        val report = CanMiningDiff.analyze(session, CanMiningWindow(0, 50), CanMiningWindow(100, 150))
        assertEquals(2, report.baselineFrameCount)
        assertEquals(1, report.eventFrameCount)
        assertEquals(2, report.candidates.size)
        val eventOnly = report.candidates.single { it.eventFrameCount > 0 }
        val baselineOnly = report.candidates.single { it.baselineFrameCount > 0 && it.eventFrameCount == 0 }
        assertEquals(0x200L, eventOnly.canId)
        assertTrue(eventOnly.reasons.any { it.contains("only in event") })
        assertEquals(0x100L, baselineOnly.canId)
        assertTrue(baselineOnly.reasons.any { it.contains("absent from event") })
    }

    @Test
    fun reports_byte_positions_and_new_payload_variants_for_known_identifier() {
        val session = CanCaptureSession(
            startedAtNanos = 0L,
            records = listOf(record(10, 0x123, 0x00, 0x10), record(20, 0x123, 0x00, 0x10), record(110, 0x123, 0x01, 0x10)),
        )
        val report = CanMiningDiff.analyze(session, CanMiningWindow(0, 50), CanMiningWindow(100, 150))
        val candidate = report.candidates.single()
        assertEquals(listOf(0), candidate.changedBytePositions)
        assertEquals(listOf("0110"), candidate.eventOnlyPayloads)
        assertTrue(candidate.reasons.any { it.contains("byte-value set changed") })
    }

    @Test
    fun ignores_identical_payload_sets_and_excludes_frames_outside_windows() {
        val session = CanCaptureSession(
            startedAtNanos = 0L,
            records = listOf(record(10, 0x123, 0x00), record(110, 0x123, 0x00), record(500, 0x699, 0xFF)),
        )
        val report = CanMiningDiff.analyze(session, CanMiningWindow(0, 50), CanMiningWindow(100, 150))
        assertTrue(report.candidates.isEmpty())
        assertEquals(1, report.eventFrameCount)
        assertFalse(report.candidates.any { it.canId == 0x699L })
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejects_overlapping_windows() {
        CanMiningDiff.analyze(
            CanCaptureSession(0L, emptyList()),
            CanMiningWindow(0, 100),
            CanMiningWindow(50, 150)
        )
    }

    @Test
    fun enriches_candidates_with_timing_class_and_counter_heuristics() {
        val baseline = listOf(
            record(10_000_000, 0x123, 0x00, 0xAA),
            record(20_000_000, 0x123, 0x00, 0xAA),
            record(30_000_000, 0x123, 0x00, 0xAA),
        )
        val event = (0..4).map { index ->
            record(110_000_000L + index * 10_000_000L, 0x123, 0x10 + index, 0xAA)
        }
        val session = CanCaptureSession(startedAtNanos = 0L, records = baseline + event)

        val report = CanMiningDiff.analyze(
            session,
            CanMiningWindow(0L, 50_000_000L),
            CanMiningWindow(100_000_000L, 160_000_000L),
        )

        val candidate = report.candidates.single()
        assertEquals("PERIODIC", candidate.trafficClass)
        assertEquals(listOf(0), candidate.likelyCounterBytePositions)
        assertEquals(listOf(0), candidate.changedBytePositions)
    }

    @Test
    fun scorerAdapterPreservesDiffFactsAndWindowRefs() {
        val session = CanCaptureSession(
            startedAtNanos = 0L,
            records = listOf(
                record(10, 0x100, 0x00),
                record(110, 0x200, 0xA5),
            ),
        )
        val baselineWindow = CanMiningWindow(0, 50)
        val eventWindow = CanMiningWindow(100, 150)
        val report = CanMiningDiff.analyze(session, baselineWindow, eventWindow)

        val candidate = CanMiningScorerAdapter.toDiffCandidates(report, listOf("artifact:sha256:abc"))
            .single { it.eventOnly }
        assertEquals(0x200L, candidate.key.canId)
        assertTrue(candidate.eventOnly)
        // An event-only identifier has no baseline payload for byte-delta comparison.
        assertTrue(candidate.changedBytePositions.isEmpty())
        assertEquals(1, candidate.novelPayloadVariantCount)
        assertTrue(candidate.evidenceRefs.contains("artifact:sha256:abc"))
        assertTrue(candidate.evidenceRefs.contains("capture-window:event:100-150"))
    }

    @Test
    fun sorts_unsorted_capture_records_and_reports_quality() {
        val session = CanCaptureSession(
            startedAtNanos = 0L,
            records = listOf(
                record(110, 0x123, 0x01),
                record(20, 0x123, 0x00),
                record(10, 0x123, 0x00),
            ),
            droppedRecords = 1,
        )
        val report = CanMiningDiff.analyze(session, CanMiningWindow(0, 50), CanMiningWindow(100, 150))
        assertEquals(2, report.baselineFrameCount)
        assertEquals(1, report.eventFrameCount)
        assertEquals(listOf(0), report.candidates.single().changedBitPositions)
        assertTrue(report.qualityWarnings.any { it.contains("not timestamp ordered") })
        assertTrue(report.qualityWarnings.any { it.contains("dropped 1") })
    }

    @Test
    fun reports_baseline_only_layout_without_fabricating_payload_bit_changes() {
        val session = CanCaptureSession(
            startedAtNanos = 0L,
            records = listOf(record(10, 0x456, 0xFF)),
        )
        val report = CanMiningDiff.analyze(session, CanMiningWindow(0, 20), CanMiningWindow(100, 200))
        val candidate = report.candidates.single()
        assertEquals(0x456L, candidate.canId)
        assertEquals(1, candidate.baselineFrameCount)
        assertEquals(0, candidate.eventFrameCount)
        assertTrue(candidate.changedBytePositions.isEmpty())
        assertTrue(candidate.changedBitPositions.isEmpty())
        assertTrue(candidate.reasons.any { it.contains("absent from event") })
        assertTrue(report.qualityWarnings.any { it.contains("event window contains no frames") })
    }

    @Test
    fun preserves_nanosecond_cadence_and_reports_changed_bits() {
        val session = CanCaptureSession(
            startedAtNanos = 0L,
            records = listOf(
                record(100_000, 0x123, 0x00),
                record(200_000, 0x123, 0x00),
                record(1_100_000, 0x123, 0x01),
                record(1_200_000, 0x123, 0x01),
            ),
        )
        val report = CanMiningDiff.analyze(session, CanMiningWindow(0, 500_000), CanMiningWindow(1_000_000, 2_000_000))
        val candidate = report.candidates.single()
        assertEquals(listOf(0), candidate.changedBitPositions)
        assertEquals(0.1, candidate.baselineMedianIntervalMillis!!, 0.000001)
        assertEquals(0.1, candidate.eventMedianIntervalMillis!!, 0.000001)
    }

    @Test
    fun reports_sparse_windows_instead_of_treating_them_as_no_change() {
        val session = CanCaptureSession(
            startedAtNanos = 0L,
            records = listOf(record(10, 0x123, 0x00)),
        )
        val report = CanMiningDiff.analyze(session, CanMiningWindow(0, 20), CanMiningWindow(100, 200))
        val baselineOnly = report.candidates.single()
        assertEquals(0x123L, baselineOnly.canId)
        assertEquals(1, baselineOnly.baselineFrameCount)
        assertEquals(0, baselineOnly.eventFrameCount)
        assertTrue(baselineOnly.changedBytePositions.isEmpty())
        assertTrue(report.qualityWarnings.any { it.contains("sparse") })
        assertTrue(report.qualityWarnings.any { it.contains("event window contains no frames") })
    }

}
