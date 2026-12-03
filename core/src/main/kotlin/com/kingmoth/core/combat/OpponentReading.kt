package com.kingmoth.core.combat

import com.kingmoth.core.config.ActionDef
import com.kingmoth.core.config.CombatTable
import com.kingmoth.core.config.HitLevel
import com.kingmoth.core.config.OpponentConfig

/** What the computer can read from the Match state: threats, openings and which of its attacks would land. */
internal class OpponentReading(
    private val table: CombatTable,
    private val moves: MoveTable,
    private val config: OpponentConfig,
) {
    /** True when the player's attack has been seen for this attack's reaction time and can still hit. */
    fun threatens(
        s: Situation,
        phase: ActionPhase,
    ): Boolean {
        val def = moves.def(s.them, phase.kind)
        val seen = phase.elapsed >= s.reaction
        val pending = phase.elapsed < def.startupTicks + def.activeTicks && !phase.connected
        // A special may carry the attacker forward, so it threatens from further away.
        val margin = if (phase.kind == AttackKind.COMBO) table.dash.distance else table.moveSpeedPerTick
        return seen && pending && s.gap <= def.reach + margin
    }

    /** True while [f]'s own attack winds up or hits: it cannot defend until it recovers. */
    fun committed(f: FighterState): Boolean = f.action != null && !moves.inRecovery(f)

    /** True when [f] can start an attack, a jump or a dash. */
    fun free(f: FighterState): Boolean = f.action == null && f.airTick == null && f.dash == null

    fun canDash(f: FighterState): Boolean =
        free(f) && !f.blocking && !f.crouching && affordable(f, table.dash.energyCost)

    /** True when a dash in [dir] has room before the Arena edge. */
    fun room(
        f: FighterState,
        dir: Dir,
    ): Boolean = (f.x + dir.sign * table.dash.distance) in 0..table.arenaWidth


    /** True when [f] can pay [cost] and still afford [OpponentConfig.specialReserveAttacks] punches. */
    fun keepsReserve(
        f: FighterState,
        cost: Int,
    ): Boolean = affordable(f, cost + table.punch.energyCost * config.specialReserveAttacks)

    /** True when [kind] reaches, is affordable (with the reserve for a special when [reserve]) and would land. */
    fun usable(
        s: Situation,
        kind: AttackKind,
        reserve: Boolean,
    ): Boolean {
        val def = moves.def(s.me, kind)
        val paid = if (reserve && kind == AttackKind.COMBO) keepsReserve(s.me, def.energyCost) else affordable(s.me, def.energyCost)
        return def.reach >= s.gap && paid && lands(s, kind)
    }

    /** The highest-damage attack that is usable without a reserve and passes [fits], or null. */
    fun strongest(
        s: Situation,
        fits: (AttackKind, ActionDef) -> Boolean,
    ): AttackKind? =
        AttackKind.entries
            .filter { usable(s, it, reserve = false) && fits(it, moves.def(s.me, it)) }
            .maxByOrNull { moves.def(s.me, it).damage }

    /** True when [kind] would hit the player's current stance: a high hit misses a crouch, a low hit a jump. */
    private fun lands(
        s: Situation,
        kind: AttackKind,
    ): Boolean {
        val level = moves.hitLevel(s.me, kind)
        val height = s.them.height(table)
        val dodged =
            (level == HitLevel.HIGH && s.them.crouching) ||
                (level == HitLevel.LOW && height > 0) ||
                height > table.airHitMaxHeight
        return !dodged
    }

    // The engine refuses every action at 0 energy, even one priced at 0.
    private fun affordable(
        f: FighterState,
        cost: Int,
    ): Boolean = f.energy > 0 && f.energy >= cost
}

/** A roll that succeeds [pct] percent of the time, and the advanced generator. */
internal fun roll(
    pct: Int,
    rng: SplitMix64,
): Pair<Boolean, SplitMix64> {
    val (value, next) = rng.nextInt(ROLL_RANGE)
    return (value < pct) to next
}

private const val ROLL_RANGE = 100
