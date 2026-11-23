package com.kingmoth.core.pose

import com.kingmoth.core.config.ExerciseRule
import com.kingmoth.core.config.TimeoutsConfig
import com.kingmoth.core.model.Exercise
import com.kingmoth.core.model.ExerciseKind

/** Something the Workout_Tracker UI must react to. */
public sealed interface TrackerEvent {
    /** One or more Reps were counted. [totalReps] is the new count. */
    public data class RepCounted(
        val totalReps: Int,
        val atMs: Long,
    ) : TrackerEvent

    /** A cycle failed a threshold or a phase. The Rep is withheld. */
    public data class RepRejected(
        val fault: String,
        val atMs: Long,
    ) : TrackerEvent

    /** A cycle was faster than the minimum cycle duration. */
    public data class RepTooFast(
        val atMs: Long,
    ) : TrackerEvent

    /** A hold left its tolerance. The Hold_Time is kept. */
    public data class HoldPaused(
        val fault: String,
    ) : TrackerEvent

    /** A paused hold is back within tolerance. */
    public data object HoldResumed : TrackerEvent

    /** The body has not been detected for longer than the body-lost timeout. */
    public data object BodyLost : TrackerEvent

    /** The body is detected again after [BodyLost]. */
    public data object BodyFound : TrackerEvent

    /** Required landmarks have been missing for longer than the reposition timeout. */
    public data object AdjustPosition : TrackerEvent

    /** Required landmarks are visible again after [AdjustPosition]. */
    public data object PositionOk : TrackerEvent

    /** More than one person is in the frame. Only the closest is tracked. */
    public data object MultiplePeople : TrackerEvent
}

/**
 * The progress of the current movement cycle. Span `i` runs from entering phase `i` until entering phase `i + 1`;
 * thresholds are judged on the smallest and largest value of each measure within a span.
 */
public data class CycleProgress(
    val nextPhase: Int,
    val startedAtMs: Long,
    val phaseEnteredAtMs: Long,
    val startPose: Pose,
    val leftStart: Boolean,
    val minBySpan: Map<String, Map<Int, Double>>,
    val maxBySpan: Map<String, Map<Int, Double>>,
)

/** The full Workout_Tracker state for one selected exercise. Immutable: [FormVerifier.onFrame] returns a new one. */
public data class TrackerState(
    val exercise: Exercise,
    val reps: Int,
    val holdMs: Long,
    val holdPaused: Boolean,
    val lastValidHoldMs: Long?,
    val lastFrameMs: Long?,
    val lastBodySeenMs: Long?,
    val bodyLost: Boolean,
    val missingSinceMs: Long?,
    val repositionShown: Boolean,
    val multiplePeopleShown: Boolean,
    val cycle: CycleProgress?,
) {
    /** Whole seconds of valid hold. */
    public val holdSeconds: Long get() = holdMs / MS_PER_SECOND

    public companion object {
        /** A fresh state: selecting an exercise always starts here, with Reps and Hold_Time at 0. */
        public fun start(exercise: Exercise): TrackerState =
            TrackerState(
                exercise = exercise,
                reps = 0,
                holdMs = 0,
                holdPaused = false,
                lastValidHoldMs = null,
                lastFrameMs = null,
                lastBodySeenMs = null,
                bodyLost = false,
                missingSinceMs = null,
                repositionShown = false,
                multiplePeopleShown = false,
                cycle = null,
            )
    }
}

/** One frame's tracked pose, its measures and its timestamp. */
internal data class Sample(
    val pose: Pose,
    val values: Map<String, Double>,
    val atMs: Long,
)

internal const val MS_PER_SECOND = 1000L

/**
 * Verifies form and counts Reps for one Supported_Exercise from pose frames. Pure: time comes only from frame
 * timestamps, so recorded sessions replay identically.
 */
