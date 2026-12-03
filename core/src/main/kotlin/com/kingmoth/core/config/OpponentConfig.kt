package com.kingmoth.core.config

import kotlinx.serialization.Serializable

/**
 * How the computer opponent plays (`opponent.json`). Chances and weights are percentages.
 *
 * Reactions:
 * - [reactionTicks] plus up to [reactionJitterTicks] more, rolled for each new attack: how long it must see an attack
 *   before it can respond, so its reactions vary like a person's.
 * - [defendChancePct]: it answers a seen attack or shot correctly (crouch, jump, block or dash out).
 * - [punishChancePct]: it hits back during the recovery of an attack that missed or was blocked.
 * - [antiAirChancePct]: it hits a jumping player on the way down.
 *
 * Neutral-game brain (a lookahead search, see the core opponent planner):
 * - [decisionIntervalTicks]: how often it picks a new plan.
 * - [lookaheadTicks]: how far ahead it plays each plan with the real engine.
 * - [predictedResponses]: how many of the player's most likely habits each plan is tested against.
 * - [riskPct], [leadRiskPct], [tiltRiskPct]: how much damage taken counts against damage dealt, normally, when it
 *   is ahead on health (careful), and when it is behind on low health (reckless). [lowHealthPct] is "low".
 * - [energyPenaltyPct]: how much each point of energy a plan spends counts against it.
 * - [mistakeChancePct]: how often it takes its second-best plan, as people do.
 * - [repeatPenaltyPct]: how much less a plan is worth right after it was used, so the computer mixes its moves.
 * - [spacingValue]: what a plan that ends at fighting distance is worth, in health points, so it closes in.
 * - [idleAfterTicks]: how many still ticks count as the player waiting, for the habit model.
 *
 * Pace and spacing:
 * - [attackCooldownTicks], [specialCooldownTicks]: the least time between its own attack starts and between its
 *   specials outside a punish.
 * - [specialReserveAttacks]: it keeps energy for this many punches after a special or a dash.
 * - [attackPowerPct]: the share of the player's attack stat it fights with. It mirrors every other stat.
 * - [preferredGap], [approachSlack]: the spacing it walks to between decisions.
 */
@Serializable
public data class OpponentConfig(
    val version: Int,
    val reactionTicks: Int,
    val reactionJitterTicks: Int,
    val defendChancePct: Int,
    val punishChancePct: Int,
    val antiAirChancePct: Int,
    val decisionIntervalTicks: Int,
    val lookaheadTicks: Int,
    val predictedResponses: Int,
    val riskPct: Int,
    val leadRiskPct: Int,
    val tiltRiskPct: Int,
    val lowHealthPct: Int,
    val energyPenaltyPct: Int,
    val mistakeChancePct: Int,
    val repeatPenaltyPct: Int,
    val spacingValue: Int,
    val idleAfterTicks: Int,
    val attackCooldownTicks: Int,
    val specialCooldownTicks: Int,
    val specialReserveAttacks: Int,
    val attackPowerPct: Int,
    val preferredGap: Int,
    val approachSlack: Int,
) {
    /** Returns every rule this file breaks. */
    public fun problems(): List<FieldProblem> {
        val p = Problems()
        p.nonNegative(reactionTicks.toLong(), "reactionTicks")
        p.nonNegative(reactionJitterTicks.toLong(), "reactionJitterTicks")
        p.positive(decisionIntervalTicks.toLong(), "decisionIntervalTicks")
        p.positive(lookaheadTicks.toLong(), "lookaheadTicks")
        p.check(predictedResponses in 1..MAX_RESPONSES, "predictedResponses") { "must be between 1 and $MAX_RESPONSES" }
        listOf("riskPct" to riskPct, "leadRiskPct" to leadRiskPct, "tiltRiskPct" to tiltRiskPct, "energyPenaltyPct" to energyPenaltyPct)
            .forEach { (field, value) -> p.nonNegative(value.toLong(), field) }
        p.positive(idleAfterTicks.toLong(), "idleAfterTicks")
        p.nonNegative(spacingValue.toLong(), "spacingValue")
        p.nonNegative(attackCooldownTicks.toLong(), "attackCooldownTicks")
        p.nonNegative(specialCooldownTicks.toLong(), "specialCooldownTicks")
        p.nonNegative(specialReserveAttacks.toLong(), "specialReserveAttacks")
        p.positive(preferredGap.toLong(), "preferredGap")
        p.nonNegative(approachSlack.toLong(), "approachSlack")
        listOf(
            "defendChancePct" to defendChancePct,
            "punishChancePct" to punishChancePct,
            "antiAirChancePct" to antiAirChancePct,
            "lowHealthPct" to lowHealthPct,
            "mistakeChancePct" to mistakeChancePct,
            "repeatPenaltyPct" to repeatPenaltyPct,
            "attackPowerPct" to attackPowerPct,
        ).forEach { (field, value) -> p.check(value in 0..MAX_CHANCE_PCT, field) { "must be between 0 and 100" } }
        return p.all
    }
}

private const val MAX_CHANCE_PCT = 100

// The habit model has seven habits.
private const val MAX_RESPONSES = 7
