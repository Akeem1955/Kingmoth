package com.kingmoth.core.combat

import com.kingmoth.core.config.CombatTable
import com.kingmoth.core.config.HitLevel

/**
 * Energy gating, attack timing, jumping and crouching for one Fighter, shared by Matches and Stages. Energy only
 * ever goes down: nothing here adds to it.
 */
internal class FighterRules(
    private val table: CombatTable,
    val moves: MoveTable = MoveTable(table, emptyMap()),
) {
    /** Applies attack, block, jump and crouch inputs. Movement is resolved separately. */
    fun applyInputs(
        fighter: FighterState,
        inputs: List<Action>,
        side: Side,
        events: MutableList<CombatEvent>,
    ): FighterState {
        val bufferLeft = (fighter.bufferTicks - 1).coerceAtLeast(0)
        var f =
            fighter.copy(
                indicatorTicks = (fighter.indicatorTicks - 1).coerceAtLeast(0),
                bufferTicks = bufferLeft,
                bufferedAttack = fighter.bufferedAttack.takeIf { bufferLeft > 0 },
            )
        inputs.forEach { action -> f = applyOne(f, action, side, events) }
        val buffered = f.bufferedAttack
        val free = f.action == null && f.airTick == null && !f.blocking
        return if (buffered != null && free) {
            startAttack(f.copy(bufferedAttack = null, bufferTicks = 0), buffered, side, events)
        } else {
            f
        }
    }

    private fun applyOne(
        f: FighterState,
        action: Action,
        side: Side,
        events: MutableList<CombatEvent>,
    ): FighterState {
        val grounded = f.airTick == null
        return when (action) {
            is Action.Move -> f
            is Action.Attack -> attackOrBuffer(f, action.kind, side, events)
            Action.BlockStart -> startBlock(f, side, events)
            Action.BlockEnd -> f.copy(blocking = false)
            Action.Jump ->
                if (grounded &&
                    f.action == null &&
                    !f.blocking
                ) {
                    f.copy(airTick = 0, crouching = false)
                } else {
                    f
                }
            Action.CrouchStart -> if (grounded && f.action == null) f.copy(crouching = true) else f
            Action.CrouchEnd -> f.copy(crouching = false)
        }
    }

    /**
     * Starts [kind] now, or, while the Fighter is still finishing an attack or in the air, remembers it for
     * [CombatTable.inputBufferTicks] so a press made a moment early is not lost.
     */
    private fun attackOrBuffer(
        f: FighterState,
        kind: AttackKind,
        side: Side,
        events: MutableList<CombatEvent>,
    ): FighterState {
        val busy = f.action != null || f.airTick != null
        return if (busy && !f.blocking) {
            f.copy(bufferedAttack = kind, bufferTicks = table.inputBufferTicks)
        } else {
            startAttack(f, kind, side, events)
        }
    }

    /** The base damage [attacker] deals to [defender] this tick, or null when the attack does not connect now. */
    fun hitThisTick(
        attacker: FighterState,
        defender: FighterState,
    ): Int? {
        val phase = attacker.action ?: return null
        val level = moves.hitLevel(attacker, phase.kind)
        val height = defender.height(table)
        val dodged =
            (level == HitLevel.HIGH && defender.crouching) ||
                (level == HitLevel.LOW && height > 0) ||
                height > table.airHitMaxHeight
        return if (dodged) null else hitThisTick(attacker, defender.x)
    }

    /** The base damage dealt to a grounded, standing target at [defenderX], or null when nothing connects now. */
    fun hitThisTick(
        attacker: FighterState,
        defenderX: Int,
    ): Int? {
        val phase = attacker.action ?: return null
        val def = moves.def(attacker, phase.kind)
        val active = phase.elapsed >= def.startupTicks && phase.elapsed < def.startupTicks + def.activeTicks
        val inReach = kotlin.math.abs(defenderX - attacker.x) <= def.reach
        val facingTarget = (defenderX - attacker.x) * attacker.facing.sign >= 0
        val canHit = active && !phase.connected
        return if (canHit && inReach && facingTarget) def.damage + attacker.attack else null
    }

    /** Advances an attack by one tick and clears it when its recovery is over. */
    fun advanceAction(fighter: FighterState): FighterState {
        val phase = fighter.action ?: return fighter
        val def = moves.def(fighter, phase.kind)
        val next = phase.elapsed + 1
        val total = def.startupTicks + def.activeTicks + def.recoveryTicks
        return fighter.copy(action = if (next >= total) null else phase.copy(elapsed = next))
    }

    /** Advances a jump by one tick and lands the Fighter when the arc is over. */
    fun advanceJump(fighter: FighterState): FighterState {
        val air = fighter.airTick ?: return fighter
        val next = air + 1
        return fighter.copy(airTick = if (next >= table.jump.airTicks) null else next)
    }

    private fun startAttack(
        fighter: FighterState,
        kind: AttackKind,
        side: Side,
        events: MutableList<CombatEvent>,
    ): FighterState {
        // There is no air attack: a press in the air waits in the buffer instead, so it costs nothing until landing.
        if (fighter.action != null || fighter.blocking || fighter.airTick != null) return fighter
        val cost = moves.def(fighter, kind).energyCost
        // At zero energy every attack is refused, even one the table prices at 0.
        return if (fighter.energy < cost || fighter.energy == 0) {
            events += CombatEvent.InsufficientEnergy(side)
            fighter.copy(indicatorTicks = table.insufficientEnergyIndicatorTicks)
        } else {
            events += CombatEvent.AttackStarted(side, kind)
            fighter.copy(
                energy = fighter.energy - cost,
                action = ActionPhase(kind, 0, connected = false),
                crouching = false,
            )
        }
    }

    private fun startBlock(
        fighter: FighterState,
        side: Side,
        events: MutableList<CombatEvent>,
    ): FighterState {
        if (fighter.blocking || fighter.action != null || fighter.airTick != null) return fighter
        val cost = table.block.energyCost
        return if (fighter.energy < cost || fighter.energy == 0) {
            events += CombatEvent.InsufficientEnergy(side)
            fighter.copy(indicatorTicks = table.insufficientEnergyIndicatorTicks)
        } else {
            fighter.copy(energy = fighter.energy - cost, blocking = true, crouching = false)
        }
    }
}
