package com.kingmoth.core.combat

import com.kingmoth.core.config.SpecialEffect

/** What a roster Fighter's special does beyond its hit: dash, counter, armor and heal. */
internal class SpecialMoves(
    private val moves: MoveTable,
) {
    /** The dash distance this tick when [fighter] is in the startup of a dash special, otherwise null. */
    fun dashStep(fighter: FighterState): Int? {
        val dash = moves.activeEffect(fighter) as? SpecialEffect.Dash
        return dash?.pxPerTick?.takeIf { moves.inStartup(fighter) }
    }

    /** True while [defender] is in the startup of a counter special, which absorbs the hit. */
    fun absorbs(defender: FighterState): Boolean =
        moves.activeEffect(defender) == SpecialEffect.Counter && moves.inStartup(defender)

    /** [dealt] after any armor special [defender] is performing, never below 1. */
    fun afterArmor(
        defender: FighterState,
        dealt: Int,
    ): Int {
        val armor = moves.activeEffect(defender) as? SpecialEffect.Armor ?: return dealt
        return maxOf(1, -Math.floorDiv(-dealt * armor.damageTakenPct, PERCENT))
    }

    /** A heal special restores health on its first active tick, never above the health the round started with. */
    fun heal(
        state: MatchState,
        events: MutableList<CombatEvent>,
    ): MatchState {
        var s = state
        Side.entries.forEach { side ->
            val f = s.fighter(side)
            val heal = moves.activeEffect(f) as? SpecialEffect.Heal
            if (heal != null && moves.firstActiveTick(f)) {
                val cap = if (side == Side.A) s.roundStartHealthA else s.roundStartHealthB
                val healed = minOf(cap, f.health + heal.health)
                if (healed > f.health) {
                    events += CombatEvent.Healed(side, healed - f.health)
                    s = s.withFighter(side, f.copy(health = healed))
                }
            }
        }
        return s
    }

    private companion object {
        const val PERCENT = 100
    }
}
