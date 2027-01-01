package com.autodiag.core.can.mining

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CanMiningEvidenceAssessmentTest {
    private fun action(id: String, candidate: Boolean = true) =
        CanMiningEvidenceAssessment.Trial(
            id = id,
            kind = CanMiningEvidenceAssessment.TrialKind.ACTION,
            observationStartNanos = 0L,
            observationEndNanos = 2_000L,
            candidateTimestampsNanos = if (candidate) listOf(1_100L, 1_200L) else emptyList(),
            sampleFrameCount = 100,
            actionStartNanos = 1_000L,
            actionCompletionNanos = 1_500L,
        )

    private fun control(id: String, candidate: Boolean = false) =
        CanMiningEvidenceAssessment.Trial(
            id = id,
            kind = CanMiningEvidenceAssessment.TrialKind.NEGATIVE_CONTROL,
            observationStartNanos = 0L,
            observationEndNanos = 2_000L,
            candidateTimestampsNanos = if (candidate) listOf(1_100L) else emptyList(),
            sampleFrameCount = 100,
        )

    @Test
    fun repeatable_action_with_clean_negative_controls_is_high_confidence() {
        val result = CanMiningEvidenceAssessment.assess(
            listOf(action("a1"), action("a2"), action("a3"), control("n1"), control("n2"), control("n3")),
        )
        assertEquals(CanMiningEvidenceAssessment.Confidence.HIGH, result.confidence)
        assertEquals(1.0, result.repeatability!!, 0.0)
        assertEquals(1.0, result.timingAlignment!!, 0.0)
        assertEquals(0.0, result.negativeControlHitRate!!, 0.0)
    }

    @Test
    fun insufficient_action_trials_or_missing_controls_are_unknown() {
        val actionOnly = CanMiningEvidenceAssessment.assess(listOf(action("a1"), action("a2")))
        assertEquals(CanMiningEvidenceAssessment.Confidence.UNKNOWN, actionOnly.confidence)
        assertTrue(actionOnly.warnings.any { it.contains("negative-control") })
    }

    @Test
    fun candidate_in_negative_control_caps_confidence() {
        val result = CanMiningEvidenceAssessment.assess(
            listOf(action("a1"), action("a2"), action("a3"), control("n1", candidate = true)),
        )
        assertEquals(CanMiningEvidenceAssessment.Confidence.LOW, result.confidence)
        assertEquals(1.0, result.negativeControlHitRate!!, 0.0)
    }

    @Test
    fun missing_candidate_in_action_trial_reduces_repeatability() {
        val result = CanMiningEvidenceAssessment.assess(
            listOf(action("a1"), action("a2"), action("a3", candidate = false), control("n1")),
        )
        assertEquals(CanMiningEvidenceAssessment.Confidence.MEDIUM, result.confidence)
        assertEquals(2.0 / 3.0, result.repeatability!!, 0.0)
    }

    @Test
    fun candidate_outside_action_interval_reduces_timing_alignment() {
        val late = action("a3").copy(candidateTimestampsNanos = listOf(1_700L, 1_800L))
        val result = CanMiningEvidenceAssessment.assess(
            listOf(action("a1"), action("a2"), late, control("n1")),
        )
        assertEquals(CanMiningEvidenceAssessment.Confidence.MEDIUM, result.confidence)
        assertEquals(2.0 / 3.0, result.timingAlignment!!, 0.0)
    }

    @Test
    fun candidate_absent_from_all_action_trials_has_low_not_unknown_confidence() {
        val result = CanMiningEvidenceAssessment.assess(
            listOf(action("a1", candidate = false), action("a2", candidate = false), control("n1")),
        )
        assertEquals(CanMiningEvidenceAssessment.Confidence.LOW, result.confidence)
        assertEquals(0.0, result.repeatability!!, 0.0)
        assertEquals(0.0, result.timingAlignment!!, 0.0)
    }

    @Test
    fun low_quality_trials_are_excluded_and_reported() {
        val poor = action("a3").copy(droppedFrameCount = 1L)
        val result = CanMiningEvidenceAssessment.assess(
            listOf(action("a1"), action("a2"), poor, control("n1")),
        )
        assertEquals(CanMiningEvidenceAssessment.Confidence.MEDIUM, result.confidence)
        assertEquals(1, result.excludedLowQualityTrials)
        assertTrue(result.warnings.any { it.contains("excluded") })
    }

    @Test
    fun insufficient_samples_exclude_trial() {
        val poor = action("a2").copy(sampleFrameCount = 3)
        val result = CanMiningEvidenceAssessment.assess(
            listOf(action("a1"), poor, control("n1")),
        )
        assertEquals(CanMiningEvidenceAssessment.Confidence.UNKNOWN, result.confidence)
    }

    @Test(expected = IllegalArgumentException::class)
    fun duplicate_trial_ids_are_rejected() {
        CanMiningEvidenceAssessment.assess(listOf(action("same"), control("same")))
    }

    @Test(expected = IllegalArgumentException::class)
    fun candidate_timestamps_outside_observation_window_are_rejected() {
        control("bad").copy(candidateTimestampsNanos = listOf(3_000L))
    }
}
