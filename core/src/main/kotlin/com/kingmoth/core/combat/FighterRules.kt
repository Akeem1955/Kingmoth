package com.kingmoth.core.combat

import com.kingmoth.core.config.CombatTable

/**
 * Energy gating and attack timing for one Fighter, shared by Matches and Stages. Energy only ever goes down:
 * nothing here adds to it.
 */
internal class FighterRules(
    private val table: CombatTable,
) {
    /** Applies attack and block inputs. Movement is resolved separately. */
    fun applyInputs(
        fighter: FighterState,
        inputs: List<Action>,
        side: Side,
        events: MutableList<CombatEvent>,
    ): FighterState {
        var f = fighter.copy(indicatorTicks = (fighter.indicatorTicks - 1).coerceAtLeast(0))
        inputs.forEach { action ->
            f =
                when (action) {
                    is Action.Move -> f
                    is Action.Attack -> startAttack(f, action.kind, side, events)
                    Action.BlockStart -> startBlock(f, side, events)
                    Action.BlockEnd -> f.copy(blocking = false)
                }
        }
        return f
    }

    /** The base damage dealt this tick, or null when the attack does not connect now. */
    fun hitThisTick(
        attacker: FighterState,
        defenderX: Int,
    ): Int? {
        val phase = attacker.action ?: return null
        val def = phase.kind.def(table)
        val active = phase.elapsed >= def.startupTicks && phase.elapsed < def.startupTicks + def.activeTicks
        val inReach = kotlin.math.abs(defenderX - attacker.x) <= def.reach
        val facingTarget = (defenderX - attacker.x) * attacker.facing.sign >= 0
        val canHit = active && !phase.connected
        return if (canHit && inReach && facingTarget) def.damage + attacker.attack else null
    }

    /** Advances an attack by one tick and clears it when its recovery is over. */
    fun advanceAction(fighter: FighterState): FighterState {
        val phase = fighter.action ?: return fighter
        val def = phase.kind.def(table)
        val next = phase.elapsed + 1
        val total = def.startupTicks + def.activeTicks + def.recoveryTicks
        return fighter.copy(action = if (next >= total) null else phase.copy(elapsed = next))
    }

    private fun startAttack(
        fighter: FighterState,
        kind: AttackKind,
        side: Side,
        events: MutableList<CombatEvent>,
    ): FighterState {
        if (fighter.action != null || fighter.blocking) return fighter
        val cost = kind.def(table).energyCost
        // At zero energy every attack is refused, even one the table prices at 0.
        return if (fighter.energy < cost || fighter.energy == 0) {
            events += CombatEvent.InsufficientEnergy(side)
            fighter.copy(indicatorTicks = table.insufficientEnergyIndicatorTicks)
        } else {
            events += CombatEvent.AttackStarted(side, kind)
            fighter.copy(energy = fighter.energy - cost, action = ActionPhase(kind, 0, connected = false))
        }
    }

    private fun startBlock(
        fighter: FighterState,
        side: Side,
        events: MutableList<CombatEvent>,
    ): FighterState {
        if (fighter.blocking || fighter.action != null) return fighter
        val cost = table.block.energyCost
        return if (fighter.energy < cost || fighter.energy == 0) {
            events += CombatEvent.InsufficientEnergy(side)
            fighter.copy(indicatorTicks = table.insufficientEnergyIndicatorTicks)
        } else {
            fighter.copy(energy = fighter.energy - cost, blocking = true)
        }
    }
}
