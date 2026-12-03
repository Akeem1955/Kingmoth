package com.kingmoth.core.combat

import com.kingmoth.core.config.ActionDef
import com.kingmoth.core.config.CombatTable
import com.kingmoth.core.config.FighterDef
import com.kingmoth.core.config.HitLevel
import com.kingmoth.core.config.SpecialEffect

/** The attacks a Fighter has: the combat table's, with a roster Fighter's special in place of the combo. */
internal class MoveTable(
    private val table: CombatTable,
    private val fighters: Map<String, FighterDef>,
) {
    /** The frame data of [kind] for [fighter]. */
    fun def(
        fighter: FighterState,
        kind: AttackKind,
    ): ActionDef = special(fighter, kind)?.action ?: kind.def(table)

    /** Where [kind] lands when [fighter] performs it. */
    fun hitLevel(
        fighter: FighterState,
        kind: AttackKind,
    ): HitLevel =
        special(fighter, kind)?.hitLevel ?: when (kind) {
            AttackKind.PUNCH -> table.hitLevels.punch
            AttackKind.KICK -> table.hitLevels.kick
            AttackKind.COMBO -> table.hitLevels.combo
        }

    /** The effect of the special [fighter] is performing right now, if any. */
    fun activeEffect(fighter: FighterState): SpecialEffect? {
        val phase = fighter.action ?: return null
        return special(fighter, phase.kind)?.effect
    }

    /** True while [fighter]'s current attack is still in its startup. */
    fun inStartup(fighter: FighterState): Boolean {
        val phase = fighter.action ?: return false
        return phase.elapsed < def(fighter, phase.kind).startupTicks
    }

    /** True while [fighter]'s current attack is past its active ticks, in recovery. */
    fun inRecovery(fighter: FighterState): Boolean {
        val phase = fighter.action ?: return false
        val def = def(fighter, phase.kind)
        return phase.elapsed >= def.startupTicks + def.activeTicks
    }

    /** True on the first active tick of [fighter]'s current attack. */
    fun firstActiveTick(fighter: FighterState): Boolean {
        val phase = fighter.action ?: return false
        return phase.elapsed == def(fighter, phase.kind).startupTicks
    }

    private fun special(
        fighter: FighterState,
        kind: AttackKind,
    ) = if (kind == AttackKind.COMBO) fighter.fighterId?.let { fighters.getValue(it).special } else null
}