public class FormVerifier(
    private val rule: ExerciseRule,
    kind: ExerciseKind,
    private val minVisibility: Double,
    private val timeouts: TimeoutsConfig,
) {
    private val counter: RepCounter =
        when (kind) {
            ExerciseKind.CYCLE -> CycleCounter(rule)
            ExerciseKind.HOLD -> HoldCounter(rule, timeouts.cameraStallMs)
        }

    /** Processes one frame and returns the new state with the events it caused. */
    public fun onFrame(
        state: TrackerState,
        frame: PoseFrame,
    ): Pair<TrackerState, List<TrackerEvent>> {
        val events = mutableListOf<TrackerEvent>()
        val now = frame.timestampMs
        val pose = closest(frame.poses)
        val seen = multiplePeople(state, frame, events)
        val next =
            when {
                pose == null -> noBody(seen, now, events)
                !requiredVisible(pose) -> missingLandmarks(bodyFound(seen, now, events), now, events)
                else -> count(bodyFound(seen, now, events), pose, now, events)
            }
        return next.copy(lastFrameMs = now) to events
    }

    private fun multiplePeople(
        state: TrackerState,
        frame: PoseFrame,
        events: MutableList<TrackerEvent>,
    ): TrackerState {
        val many = frame.poses.size > 1
        if (many && !state.multiplePeopleShown) events += TrackerEvent.MultiplePeople
        return state.copy(multiplePeopleShown = many)
    }

    private fun noBody(
        state: TrackerState,
        now: Long,
        events: MutableList<TrackerEvent>,
    ): TrackerState {
        val since = state.lastBodySeenMs ?: now
        val lost = now - since > timeouts.bodyLostMs
        if (lost && !state.bodyLost) events += TrackerEvent.BodyLost
        // Counting pauses: no hold time accrues, and a lost body abandons the cycle, but Reps and Hold_Time stay.
        return state.copy(
            lastBodySeenMs = since,
            bodyLost = state.bodyLost || lost,
            cycle = if (lost) null else state.cycle,
            lastValidHoldMs = null,
        )
    }

    private fun bodyFound(
        state: TrackerState,
        now: Long,
        events: MutableList<TrackerEvent>,
    ): TrackerState {
        if (state.bodyLost) events += TrackerEvent.BodyFound
        return state.copy(lastBodySeenMs = now, bodyLost = false)
    }

    private fun missingLandmarks(
        state: TrackerState,
        now: Long,
        events: MutableList<TrackerEvent>,
    ): TrackerState {
        val since = state.missingSinceMs ?: now
        val prompt = now - since > timeouts.repositionPromptMs
        if (prompt && !state.repositionShown) events += TrackerEvent.AdjustPosition
        return state.copy(
            missingSinceMs = since,
            repositionShown = state.repositionShown || prompt,
            lastValidHoldMs = null,
        )
    }

    private fun count(
        state: TrackerState,
        pose: Pose,
        now: Long,
        events: MutableList<TrackerEvent>,
    ): TrackerState {
        if (state.repositionShown) events += TrackerEvent.PositionOk
        val visible = state.copy(missingSinceMs = null, repositionShown = false)
        val values = MeasureEvaluator.evaluate(rule.measures, pose, visible.cycle?.startPose)
        return counter.step(visible, Sample(pose, values, now), events)
    }

    private fun requiredVisible(pose: Pose): Boolean =
        rule.requiredLandmarks.all { pose.image[it].visibility >= minVisibility }

    public companion object {
        /** The pose with the largest torso, which is the person closest to the camera. */
        public fun closest(poses: List<Pose>): Pose? = poses.maxByOrNull { it.torsoArea }

        /** The Rep times kept when an invalid camera source is detected at [detectedAtMs]: only earlier ones. */
        public fun keepBefore(
            repTimesMs: List<Long>,
            detectedAtMs: Long,
        ): List<Long> = repTimesMs.filter { it < detectedAtMs }
    }
}
