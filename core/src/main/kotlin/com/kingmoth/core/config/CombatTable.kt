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

/** The jump arc: how long a Fighter stays in the air and how high it rises, in ticks and Arena pixels. */
@Serializable
public data class JumpDef(
    val airTicks: Int,
    val height: Int,
)

/** The combat table (`combat.json`) shared by Matches and Stages. */
@Serializable
public data class CombatTable(
    val version: Int,
    val ticksPerSecond: Int,
    val arenaWidth: Int,
    val fighterWidth: Int,
    val moveSpeedPerTick: Int,
    val blockReductionPct: Int,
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
) {
    /** Every attack action, by name, for validation and lookups. */
    public val attacks: Map<String, ActionDef> get() = mapOf("punch" to punch, "kick" to kick, "combo" to combo)

    /** Returns every rule this table breaks. */
    public fun problems(): List<FieldProblem> {
        val p = Problems()
        p.positive(ticksPerSecond.toLong(), "ticksPerSecond")
        p.positive(arenaWidth.toLong(), "arenaWidth")
        p.positive(fighterWidth.toLong(), "fighterWidth")
        p.check(startGap in 0..arenaWidth, "startGap") { "must be between 0 and arenaWidth" }
        p.positive(moveSpeedPerTick.toLong(), "moveSpeedPerTick")
        p.check(blockReductionPct in 0..MAX_PCT, "blockReductionPct") { "must be between 0 and 100" }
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
        p.check(airHitMaxHeight in 0..jump.height, "airHitMaxHeight") { "must be between 0 and jump.height" }
        p.nonNegative(roundBreakTicks.toLong(), "roundBreakTicks")
        p.nonNegative(inputBufferTicks.toLong(), "inputBufferTicks")
        return p.all
    }
}

private const val MAX_PCT = 100
