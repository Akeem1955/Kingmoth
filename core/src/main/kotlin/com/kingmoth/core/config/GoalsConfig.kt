package com.kingmoth.core.config

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** The kinds of daily goal a player can set. */
@Serializable
public enum class GoalKind {
    @SerialName("reps")
    REPS,

    @SerialName("runMeters")
    RUN_METERS,

    @SerialName("hydrationMl")
    HYDRATION_ML,

    @SerialName("calories")
    CALORIES,

    @SerialName("proteinG")
    PROTEIN_G,

    @SerialName("carbsG")
    CARBS_G,

    @SerialName("fatG")
    FAT_G,
}

/** The allowed range of one goal. */
@Serializable
public data class GoalRange(
    val min: Long,
    val max: Long,
)

/** The goal ranges (`goals.json`). */
@Serializable
public data class GoalsConfig(
    val version: Int,
    val ranges: Map<GoalKind, GoalRange>,
) {
    /** Returns every rule this file breaks. */
    public fun problems(): List<FieldProblem> {
        val p = Problems()
        GoalKind.entries.forEach { kind ->
            val range = ranges[kind]
            val field = "ranges.${kind.name.lowercase()}"
            if (range == null) {
                p.add(field, "is missing")
            } else {
                p.nonNegative(range.min, "$field.min")
                p.check(range.max >= range.min, "$field.max") { "must be at least min" }
            }
        }
        return p.all
    }
}
