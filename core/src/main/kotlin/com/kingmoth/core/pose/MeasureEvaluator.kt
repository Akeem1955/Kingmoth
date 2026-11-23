package com.kingmoth.core.pose

import com.kingmoth.core.config.Comparison
import com.kingmoth.core.config.Condition
import com.kingmoth.core.config.Measure

/** Computes the named measures of one exercise for one pose. */
public object MeasureEvaluator {
    /**
     * Evaluates every measure in [measures] for [pose]. [cycleStart] is the pose at the start of the current
     * movement cycle and is used by [Measure.RiseFromCycleStart]; without it the rise is 0.
     */
    public fun evaluate(
        measures: Map<String, Measure>,
        pose: Pose,
        cycleStart: Pose?,
    ): Map<String, Double> {
        val w = pose.world
        val plain =
            measures
                .mapNotNull { (name, measure) ->
                    val value =
                        when (measure) {
                            is Measure.Angle -> PoseGeometry.angle(w[measure.a], w[measure.b], w[measure.c])
                            is Measure.AngleToVertical -> PoseGeometry.angleToVertical(w[measure.from], w[measure.to])
                            is Measure.HeightAbove ->
                                ratio(
                                    w[measure.reference].y - w[measure.point].y,
                                    PoseGeometry.distance(w[measure.scaleFrom], w[measure.scaleTo]),
                                )
                            is Measure.DistanceRatio ->
                                ratio(
                                    PoseGeometry.distance(w[measure.a], w[measure.b]),
                                    PoseGeometry.distance(w[measure.c], w[measure.d]),
                                )
                            is Measure.RiseFromCycleStart -> rise(measure, pose, cycleStart)
                            is Measure.MinOf, is Measure.MaxOf, is Measure.MeanOf -> null
                        }
                    value?.let { name to it }
                }.toMap()
        val combined =
            measures
                .mapNotNull { (name, measure) ->
                    val value =
                        when (measure) {
                            is Measure.MinOf -> measure.measures.minOf { plain.getValue(it) }
                            is Measure.MaxOf -> measure.measures.maxOf { plain.getValue(it) }
                            is Measure.MeanOf -> measure.measures.map { plain.getValue(it) }.average()
                            is Measure.Angle,
                            is Measure.AngleToVertical,
                            is Measure.HeightAbove,
                            is Measure.DistanceRatio,
                            is Measure.RiseFromCycleStart,
                            -> null
                        }
                    value?.let { name to it }
                }.toMap()
        return plain + combined
    }

    /** Whether every condition holds for [values]. */
    public fun allHold(
        conditions: List<Condition>,
        values: Map<String, Double>,
    ): Boolean = conditions.all { holds(it, values.getValue(it.measure)) }

    /** Whether one condition holds for [value]. */
    public fun holds(
        condition: Condition,
        value: Double,
    ): Boolean =
        when (condition.op) {
            Comparison.AT_MOST -> value <= condition.value
            Comparison.AT_LEAST -> value >= condition.value
        }

    private fun rise(
        measure: Measure.RiseFromCycleStart,
        pose: Pose,
        cycleStart: Pose?,
    ): Double {
        if (cycleStart == null) return 0.0
        // World landmarks are centered on the hips, so the rise is measured against the image position, where the
        // floor stays fixed, and scaled by the image distance between the scale landmarks.
        val now = pose.image[measure.point].y
        val before = cycleStart.image[measure.point].y
        val scale = imageDistance(cycleStart.image[measure.scaleFrom], cycleStart.image[measure.scaleTo])
        return ratio(before - now, scale)
    }

    private fun imageDistance(
        a: Landmark,
        b: Landmark,
    ): Double = kotlin.math.hypot(a.x - b.x, a.y - b.y)

    private fun ratio(
        numerator: Double,
        denominator: Double,
    ): Double = if (denominator == 0.0) 0.0 else numerator / denominator
}
