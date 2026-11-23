package com.kingmoth.core.config

import kotlinx.serialization.Serializable

/** How close each daily total must be to its Daily_Nutrient_Goal, as a percentage either side. */
@Serializable
public data class NutrientTolerances(
    val caloriesPct: Int,
    val proteinPct: Int,
    val carbsPct: Int,
    val fatPct: Int,
)

/** The nutrition configuration (`nutrition.json`). */
@Serializable
public data class NutritionConfig(
    val version: Int,
    val tolerances: NutrientTolerances,
    val requestTimeoutMs: Long,
    val photoTimeoutMs: Long,
    val photoMaxEdgePx: Int,
    val photoMaxBytes: Int,
) {
    /** Returns every rule this file breaks. */
    public fun problems(): List<FieldProblem> {
        val p = Problems()
        listOf(
            "tolerances.caloriesPct" to tolerances.caloriesPct,
            "tolerances.proteinPct" to tolerances.proteinPct,
            "tolerances.carbsPct" to tolerances.carbsPct,
            "tolerances.fatPct" to tolerances.fatPct,
        ).forEach { (field, value) -> p.check(value in 0..MAX_PCT, field) { "must be between 0 and 100" } }
        p.positive(requestTimeoutMs, "requestTimeoutMs")
        p.positive(photoTimeoutMs, "photoTimeoutMs")
        p.positive(photoMaxEdgePx.toLong(), "photoMaxEdgePx")
        p.positive(photoMaxBytes.toLong(), "photoMaxBytes")
        return p.all
    }
}

private const val MAX_PCT = 100
