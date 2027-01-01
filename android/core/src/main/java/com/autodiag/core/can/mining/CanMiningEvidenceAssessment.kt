package com.autodiag.core.can.mining

/**
 * Evaluates repeatability and negative-control evidence for one passive CAN candidate.
 *
 * This is an evidence-quality assessment, not semantic identification, causation proof,
 * or authorization to transmit/replay a frame. Callers must supply observations derived
 * from the same candidate and preserve the referenced capture evidence.
 */
object CanMiningEvidenceAssessment {
    enum class TrialKind { ACTION, NEGATIVE_CONTROL }
    enum class Confidence { UNKNOWN, LOW, MEDIUM, HIGH }

    data class Trial(
        val id: String,
        val kind: TrialKind,
        val observationStartNanos: Long,
        val observationEndNanos: Long,
        val candidateTimestampsNanos: List<Long>,
        val sampleFrameCount: Int,
        val droppedFrameCount: Long = 0L,
        val timestampRegressionCount: Long = 0L,
        val captureComplete: Boolean = true,
        val actionStartNanos: Long? = null,
        val actionCompletionNanos: Long? = null,
    ) {
        init {
            require(id.isNotBlank()) { "trial id must not be blank" }
            require(observationStartNanos >= 0L) { "observation start must be non-negative" }
            require(observationEndNanos >= observationStartNanos) { "observation end must be >= start" }
            require(sampleFrameCount >= 0) { "sample frame count must be non-negative" }
            require(droppedFrameCount >= 0L) { "dropped frame count must be non-negative" }
            require(timestampRegressionCount >= 0L) { "timestamp regression count must be non-negative" }
            require(candidateTimestampsNanos.all { it in observationStartNanos..observationEndNanos }) {
                "candidate timestamps must be inside the observation window"
            }
            if (kind == TrialKind.ACTION) {
                require(actionStartNanos != null && actionCompletionNanos != null) {
                    "action trials require start and completion timestamps"
                }
                require(actionStartNanos in observationStartNanos..observationEndNanos)
                require(actionCompletionNanos in actionStartNanos..observationEndNanos)
            } else {
                require(actionStartNanos == null && actionCompletionNanos == null) {
                    "negative-control trials must not contain action markers"
                }
            }
        }
    }

    data class Config(
        val minSampleFramesPerTrial: Int = 20,
        val minUsableActionTrials: Int = 2,
        val minUsableNegativeControls: Int = 1,
        val minHighConfidenceNegativeControls: Int = 3,
        val mediumRepeatability: Double = 0.6,
        val highRepeatability: Double = 0.8,
        val mediumAlignment: Double = 0.6,
        val highAlignment: Double = 0.8,
        val maxMediumControlHitRate: Double = 0.2,
        val minimumMediumQualityRate: Double = 0.75,
        val minimumHighQualityRate: Double = 0.9,
    ) {
        init {
            require(minSampleFramesPerTrial >= 1)
            require(minUsableActionTrials >= 1)
            require(minUsableNegativeControls >= 1)
            require(minHighConfidenceNegativeControls >= minUsableNegativeControls)
            val ratios = listOf(
                mediumRepeatability, highRepeatability, mediumAlignment, highAlignment,
                maxMediumControlHitRate, minimumMediumQualityRate, minimumHighQualityRate,
            )
            require(ratios.all { it.isFinite() && it in 0.0..1.0 })
            require(highRepeatability >= mediumRepeatability)
            require(highAlignment >= mediumAlignment)
            require(minimumHighQualityRate >= minimumMediumQualityRate)
        }
    }

    data class Result(
        val confidence: Confidence,
        val repeatability: Double?,
        val timingAlignment: Double?,
        val negativeControlHitRate: Double?,
        val usableActionTrials: Int,
        val usableNegativeControls: Int,
        val excludedLowQualityTrials: Int,
        val alignedActionTrials: Int,
        val actionTrialsWithCandidate: Int,
        val negativeControlsWithCandidate: Int,
        val qualityRate: Double,
        val warnings: List<String>,
    )

