package com.kingmoth.core.config

import kotlinx.serialization.Serializable

/**
 * How the computer opponent plays (`opponent.json`). Chances are percentages rolled once per decision;
 * [reactionTicks] is how many ticks of an incoming attack it must see before it can respond.
 */
@Serializable
public data class OpponentConfig(
    val version: Int,
    val reactionTicks: Int,
    val decisionIntervalTicks: Int,
    val defendChancePct: Int,
    val attackChancePct: Int,
    val specialChancePct: Int,
    val kickChancePct: Int,
    val jumpChancePct: Int,
    val retreatChancePct: Int,
    val preferredGap: Int,
    val approachSlack: Int,
) {
    /** Returns every rule this file breaks. */
    public fun problems(): List<FieldProblem> {
        val p = Problems()
        p.nonNegative(reactionTicks.toLong(), "reactionTicks")
        p.positive(decisionIntervalTicks.toLong(), "decisionIntervalTicks")
        p.positive(preferredGap.toLong(), "preferredGap")
        p.nonNegative(approachSlack.toLong(), "approachSlack")
        listOf(
            "defendChancePct" to defendChancePct,
            "attackChancePct" to attackChancePct,
            "specialChancePct" to specialChancePct,
            "kickChancePct" to kickChancePct,
            "jumpChancePct" to jumpChancePct,
            "retreatChancePct" to retreatChancePct,
        ).forEach { (field, value) -> p.check(value in 0..MAX_CHANCE_PCT, field) { "must be between 0 and 100" } }
        return p.all
    }
}

private const val MAX_CHANCE_PCT = 100
