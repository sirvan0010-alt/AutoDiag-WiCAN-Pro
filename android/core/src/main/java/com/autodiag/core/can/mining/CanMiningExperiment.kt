package com.autodiag.core.can.mining

import com.autodiag.core.can.CanCaptureSession
import com.autodiag.core.can.CanMiningWindow

/**
 * User annotation attached to a passive capture.
 *
 * Markers describe what the operator did; they do not prove the vehicle accepted
 * the action and they never cause a CAN transmission.
 */
data class CanMiningEventMarker(
    val id: String,
    val trialId: String,
    val kind: Kind,
    val offsetNanos: Long,
    val label: String,
    val note: String? = null,
) {
    enum class Kind { ACTION_STARTED, ACTION_COMPLETED, NOTE }

    init {
        require(id.isNotBlank()) { "marker id must not be blank" }
        require(trialId.isNotBlank()) { "trial id must not be blank" }
        require(offsetNanos >= 0L) { "marker offset must be non-negative" }
        require(label.isNotBlank()) { "marker label must not be blank" }
    }
}

/** Non-overlapping windows ready to be passed to the existing offline diff engine. */
data class CanMiningTrialWindows(
    val trialId: String,
    val startMarkerId: String,
    val completionMarkerId: String,
    val baseline: CanMiningWindow?,
    val event: CanMiningWindow,
    val postEvent: CanMiningWindow,
)

/**
 * Experiment annotations over the existing capture-v1 session.
 *
 * A trial is complete only after both ACTION_STARTED and ACTION_COMPLETED markers
 * exist. A NOTE marker is informational. All offsets are capture-relative monotonic
 * nanoseconds, matching CanCaptureRecord.timestampNanos.
 */
data class CanMiningExperiment(
    val id: String,
    val label: String,
    val capture: CanCaptureSession,
    val markers: List<CanMiningEventMarker>,
) {
    init {
        require(id.isNotBlank()) { "experiment id must not be blank" }
        require(label.isNotBlank()) { "experiment label must not be blank" }
        require(markers.map { it.id }.distinct().size == markers.size) { "marker ids must be unique" }

        markers.groupBy { it.trialId }.forEach { (trialId, trialMarkers) ->
            val starts = trialMarkers.filter { it.kind == CanMiningEventMarker.Kind.ACTION_STARTED }
            val completions = trialMarkers.filter { it.kind == CanMiningEventMarker.Kind.ACTION_COMPLETED }
            require(starts.size <= 1) { "trial $trialId has more than one action-start marker" }
            require(completions.size <= 1) { "trial $trialId has more than one action-completion marker" }
            if (starts.isNotEmpty() && completions.isNotEmpty()) {
                require(completions.single().offsetNanos > starts.single().offsetNanos) {
                    "action completion must occur after action start"
                }
            }
        }
    }

    /**
     * Build baseline/event/post-event windows for one completed trial.
     *
     * Windows use inclusive bounds, so adjacent windows are separated by one
     * nanosecond to keep them non-overlapping for CanMiningDiff.
     * Returns null while either action marker is still missing.
     */
    fun windowsFor(
        trialId: String,
        baselineDurationNanos: Long,
        postEventDurationNanos: Long,
    ): CanMiningTrialWindows? {
        require(trialId.isNotBlank()) { "trial id must not be blank" }
        require(baselineDurationNanos > 0L) { "baseline duration must be > 0" }
        require(postEventDurationNanos > 0L) { "post-event duration must be > 0" }

        val trialMarkers = markers.filter { it.trialId == trialId }
        val start = trialMarkers.singleOrNull { it.kind == CanMiningEventMarker.Kind.ACTION_STARTED }
            ?: return null
        val completed = trialMarkers.singleOrNull { it.kind == CanMiningEventMarker.Kind.ACTION_COMPLETED }
            ?: return null

        val baseline = if (start.offsetNanos > 0L) {
            val baselineStart = (start.offsetNanos - baselineDurationNanos).coerceAtLeast(0L)
            CanMiningWindow(baselineStart, start.offsetNanos - 1L)
        } else null

        val postStart = Math.addExact(completed.offsetNanos, 1L)
        val postEnd = Math.addExact(completed.offsetNanos, postEventDurationNanos)

        return CanMiningTrialWindows(
            trialId = trialId,
            startMarkerId = start.id,
            completionMarkerId = completed.id,
            baseline = baseline,
            event = CanMiningWindow(start.offsetNanos, completed.offsetNanos),
            postEvent = CanMiningWindow(postStart, postEnd),
        )
    }

    /**
     * Build windows for every completed trial in chronological action-start order.
     * Incomplete trials are omitted; their markers remain available for review.
     */
    fun completedTrialWindows(
        baselineDurationNanos: Long,
        postEventDurationNanos: Long,
    ): List<CanMiningTrialWindows> {
        require(baselineDurationNanos > 0L) { "baseline duration must be > 0" }
        require(postEventDurationNanos > 0L) { "post-event duration must be > 0" }

        return markers
            .asSequence()
            .filter { it.kind == CanMiningEventMarker.Kind.ACTION_STARTED }
            .sortedBy { it.offsetNanos }
            .map { it.trialId }
            .distinct()
            .mapNotNull { trialId ->
                windowsFor(trialId, baselineDurationNanos, postEventDurationNanos)
            }
            .toList()
    }
}