    val defaultConfig = Config()

    fun assess(trials: List<Trial>, config: Config = defaultConfig): Result {
        require(trials.map { it.id }.distinct().size == trials.size) { "trial ids must be unique" }
        val actionTrials = trials.filter { it.kind == TrialKind.ACTION }
        val controls = trials.filter { it.kind == TrialKind.NEGATIVE_CONTROL }
        val usableActions = actionTrials.filter { it.isUsable(config) }
        val usableControls = controls.filter { it.isUsable(config) }
        val excluded = trials.size - usableActions.size - usableControls.size
        val aligned = usableActions.count { trial ->
            trial.candidateTimestampsNanos.isNotEmpty() &&
                trial.candidateTimestampsNanos.all { it in trial.actionStartNanos!!..trial.actionCompletionNanos!! }
        }
        val actionWithCandidate = usableActions.count { it.candidateTimestampsNanos.isNotEmpty() }
        val controlsWithCandidate = usableControls.count { it.candidateTimestampsNanos.isNotEmpty() }
        val repeatability = usableActions.size.takeIf { it > 0 }?.let { aligned.toDouble() / it }
        val candidateObservationCount = usableActions.sumOf { it.candidateTimestampsNanos.size }
        val alignment = if (candidateObservationCount == 0) {
            0.0
        } else {
            usableActions.sumOf { trial ->
                trial.candidateTimestampsNanos.count { it in trial.actionStartNanos!!..trial.actionCompletionNanos!! }
            }.toDouble() / candidateObservationCount.toDouble()
        }
        val controlHitRate = usableControls.size.takeIf { it > 0 }?.let {
            controlsWithCandidate.toDouble() / it
        }
        val qualityRate = if (trials.isEmpty()) 0.0 else
            (usableActions.size + usableControls.size).toDouble() / trials.size
        val confidence = when {
            usableActions.size < config.minUsableActionTrials ||
                usableControls.size < config.minUsableNegativeControls ||
                repeatability == null || alignment == null || controlHitRate == null -> Confidence.UNKNOWN
            usableActions.size >= 3 &&
                usableControls.size >= config.minHighConfidenceNegativeControls &&
                repeatability >= config.highRepeatability &&
                alignment >= config.highAlignment &&
                controlHitRate == 0.0 &&
                qualityRate >= config.minimumHighQualityRate -> Confidence.HIGH
            repeatability >= config.mediumRepeatability &&
                alignment >= config.mediumAlignment &&
                controlHitRate <= config.maxMediumControlHitRate &&
                qualityRate >= config.minimumMediumQualityRate -> Confidence.MEDIUM
            else -> Confidence.LOW
        }
        val warnings = buildList {
            if (usableActions.size < config.minUsableActionTrials) add("insufficient usable action trials")
            if (usableControls.size < config.minUsableNegativeControls) add("negative-control evidence is missing or insufficient")
            if (excluded > 0) add("$excluded trial(s) excluded because capture quality or sample count was insufficient")
            if (controlsWithCandidate > 0) add("candidate also appeared in negative control(s)")
            if (repeatability != null && repeatability < config.mediumRepeatability) add("candidate repeatability is below the medium threshold")
            if (alignment != null && alignment < config.mediumAlignment) add("candidate timing alignment is below the medium threshold")
        }
        return Result(
            confidence = confidence,
            repeatability = repeatability,
            timingAlignment = alignment,
            negativeControlHitRate = controlHitRate,
            usableActionTrials = usableActions.size,
            usableNegativeControls = usableControls.size,
            excludedLowQualityTrials = excluded,
            alignedActionTrials = aligned,
            actionTrialsWithCandidate = actionWithCandidate,
            negativeControlsWithCandidate = controlsWithCandidate,
            qualityRate = qualityRate,
            warnings = warnings,
        )
    }

    private fun Trial.isUsable(config: Config): Boolean =
        captureComplete && droppedFrameCount == 0L && timestampRegressionCount == 0L &&
            sampleFrameCount >= config.minSampleFramesPerTrial
}
