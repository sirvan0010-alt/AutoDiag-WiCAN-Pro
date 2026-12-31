package com.autodiag.core.can.mining

import com.autodiag.core.can.CanCaptureRecord
import com.autodiag.core.can.CanCaptureSession
import com.autodiag.core.can.CanFrame
import com.autodiag.core.can.CanMiningDiff
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CanMiningExperimentTest {
    private fun experiment(markers: List<CanMiningEventMarker>) =
        CanMiningExperiment(
            id = "exp-1",
            label = "Manual unlock observation",
            capture =
                CanCaptureSession(
                    startedAtNanos = 1_000L,
                    records = emptyList(),
                ),
            markers = markers,
        )

    @Test
    fun creates_non_overlapping_baseline_event_and_post_windows() {
        val result =
            experiment(
                listOf(
                    CanMiningEventMarker(
                        "start",
                        "trial-1",
                        CanMiningEventMarker.Kind.ACTION_STARTED,
                        100L,
                        "Button pressed",
                    ),
                    CanMiningEventMarker(
                        "done",
                        "trial-1",
                        CanMiningEventMarker.Kind.ACTION_COMPLETED,
                        150L,
                        "Action completed",
                    ),
                ),
            ).windowsFor(
                "trial-1",
                baselineDurationNanos = 50L,
                postEventDurationNanos = 75L,
            )

        requireNotNull(result)
        assertEquals(50L, result.baseline?.startNanos)
        assertEquals(99L, result.baseline?.endNanos)
        assertEquals(100L, result.event.startNanos)
        assertEquals(150L, result.event.endNanos)
        assertEquals(151L, result.postEvent.startNanos)
        assertEquals(225L, result.postEvent.endNanos)
        assertTrue(result.baseline!!.endNanos < result.event.startNanos)
        assertTrue(result.event.endNanos < result.postEvent.startNanos)
    }

    @Test
    fun missing_completion_marker_keeps_trial_incomplete() {
        val result =
            experiment(
                listOf(
                    CanMiningEventMarker(
                        "start",
                        "trial-1",
                        CanMiningEventMarker.Kind.ACTION_STARTED,
                        100L,
                        "Button pressed",
                    ),
                ),
            ).windowsFor("trial-1", 50L, 50L)

        assertNull(result)
    }

    @Test
    fun start_at_capture_origin_has_no_baseline_window() {
        val result =
            experiment(
                listOf(
                    CanMiningEventMarker(
                        "start",
                        "trial-1",
                        CanMiningEventMarker.Kind.ACTION_STARTED,
                        0L,
                        "Start",
                    ),
                    CanMiningEventMarker(
                        "done",
                        "trial-1",
                        CanMiningEventMarker.Kind.ACTION_COMPLETED,
                        10L,
                        "Done",
                    ),
                ),
        ).windowsFor("trial-1", 50L, 50L)

        requireNotNull(result)
        assertNull(result.baseline)
        assertEquals(0L, result.event.startNanos)
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejects_completion_before_start() {
        experiment(
            listOf(
                CanMiningEventMarker(
                    "start",
                    "trial-1",
                    CanMiningEventMarker.Kind.ACTION_STARTED,
                    100L,
                    "Start",
                ),
                CanMiningEventMarker(
                    "done",
                    "trial-1",
                    CanMiningEventMarker.Kind.ACTION_COMPLETED,
                    99L,
                    "Done",
                ),
            ),
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejects_duplicate_marker_ids() {
        experiment(
            listOf(
                CanMiningEventMarker(
                    "same",
                    "trial-1",
                    CanMiningEventMarker.Kind.ACTION_STARTED,
                    10L,
                    "Start",
                ),
                CanMiningEventMarker(
                    "same",
                    "trial-1",
                    CanMiningEventMarker.Kind.ACTION_COMPLETED,
                    20L,
                    "Done",
                ),
            ),
        )
    }

    @Test
    fun event_windows_feed_existing_diff_engine_without_overlapping_frames() {
        val session =
            CanCaptureSession(
                startedAtNanos = 1_000L,
                records =
                    listOf(
                        CanCaptureRecord(110L, CanFrame(0x123L, byteArrayOf(0x00))),
                        CanCaptureRecord(150L, CanFrame(0x123L, byteArrayOf(0x00))),
                        CanCaptureRecord(210L, CanFrame(0x123L, byteArrayOf(0x01))),
                        CanCaptureRecord(250L, CanFrame(0x123L, byteArrayOf(0x01))),
                        CanCaptureRecord(320L, CanFrame(0x123L, byteArrayOf(0x01))),
                    ),
            ),
            )
        val experiment =
            CanMiningExperiment(
                id = "exp-diff",
                label = "Unlock observation",
                capture = session,
                markers =
                    listOf(
                        CanMiningEventMarker(
                            "start",
                            "trial-1",
                            CanMiningEventMarker.Kind.ACTION_STARTED,
                            200L,
                            "Unlock pressed",
                        ),
                        CanMiningEventMarker(
                            "done",
                            "trial-1",
                            CanMiningEventMarker.Kind.ACTION_COMPLETED,
                            300L,
                            "Unlock completed",
                        ),
                    ),
            ),
            )

        val windows = requireNotNull(experiment.windowsFor("trial-1", 100L, 100L))
        val baseline = requireNotNull(windows.baseline)
        val report = CanMiningDiff.analyze(session, baseline, windows.event)

        assertEquals(2, report.baselineFrameCount)
        assertEquals(2, report.eventFrameCount)
        assertEquals(0x123L, report.candidates.single().canId)
        assertEquals(listOf(0), report.candidates.single().changedBytePositions)
        assertEquals(listOf("01"), report.candidates.single().eventOnlyPayloads)
    }

    @Test
    fun completed_trials_are_returned_in_start_order_and_incomplete_trials_are_omitted() {
        val result =
            experiment(
                listOf(
                    CanMiningEventMarker(
                        "second-start",
                        "trial-2",
                        CanMiningEventMarker.Kind.ACTION_STARTED,
                        300L,
                        "Second action",
                    ),
                    CanMiningEventMarker(
                        "first-start",
                        "trial-1",
                        CanMiningEventMarker.Kind.ACTION_STARTED,
                        100L,
                        "First action",
                    ),
                    CanMiningEventMarker(
                        "second-done",
                        "trial-2",
                        CanMiningEventMarker.Kind.ACTION_COMPLETED,
                        350L,
                        "Second complete",
                    ),
                    CanMiningEventMarker(
                        "incomplete",
                        "trial-3",
                        CanMiningEventMarker.Kind.ACTION_STARTED,
                        500L,
                        "Incomplete action",
                    ),
                    CanMiningEventMarker(
                        "first-done",
                        "trial-1",
                        CanMiningEventMarker.Kind.ACTION_COMPLETED,
                        150L,
                        "First complete",
                    ),
                ),
            ).completedTrialWindows(
                baselineDurationNanos = 25L,
                postEventDurationNanos = 25L,
            )

        assertEquals(listOf("trial-1", "trial-2"), result.map { it.trialId })
        assertEquals(listOf(100L, 300L), result.map { it.event.startNanos })
        assertEquals(listOf(151L, 351L), result.map { it.postEvent.startNanos })
    }

    @Test
    fun note_markers_do_not_change_trial_boundaries() {
        val result =
            experiment(
                listOf(
                    CanMiningEventMarker(
                        "note",
                        "trial-1",
                        CanMiningEventMarker.Kind.NOTE,
                        75L,
                        "Vehicle stationary",
                    ),
                    CanMiningEventMarker(
                        "start",
                        "trial-1",
                        CanMiningEventMarker.Kind.ACTION_STARTED,
                        100L,
                        "Button pressed",
                    ),
                    CanMiningEventMarker(
                        "done",
                        "trial-1",
                        CanMiningEventMarker.Kind.ACTION_COMPLETED,
                        150L,
                        "Action completed",
                    ),
                ),
        ).windowsFor("trial-1", 50L, 50L)

        requireNotNull(result)
        assertEquals(100L, result.event.startNanos)
        assertEquals(150L, result.event.endNanos)
    }
}
