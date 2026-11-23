package com.kingmoth.core.config

import kotlinx.serialization.Serializable

/** Run plausibility limits used on the client for feedback and on the server as the final check. */
@Serializable
public data class RunLimits(
    val maxRunSpeedMps: Double,
    val minStepsPerMeter: Double,
    val maxStepsPerMeter: Double,
    val maxFixGapMs: Long,
    val maxFixAccuracyMeters: Double,
    val locationIntervalMs: Long,
)

/** Hydration ranges, in milliliters. */
@Serializable
public data class HydrationLimits(
    val minTargetMl: Int,
    val maxTargetMl: Int,
    val defaultTargetMl: Int,
    val maxSingleEntryMl: Int,
    val minReminderIntervalMinutes: Int,
)

/** The activity configuration (`activity.json`). */
@Serializable
public data class ActivityConfig(
    val version: Int,
    val run: RunLimits,
    val hydration: HydrationLimits,
) {
    /** Returns every rule this file breaks. */
    public fun problems(): List<FieldProblem> {
        val p = Problems()
        p.check(run.maxRunSpeedMps > 0, "run.maxRunSpeedMps") { "must be positive" }
        p.check(run.minStepsPerMeter > 0, "run.minStepsPerMeter") { "must be positive" }
        p.check(run.maxStepsPerMeter > run.minStepsPerMeter, "run.maxStepsPerMeter") {
            "must be above minStepsPerMeter"
        }
        p.positive(run.maxFixGapMs, "run.maxFixGapMs")
        p.check(run.maxFixAccuracyMeters > 0, "run.maxFixAccuracyMeters") { "must be positive" }
        p.positive(run.locationIntervalMs, "run.locationIntervalMs")
        p.positive(hydration.minTargetMl.toLong(), "hydration.minTargetMl")
        p.check(hydration.maxTargetMl >= hydration.minTargetMl, "hydration.maxTargetMl") {
            "must be at least minTargetMl"
        }
        val targetRange = hydration.minTargetMl..hydration.maxTargetMl
        p.check(hydration.defaultTargetMl in targetRange, "hydration.defaultTargetMl") {
            "must be inside the target range"
        }
        p.positive(hydration.maxSingleEntryMl.toLong(), "hydration.maxSingleEntryMl")
        p.positive(hydration.minReminderIntervalMinutes.toLong(), "hydration.minReminderIntervalMinutes")
        return p.all
    }
}
