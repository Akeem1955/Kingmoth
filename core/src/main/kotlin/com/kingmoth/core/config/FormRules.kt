package com.kingmoth.core.config

import com.kingmoth.core.model.Exercise
import com.kingmoth.core.model.ExerciseKind
import com.kingmoth.core.model.Stat
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** The camera view an exercise must be filmed from, because some form faults are only visible from the side. */
@Serializable
public enum class CameraOrientation {
    @SerialName("front")
    FRONT,

    @SerialName("side")
    SIDE,
}

/**
 * A geometric quantity computed from the 33 MediaPipe pose landmarks of one frame. Landmark numbers are the
 * MediaPipe Pose Landmarker indices (0 nose, 11 and 12 shoulders, 23 and 24 hips, 25 and 26 knees, and so on).
 * Geometry uses world landmarks in meters, where y points down.
 */
@Serializable
public sealed interface Measure {
    /** The angle in degrees at landmark [b] between the segments to [a] and [c]. */
    @Serializable
    @SerialName("angle")
    public data class Angle(
        val a: Int,
        val b: Int,
        val c: Int,
    ) : Measure

    /** The angle in degrees between the segment [from] to [to] and the vertical axis, from 0 to 90. */
    @Serializable
    @SerialName("angleToVertical")
    public data class AngleToVertical(
        val from: Int,
        val to: Int,
    ) : Measure

    /**
     * How far [point] is above [reference], divided by the distance from [scaleFrom] to [scaleTo]. Positive
     * means above.
     */
    @Serializable
    @SerialName("heightAbove")
    public data class HeightAbove(
        val point: Int,
        val reference: Int,
        val scaleFrom: Int,
        val scaleTo: Int,
    ) : Measure

    /** The distance from [a] to [b] divided by the distance from [c] to [d]. */
    @Serializable
    @SerialName("distanceRatio")
    public data class DistanceRatio(
        val a: Int,
        val b: Int,
        val c: Int,
        val d: Int,
    ) : Measure

    /**
     * How far [point] has risen since the movement cycle started, divided by the distance from [scaleFrom] to
     * [scaleTo]. Used to detect the jump at the end of a burpee.
     */
    @Serializable
    @SerialName("riseFromCycleStart")
    public data class RiseFromCycleStart(
        val point: Int,
        val scaleFrom: Int,
        val scaleTo: Int,
    ) : Measure

    /** The smallest of other named measures. */
    @Serializable
    @SerialName("minOf")
    public data class MinOf(
        val measures: List<String>,
    ) : Measure

    /** The largest of other named measures. */
    @Serializable
    @SerialName("maxOf")
    public data class MaxOf(
        val measures: List<String>,
    ) : Measure

    /** The average of other named measures, used to combine the left and right side of the body. */
    @Serializable
    @SerialName("meanOf")
    public data class MeanOf(
        val measures: List<String>,
    ) : Measure
}

/** A comparison of a measure against a value. */
@Serializable
public enum class Comparison {
    @SerialName("atMost")
    AT_MOST,

    @SerialName("atLeast")
    AT_LEAST,
}

/** A condition on one named measure. */
@Serializable
public data class Condition(
    val measure: String,
    val op: Comparison,
    val value: Double,
)

/**
 * One phase of a movement cycle. The phase is entered when every [enter] condition holds. If the phase is not
 * reached within the exercise's `maxPhaseMs`, the cycle is abandoned with [missingFault].
 */
@Serializable
public data class PhaseRule(
    val name: String,
    val enter: List<Condition>,
    val missingFault: String,
)

/** How a threshold judges the values a measure took during its span. */
@Serializable
public enum class ThresholdCheck {
    /** The smallest value seen must be at most the threshold, for example the depth of a squat. */
    @SerialName("peakAtMost")
    PEAK_AT_MOST,

    /** The largest value seen must be at least the threshold. */
    @SerialName("peakAtLeast")
    PEAK_AT_LEAST,

    /** Every value seen must be at most the threshold. */
    @SerialName("alwaysAtMost")
    ALWAYS_AT_MOST,

