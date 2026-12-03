package com.kingmoth.core.config

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** Frame data and cost of one combat action, in 30 Hz ticks. */
@Serializable
public data class ActionDef(
    val energyCost: Int,
    val damage: Int,
    val reach: Int,
    val startupTicks: Int,
    val activeTicks: Int,
    val recoveryTicks: Int,
)

/** Where an attack lands. A crouching target ducks [HIGH] attacks, and a jumping target clears [LOW] ones. */
@Serializable
public enum class HitLevel {
    @SerialName("high")
    HIGH,

    @SerialName("mid")
    MID,

    @SerialName("low")
    LOW,
}

/** The hit level of each basic attack. */
@Serializable
public data class AttackHitLevels(
    val punch: HitLevel,
    val kick: HitLevel,
    val combo: HitLevel,
)

/**
 * The jump arc: how long a Fighter stays in the air and how high it rises, in ticks and Arena pixels. A diagonal
 * jump (a jump pressed while a move is held) travels [sidewaysPxPerTick] along the floor on every tick in the air
 * and passes over the opponent, so it can land behind them.
 */
@Serializable
public data class JumpDef(
    val airTicks: Int,
    val height: Int,
    val sidewaysPxPerTick: Int,
)

/**
 * The general dash of Versus_Style Matches, in either direction. A dash covers [distance] Arena pixels over
 * [durationTicks] ticks and costs [energyCost] once when it starts. Two presses of the same move control at most
 * [doubleTapWindowTicks] ticks apart request it.
 */
@Serializable
public data class DashDef(
    val distance: Int,
    val durationTicks: Int,
    val energyCost: Int,
    val doubleTapWindowTicks: Int,
)

/** The combat table (`combat.json`) shared by Matches and Stages. */
@Serializable
public data class CombatTable(
    val version: Int,
    val ticksPerSecond: Int,
    val arenaWidth: Int,
    val fighterWidth: Int,
    val moveSpeedPerTick: Int,
    /** How far a crouching Fighter shuffles per tick while a move is held. 0 means a crouch cannot move. */
    val crouchWalkSpeedPerTick: Int,
    val blockReductionPct: Int,
    /** How much a block cuts a special (the combo slot), which is meant to break through a guard. */
    val specialBlockReductionPct: Int,
    val punch: ActionDef,
    val kick: ActionDef,
    val combo: ActionDef,
    val block: ActionDef,
    val roundSeconds: Int,
    val roundsToWin: Int,
    val startGap: Int,
    val insufficientEnergyIndicatorTicks: Int,
    val jump: JumpDef,
    val hitLevels: AttackHitLevels,
    val airHitMaxHeight: Int,
    val roundBreakTicks: Int,
    val inputBufferTicks: Int,
    val dash: DashDef,
) {
    /** Every attack action, by name, for validation and lookups. */
    public val attacks: Map<String, ActionDef> get() = mapOf("punch" to punch, "kick" to kick, "combo" to combo)

    /**
     * The most rounds a Match can have without sudden death: 2 × [roundsToWin] − 1. Each Fighter's Energy_Pool is
     * split into this many round shares.
     */
    public val regularRounds: Int get() = 2 * roundsToWin - 1

    /** Returns every rule this table breaks. */
    public fun problems(): List<FieldProblem> {
        val p = Problems()
        p.positive(ticksPerSecond.toLong(), "ticksPerSecond")
        p.positive(arenaWidth.toLong(), "arenaWidth")
        p.positive(fighterWidth.toLong(), "fighterWidth")
        p.check(startGap in 0..arenaWidth, "startGap") { "must be between 0 and arenaWidth" }
        p.positive(moveSpeedPerTick.toLong(), "moveSpeedPerTick")
        p.check(crouchWalkSpeedPerTick in 0..moveSpeedPerTick, "crouchWalkSpeedPerTick") {
            "must be between 0 and moveSpeedPerTick"
        }
        p.check(blockReductionPct in 0..MAX_PCT, "blockReductionPct") { "must be between 0 and 100" }
        p.check(specialBlockReductionPct in 0..MAX_PCT, "specialBlockReductionPct") { "must be between 0 and 100" }
        p.positive(roundSeconds.toLong(), "roundSeconds")
        p.positive(roundsToWin.toLong(), "roundsToWin")
        p.nonNegative(insufficientEnergyIndicatorTicks.toLong(), "insufficientEnergyIndicatorTicks")
        (attacks + ("block" to block)).forEach { (name, action) ->
            p.nonNegative(action.energyCost.toLong(), "$name.energyCost")
            p.nonNegative(action.damage.toLong(), "$name.damage")
            p.nonNegative(action.reach.toLong(), "$name.reach")
            p.nonNegative(action.startupTicks.toLong(), "$name.startupTicks")
            p.positive(action.activeTicks.toLong(), "$name.activeTicks")
            p.nonNegative(action.recoveryTicks.toLong(), "$name.recoveryTicks")
        }
        attacks.forEach { (name, action) -> p.positive(action.damage.toLong(), "$name.damage") }
        p.positive(jump.airTicks.toLong(), "jump.airTicks")
        p.positive(jump.height.toLong(), "jump.height")
        p.nonNegative(jump.sidewaysPxPerTick.toLong(), "jump.sidewaysPxPerTick")
        p.check(airHitMaxHeight in 0..jump.height, "airHitMaxHeight") { "must be between 0 and jump.height" }
        p.nonNegative(roundBreakTicks.toLong(), "roundBreakTicks")
        p.nonNegative(inputBufferTicks.toLong(), "inputBufferTicks")
        dashProblems(p)
        return p.all
    }

    private fun dashProblems(p: Problems) {
        p.positive(dash.distance.toLong(), "dash.distance")
        p.check(dash.distance in 1..arenaWidth, "dash.distance") { "must be between 1 and arenaWidth" }
        p.check(dash.distance > moveSpeedPerTick * dash.durationTicks, "dash.distance") {
            "must be greater than moveSpeedPerTick × dash.durationTicks, so a dash is faster than walking"
        }
        p.positive(dash.durationTicks.toLong(), "dash.durationTicks")
        p.nonNegative(dash.energyCost.toLong(), "dash.energyCost")
        p.positive(dash.doubleTapWindowTicks.toLong(), "dash.doubleTapWindowTicks")
    }
}

private const val MAX_PCT = 100
