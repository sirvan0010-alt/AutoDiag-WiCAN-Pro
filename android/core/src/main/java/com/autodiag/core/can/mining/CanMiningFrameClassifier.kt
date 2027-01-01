package com.autodiag.core.can.mining

/**
 * Classifies CAN layouts in one capture window as PERIODIC, EVENT, MIXED or UNKNOWN.
 * Results are descriptive evidence, not proof of a command or signal meaning.
 */
object CanMiningFrameClassifier {
    enum class FrameClass { PERIODIC, EVENT, MIXED, UNKNOWN }

    data class IdStats(
        val key: CanFrameView.Key,
        val frameCount: Int,
        val medianIntervalMillis: Double,
        val intervalCv: Double,
        /** Count of intervals above gapFactor × median; repeated gaps can indicate mixed traffic. */
        val longGapCount: Int,
        val longGapFraction: Double,
        val frameClass: FrameClass,
    )

    data class Config(
        val minPeriodicFrames: Int = 5,
        val maxPeriodicMedianMillis: Long = 500,
        val maxPeriodicCv: Double = 0.5,
        val minEventMedianMillis: Long = 500,
        val gapFactor: Double = 5.0,
    ) {
        init {
            require(minPeriodicFrames >= 2) { "minPeriodicFrames must be >= 2" }
            require(maxPeriodicMedianMillis >= 0L) { "maxPeriodicMedianMillis must be non-negative" }
            require(minEventMedianMillis >= 0L) { "minEventMedianMillis must be non-negative" }
            require(maxPeriodicCv >= 0.0 && maxPeriodicCv.isFinite()) { "maxPeriodicCv must be finite and non-negative" }
            require(gapFactor >= 1.0 && gapFactor.isFinite()) { "gapFactor must be finite and >= 1" }
        }
    }

    val defaultConfig = Config()

    /** Input order does not matter; each (ID, flags, DLC) layout is independent. */
    fun classify(
        frames: List<CanFrameView>,
        config: Config = defaultConfig,
    ): Map<CanFrameView.Key, IdStats> =
        frames.groupBy { it.key }.mapValues { (_, group) -> statsFor(group, config) }

    private fun statsFor(group: List<CanFrameView>, config: Config): IdStats {
        val sorted = group.sortedBy { it.timestampNanos }
        val intervals = sorted.zipWithNext { a, b ->
            (b.timestampNanos - a.timestampNanos).toDouble() / NANOS_PER_MILLI.toDouble()
        }.filter { it >= 0.0 }

        if (intervals.isEmpty()) {
            return IdStats(sorted.first().key, sorted.size, Double.NaN, Double.NaN, 0, 0.0, FrameClass.UNKNOWN)
        }

        val median = intervals.median()
        val longGapCount = intervals.count { it > median * config.gapFactor }
        val longGapFraction = longGapCount.toDouble() / intervals.size.toDouble()
        val kept = intervals.filter { it <= median * config.gapFactor }
        val dispersionBase = if (kept.size >= 2) kept else intervals
        val mean = dispersionBase.average()
        val cv = if (mean > 0.0) {
            val variance = dispersionBase.map { (it - mean) * (it - mean) }.average()
            kotlin.math.sqrt(variance) / mean
        } else {
            // Repeated timestamps are not evidence of a stable periodic stream.
            Double.POSITIVE_INFINITY
        }

        val classification = when {\n            median <= 0.0 -> FrameClass.UNKNOWN
            // One isolated gap is treated as capture loss; recurring gaps are evidence of mixed timing.
            longGapCount >= 2 && longGapFraction >= 0.1 -> FrameClass.MIXED
            sorted.size >= config.minPeriodicFrames &&
                median <= config.maxPeriodicMedianMillis &&
                cv <= config.maxPeriodicCv -> FrameClass.PERIODIC
            median >= config.minEventMedianMillis -> FrameClass.EVENT
            else -> FrameClass.MIXED
        }
        return IdStats(sorted.first().key, sorted.size, median, cv, longGapCount, longGapFraction, classification)
    }

    private fun List<Double>.median(): Double {
        val sorted = sorted()
        return if (sorted.size % 2 == 1) sorted[sorted.size / 2]
        else (sorted[sorted.size / 2 - 1] + sorted[sorted.size / 2]) / 2.0
    }

    private const val NANOS_PER_MILLI = 1_000_000L
}