    /** Every value seen must be at least the threshold, for example a straight body line. */
    @SerialName("alwaysAtLeast")
    ALWAYS_AT_LEAST,
}

/**
 * A form threshold. For a Cycle_Exercise, [phaseIndex] selects the phase span it applies to (from entering that
 * phase until entering the next one), and null means the whole cycle. Hold_Exercises use only `always` checks
 * with a null [phaseIndex].
 */
@Serializable
public data class ThresholdRule(
    val measure: String,
    val phaseIndex: Int?,
    val check: ThresholdCheck,
    val value: Double,
    val fault: String,
)

/** The Form_Rules of one Supported_Exercise. */
@Serializable
public data class ExerciseRule(
    val displayName: String,
    val muscleGroup: String,
    val instructions: String,
    val orientation: CameraOrientation,
    val requiredLandmarks: List<Int>,
    val measures: Map<String, Measure>,
    val thresholds: List<ThresholdRule>,
    val phases: List<PhaseRule>?,
    val minCycleMs: Long?,
    val maxPhaseMs: Long?,
    val repsPerCycle: Int?,
    val holdRepIntervalSeconds: Int?,
)

/** The Form_Rules for every Supported_Exercise (`form-rules.json`). */
@Serializable
public data class FormRulesConfig(
    val version: Int,
    val minLandmarkVisibility: Double,
    val exercises: Map<Exercise, ExerciseRule>,
) {
    /** The rule for [exercise]. Valid configs contain every exercise, which [problems] checks at load time. */
    public fun ruleFor(exercise: Exercise): ExerciseRule = exercises.getValue(exercise)

    /** Returns every rule this file breaks. */
    public fun problems(conversion: ConversionTable?): List<FieldProblem> {
        val p = Problems()
        p.inRange(minLandmarkVisibility, 0.0, 1.0, "minLandmarkVisibility")
        Exercise.entries.forEach { exercise ->
            val key = exercise.name.lowercase()
            val rule = exercises[exercise]
            if (rule == null) {
                p.add("exercises.$key", "is missing")
            } else {
                validateRule(exercise, rule, "exercises.$key", p)
                val stat: Stat? = conversion?.exercises?.get(exercise)?.stat
                p.check(conversion == null || stat != null, "exercises.$key") { "has no entry in conversion.json" }
            }
        }
        return p.all
    }

    private fun validateRule(
        exercise: Exercise,
        rule: ExerciseRule,
        path: String,
        p: Problems,
    ) {
        p.check(rule.displayName.isNotBlank(), "$path.displayName") { "must not be blank" }
        p.check(rule.instructions.isNotBlank(), "$path.instructions") { "must not be blank" }
        p.check(rule.requiredLandmarks.isNotEmpty(), "$path.requiredLandmarks") { "must not be empty" }
        rule.requiredLandmarks.forEach { index ->
            p.check(index in LANDMARK_RANGE, "$path.requiredLandmarks") { "landmark $index is not in 0..32" }
        }
        p.check(rule.thresholds.isNotEmpty(), "$path.thresholds") { "needs at least one threshold with a fault" }
        validateMeasures(rule, path, p)
        rule.thresholds.forEachIndexed { i, threshold ->
            p.check(threshold.measure in rule.measures, "$path.thresholds[$i].measure") {
                "'${threshold.measure}' is not a defined measure"
            }
            p.check(threshold.fault.isNotBlank(), "$path.thresholds[$i].fault") { "must name a fault" }
        }
        when (exercise.kind) {
            ExerciseKind.CYCLE -> validateCycle(rule, path, p)
            ExerciseKind.HOLD -> validateHold(rule, path, p)
        }
    }

    private fun validateMeasures(
        rule: ExerciseRule,
        path: String,
        p: Problems,
    ) {
        rule.measures.forEach { (name, measure) ->
            val field = "$path.measures.$name"
            landmarksOf(measure).forEach { index ->
                p.check(index in LANDMARK_RANGE, field) { "landmark $index is not in 0..32" }
            }
            val refs =
                when (measure) {
                    is Measure.MinOf -> measure.measures
                    is Measure.MaxOf -> measure.measures
                    is Measure.MeanOf -> measure.measures
                    is Measure.Angle,
                    is Measure.AngleToVertical,
                    is Measure.HeightAbove,
                    is Measure.DistanceRatio,
                    is Measure.RiseFromCycleStart,
                    -> emptyList()
                }
            refs.forEach { ref ->
                val target = rule.measures[ref]
                p.check(target != null, field) { "refers to undefined measure '$ref'" }
                p.check(target !is Measure.MinOf && target !is Measure.MaxOf && target !is Measure.MeanOf, field) {
                    "may only combine plain measures, '$ref' is itself combined"
                }
            }
        }
    }

    private fun validateCycle(
        rule: ExerciseRule,
        path: String,
        p: Problems,
    ) {
        val phases = rule.phases
        p.check(phases != null && phases.size >= MIN_CYCLE_PHASES, "$path.phases") {
            "a cycle exercise needs at least $MIN_CYCLE_PHASES phases"
        }
        p.check(phases == null || phases.first().name == phases.last().name, "$path.phases") {
            "the last phase must repeat the first, so cycles chain"
        }
        phases?.forEachIndexed { i, phase ->
            p.check(phase.enter.isNotEmpty(), "$path.phases[$i].enter") { "must have at least one condition" }
            phase.enter.forEach { condition ->
                p.check(condition.measure in rule.measures, "$path.phases[$i].enter") {
                    "'${condition.measure}' is not a defined measure"
                }
            }
        }
        rule.thresholds.forEachIndexed { i, threshold ->
            val index = threshold.phaseIndex
            p.check(index == null || (phases != null && index in 0 until phases.size - 1), "$path.thresholds[$i]") {
                "phaseIndex must point at a phase before the final one"
            }
        }
        p.positive(rule.minCycleMs ?: 0, "$path.minCycleMs")
        p.positive(rule.maxPhaseMs ?: 0, "$path.maxPhaseMs")
        p.positive((rule.repsPerCycle ?: 0).toLong(), "$path.repsPerCycle")
        p.check(rule.holdRepIntervalSeconds == null, "$path.holdRepIntervalSeconds") { "only applies to holds" }
    }

    private fun validateHold(
        rule: ExerciseRule,
        path: String,
        p: Problems,
    ) {
        p.check(rule.phases == null, "$path.phases") { "a hold exercise has no phases" }
        p.positive((rule.holdRepIntervalSeconds ?: 0).toLong(), "$path.holdRepIntervalSeconds")
        rule.thresholds.forEachIndexed { i, threshold ->
            val alwaysCheck =
                threshold.check == ThresholdCheck.ALWAYS_AT_MOST || threshold.check == ThresholdCheck.ALWAYS_AT_LEAST
            p.check(threshold.phaseIndex == null && alwaysCheck, "$path.thresholds[$i]") {
                "hold thresholds must be 'always' checks with no phaseIndex"
            }
        }
    }
}

/** MediaPipe Pose Landmarker numbers its 33 landmarks 0 to 32. */
private const val LAST_LANDMARK = 32
private val LANDMARK_RANGE = 0..LAST_LANDMARK
private const val MIN_CYCLE_PHASES = 3

private fun landmarksOf(measure: Measure): List<Int> =
    when (measure) {
        is Measure.Angle -> listOf(measure.a, measure.b, measure.c)
        is Measure.AngleToVertical -> listOf(measure.from, measure.to)
        is Measure.HeightAbove -> listOf(measure.point, measure.reference, measure.scaleFrom, measure.scaleTo)
        is Measure.DistanceRatio -> listOf(measure.a, measure.b, measure.c, measure.d)
        is Measure.RiseFromCycleStart -> listOf(measure.point, measure.scaleFrom, measure.scaleTo)
        is Measure.MinOf -> emptyList()
        is Measure.MaxOf -> emptyList()
        is Measure.MeanOf -> emptyList()
    }
