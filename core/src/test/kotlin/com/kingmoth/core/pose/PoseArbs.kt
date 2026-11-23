package com.kingmoth.core.pose

import com.kingmoth.core.config.BundledConfig
import com.kingmoth.core.config.CameraOrientation
import com.kingmoth.core.config.Comparison
import com.kingmoth.core.config.Condition
import com.kingmoth.core.config.ConfigLoadResult
import com.kingmoth.core.config.ExerciseRule
import com.kingmoth.core.config.Measure
import com.kingmoth.core.config.PhaseRule
import com.kingmoth.core.config.ThresholdCheck
import com.kingmoth.core.config.ThresholdRule
import com.kingmoth.core.config.TimeoutsConfig
import com.kingmoth.core.model.ExerciseKind
import kotlin.math.cos
import kotlin.math.sin

/** The bundled timeouts, so tests use the same body-lost and reposition limits as the app. */
val timeouts: TimeoutsConfig by lazy { (BundledConfig.load() as ConfigLoadResult.Loaded).config.timeouts }

/** Landmarks 0, 1 and 2 form the measured joint; landmark 1 is the vertex. All landmarks are visible. */
fun poseWithAngle(
    degrees: Double,
    scale: Double = 1.0,
    visibility: Double = 1.0,
): Pose {
    val radians = Math.toRadians(degrees)
    val points =
        List(Pose.LANDMARK_COUNT) { i ->
            when (i) {
                0 -> Landmark(1.0, 0.0, 0.0, visibility)
                1 -> Landmark(0.0, 0.0, 0.0, visibility)
                2 -> Landmark(cos(radians), sin(radians), 0.0, visibility)
                else -> Landmark(0.0, 0.0, 0.0, visibility)
            }
        }
    val image =
        List(Pose.LANDMARK_COUNT) { i ->
            val x = 0.5 + (i % 4 - 1.5) * 0.05 * scale
            val y = 0.5 + (i / 4 - 4.0) * 0.03 * scale
            Landmark(x, y, 0.0, visibility)
        }
    return Pose(image, points)
}

private val joint = mapOf("joint" to Measure.Angle(0, 1, 2))

/** A cycle rule on one joint: top (160+), bottom (100-), top. Depth must reach 90. */
val cycleRule =
    ExerciseRule(
        displayName = "Test cycle",
        muscleGroup = "test",
        instructions = "test",
        orientation = CameraOrientation.SIDE,
        requiredLandmarks = listOf(0, 1, 2),
        measures = joint,
        thresholds = listOf(ThresholdRule("joint", 1, ThresholdCheck.PEAK_AT_MOST, 90.0, "shallow_depth")),
        phases =
            listOf(
                PhaseRule("top", listOf(Condition("joint", Comparison.AT_LEAST, 160.0)), "not_in_position"),
                PhaseRule("bottom", listOf(Condition("joint", Comparison.AT_MOST, 100.0)), "shallow_depth"),
                PhaseRule("top", listOf(Condition("joint", Comparison.AT_LEAST, 160.0)), "incomplete_lockout"),
            ),
        minCycleMs = 500,
        maxPhaseMs = 5_000,
        repsPerCycle = 1,
        holdRepIntervalSeconds = null,
    )

/** A hold rule on one joint: the angle must stay at 165 or more. One Rep per 10 s. */
val holdRule =
    ExerciseRule(
        displayName = "Test hold",
        muscleGroup = "test",
        instructions = "test",
        orientation = CameraOrientation.SIDE,
        requiredLandmarks = listOf(0, 1, 2),
        measures = joint,
        thresholds = listOf(ThresholdRule("joint", null, ThresholdCheck.ALWAYS_AT_LEAST, 165.0, "sagging_hips")),
        phases = null,
        minCycleMs = null,
        maxPhaseMs = null,
        repsPerCycle = null,
        holdRepIntervalSeconds = 10,
    )

fun cycleVerifier() = FormVerifier(cycleRule, ExerciseKind.CYCLE, 0.5, timeouts)

fun holdVerifier() = FormVerifier(holdRule, ExerciseKind.HOLD, 0.5, timeouts)

/** Feeds frames through [verifier] and returns the final state and every event. */
fun run(
    verifier: FormVerifier,
    start: TrackerState,
    frames: List<PoseFrame>,
): Pair<TrackerState, List<TrackerEvent>> =
    frames.fold(start to emptyList()) { (state, events), frame ->
        val (next, new) = verifier.onFrame(state, frame)
        next to events + new
    }

/** Frames moving the joint through [angles], one every [stepMs], starting at [startMs]. */
fun framesFor(
    angles: List<Double>,
    startMs: Long,
    stepMs: Long,
): List<PoseFrame> = angles.mapIndexed { i, a -> PoseFrame(startMs + i * stepMs, listOf(poseWithAngle(a))) }
