package com.kingmoth.core.activity

import com.kingmoth.core.config.RunLimits
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/** One GPS fix. [isMock] is true when Android reports the fix came from a mock location provider. */
public data class LocationFix(
    val timeMs: Long,
    val latitude: Double,
    val longitude: Double,
    val accuracyMeters: Double,
    val isMock: Boolean,
)

/** Why a run is not verified. */
public sealed interface RunProblem {
    /** At least one fix came from a mock location provider. */
    public data object MockLocation : RunProblem

    /** Steps per meter are outside the configured range. */
    public data class StepMismatch(
        val stepsPerMeter: Double,
    ) : RunProblem

    /** No step data was available, so the step cross-check could not run. */
    public data object NoStepData : RunProblem

    /** The run has no accepted distance. */
    public data object NoDistance : RunProblem
}

/** The plausibility result of one run. [excludedSegments] are indexes `i` of segments from fix `i` to `i + 1`. */
public data class RunEvaluation(
    val distanceMeters: Long,
    val excludedSegments: List<Int>,
    val gaps: List<Int>,
    val problem: RunProblem?,
) {
    /** Whether the run counts as a Verified_Run. */
    public val verified: Boolean get() = problem == null
}

/** Run plausibility, run on the client for feedback and again on the server, whose verdict is final. */
public object RunPlausibility {
    private const val EARTH_RADIUS_M = 6_371_008.8
    private const val MS_PER_SECOND = 1000.0

    /** Evaluates a run from its fixes in time order and its step count (null when no step sensor data exists). */
    public fun evaluate(
        fixes: List<LocationFix>,
        steps: Long?,
        limits: RunLimits,
    ): RunEvaluation {
        val sorted = fixes.sortedBy { it.timeMs }
        val excluded = mutableListOf<Int>()
        val gaps = mutableListOf<Int>()
        var meters = 0.0
        sorted.zipWithNext().forEachIndexed { i, (a, b) ->
            val dtMs = b.timeMs - a.timeMs
            val d = distanceMeters(a, b)
            when {
                dtMs > limits.maxFixGapMs -> gaps += i
                dtMs <= 0 || d / (dtMs / MS_PER_SECOND) > limits.maxRunSpeedMps -> excluded += i
                b.accuracyMeters > limits.maxFixAccuracyMeters -> excluded += i
                else -> meters += d
            }
        }
        val distance = meters.toLong()
        return RunEvaluation(distance, excluded, gaps, problemOf(sorted, steps, distance, limits))
    }

    private fun problemOf(
        fixes: List<LocationFix>,
        steps: Long?,
        distance: Long,
        limits: RunLimits,
    ): RunProblem? {
        val ratio = if (steps == null || distance == 0L) null else steps.toDouble() / distance
        return when {
            fixes.any { it.isMock } -> RunProblem.MockLocation
            distance == 0L -> RunProblem.NoDistance
            ratio == null -> RunProblem.NoStepData
            ratio !in limits.minStepsPerMeter..limits.maxStepsPerMeter -> RunProblem.StepMismatch(ratio)
            else -> null
        }
    }

    /** The great-circle distance between two fixes, in meters. */
    public fun distanceMeters(
        a: LocationFix,
        b: LocationFix,
    ): Double {
        val lat1 = Math.toRadians(a.latitude)
        val lat2 = Math.toRadians(b.latitude)
        val dLat = lat2 - lat1
        val dLon = Math.toRadians(b.longitude - a.longitude)
        val h = sin(dLat / 2) * sin(dLat / 2) + cos(lat1) * cos(lat2) * sin(dLon / 2) * sin(dLon / 2)
        return 2 * EARTH_RADIUS_M * asin(sqrt(h.coerceIn(0.0, 1.0)))
    }
}
