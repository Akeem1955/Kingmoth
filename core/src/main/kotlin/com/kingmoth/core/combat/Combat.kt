package com.kingmoth.core.combat

import com.kingmoth.core.config.ActionDef
import com.kingmoth.core.config.CombatTable
import com.kingmoth.core.config.DashDef

/** The two sides of a Match. */
public enum class Side {
    A,
    B,
    ;

    /** The other side. */
    public val opponent: Side get() = if (this == A) B else A
}

/** A horizontal direction. */
public enum class Dir(
    public val sign: Int,
) {
    LEFT(-1),
    RIGHT(1),
}

/** The attacks a Fighter can perform. */
public enum class AttackKind {
    PUNCH,
    KICK,
    COMBO,
    ;

    /** This attack's frame data and cost in [table]. */
    public fun def(table: CombatTable): ActionDef =
        when (this) {
            PUNCH -> table.punch
            KICK -> table.kick
            COMBO -> table.combo
        }
}

/** One player input for one tick. Touch, keypad and keyboard all map to this type. */
public sealed interface Action {
    /** Move one step in [dir]. Held moves arrive once per tick. */
    public data class Move(
        val dir: Dir,
    ) : Action

    /** Start an attack. */
    public data class Attack(
        val kind: AttackKind,
    ) : Action

    /**
     * Raise the block, once, for the block's energy cost. Works on the floor, in the air, while crouching, during a
     * dash (ending it) and in an attack's recovery (cancelling it), but not while an attack winds up or hits.
     */
    public data object BlockStart : Action

    /** Lower the block. */
    public data object BlockEnd : Action

    /** Jump. Only a Fighter standing on the floor and not attacking or blocking can jump. */
    public data object Jump : Action

    /** Crouch, ducking high attacks. Held until [CrouchEnd]. */
    public data object CrouchStart : Action

    /** Stand up from a crouch. */
    public data object CrouchEnd : Action

    /**
     * Dash in [dir], toward or away from the opponent, over the combat table's dash distance and duration. Costs
     * energy once. Only a grounded Fighter that is not attacking, blocking, crouching or already dashing can dash.
     */
    public data class Dash(
        val dir: Dir,
    ) : Action
}

/** An attack in progress. [elapsed] counts ticks since the attack started. */
public data class ActionPhase(
    val kind: AttackKind,
    val elapsed: Int,
    val connected: Boolean,
)

/** A dash in progress in [dir]. [elapsed] counts ticks since the dash started. */
public data class DashPhase(
    val dir: Dir,
    val elapsed: Int,
)

/** How a Match ended. */
public sealed interface MatchOutcome {
    /** The Fighter on [side] won the Match. */
    public data class Won(
        val side: Side,
    ) : MatchOutcome

    /** Neither Fighter won: a stuck sudden death in which health was equal and no hit decided it. */
    public data object Draw : MatchOutcome
}

/** The dash path: how far a dash moves on each of its ticks. */
public object DashArc {
    /**
     * The distance a dash moves on its tick [i], counted from 0. The steps over ticks 0 until
     * [DashDef.durationTicks] add up to exactly [DashDef.distance], spread as evenly as whole pixels allow.
     */
    public fun step(
        i: Int,
        dash: DashDef,
    ): Int = dash.distance * (i + 1) / dash.durationTicks - dash.distance * i / dash.durationTicks
}

/** What happened during a tick, for the HUD, sounds and the network. */
public sealed interface CombatEvent {
    /** An action was refused because energy was below its cost. The HUD shows the insufficient-energy indicator. */
    public data class InsufficientEnergy(
        val side: Side,
    ) : CombatEvent

    /** An attack started and its cost was deducted. */
    public data class AttackStarted(
        val side: Side,
        val kind: AttackKind,
    ) : CombatEvent

    /** An attack hit. [damage] is the health actually removed. */
    public data class Hit(
        val attacker: Side,
        val damage: Int,
        val blocked: Boolean,
    ) : CombatEvent

    /** An attack was absorbed by the target's counter special and dealt no damage. */
    public data class Absorbed(
        val attacker: Side,
    ) : CombatEvent

    /** A heal special restored [health] to [side]. */
    public data class Healed(
        val side: Side,
        val health: Int,
    ) : CombatEvent

    /** A dash in [dir] started and its cost was deducted. */
    public data class DashStarted(
        val side: Side,
        val dir: Dir,
    ) : CombatEvent

    /**
     * A round ended. [winner] is null when nobody won it: sudden death follows, or, when a [MatchEnded] with
     * [MatchOutcome.Draw] follows in the same tick, the Match is a draw.
     */
    public data class RoundEnded(
        val winner: Side?,
    ) : CombatEvent

    /** The Match ended. */
    public data class MatchEnded(
        val result: MatchResult,
    ) : CombatEvent
}

/** The damage rules shared by Matches and Stages. */
public object Damage {
    private const val PERCENT = 100

    /**
     * The health removed by a hit of [baseDamage] on a target with [armor]: block reduction first when [blocking],
     * then armor, and never less than 1.
     */
    public fun dealt(
        baseDamage: Int,
        armor: Int,
        blocking: Boolean,
        blockReductionPct: Int,
    ): Int {
        val reduced = if (blocking) ceilDiv(baseDamage * (PERCENT - blockReductionPct), PERCENT) else baseDamage
        return maxOf(1, reduced - armor)
    }

    private fun ceilDiv(
        a: Int,
        b: Int,
    ): Int = -Math.floorDiv(-a, b)
}
