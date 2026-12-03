package com.kingmoth.core.combat

import com.kingmoth.core.config.CombatTable
import com.kingmoth.core.config.HitLevel
import com.kingmoth.core.config.SpecialEffect

/**
 * Energy gating, attack timing, jumping and crouching for one Fighter, shared by Matches and Stages. Energy only
 * ever goes down: nothing here adds to it.
 */
internal class FighterRules(
    private val table: CombatTable,
    val moves: MoveTable = MoveTable(table, emptyMap()),
) {
    /** The dash rules this Fighter's dash presses go through. */
    val dashes: DashRules = DashRules(table)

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
        // A jump that starts while a move is held is a diagonal jump in that direction.
        if (fighter.airTick == null && f.airTick != null) {
            f = f.copy(jumpDir = inputs.filterIsInstance<Action.Move>().lastOrNull()?.dir)
        }
        val buffered = f.bufferedAttack
        val free = f.action == null && f.airTick == null && !f.blocking && f.dash == null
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
    ): FighterState =
        when (action) {
            is Action.Move -> f
            is Action.Dash -> dashes.startDash(f, action.dir, side, events)
            is Action.Attack -> attackOrBuffer(f, action.kind, side, events)
            Action.BlockStart -> startBlock(f, side, events)
            Action.BlockEnd -> f.copy(blocking = false)
            Action.Jump -> jumped(f)
            Action.CrouchStart -> crouched(f)
            Action.CrouchEnd -> f.copy(crouching = false)
        }

    /**
     * True when [f] can afford at least one of its attacks, with a roster Fighter's special in place of the combo.
     * At zero energy nothing is affordable, even an attack priced at 0.
     */
    fun canAffordAnyAttack(f: FighterState): Boolean =
        f.energy > 0 && AttackKind.entries.any { f.energy >= moves.def(f, it).energyCost }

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
        val busy = f.action != null || f.airTick != null || f.dash != null
        return if (busy && !f.blocking) {
            f.copy(bufferedAttack = kind, bufferTicks = table.inputBufferTicks)
        } else {
            startAttack(f, kind, side, events)
        }
    }

    /**
     * The base damage [attacker] deals to [defender] this tick, or null when the attack does not connect now. A
     * projectile special never hits up close: its shot does the damage when it arrives ([Projectiles]).
     */
    fun hitThisTick(
        attacker: FighterState,
        defender: FighterState,
    ): Int? {
        val phase = attacker.action ?: return null
        if (moves.activeEffect(attacker) is SpecialEffect.Projectile) return null
        val level = moves.hitLevel(attacker, phase.kind)
        return if (dodges(level, defender)) null else hitThisTick(attacker, defender.x)
    }

    /** True when [defender]'s stance makes an attack at [level] miss: crouching under high, airborne over low. */
    fun dodges(
        level: HitLevel,
        defender: FighterState,
    ): Boolean {
        val height = defender.height(table)
        return (level == HitLevel.HIGH && defender.crouching) ||
            (level == HitLevel.LOW && height > 0) ||
            height > table.airHitMaxHeight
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
        val landed = next >= table.jump.airTicks
        return fighter.copy(
            airTick = if (landed) null else next,
            jumpDir = if (landed) null else fighter.jumpDir,
        )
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
        // A block can start in the air, while crouching, during a dash (which it ends) and in an attack's recovery
        // (which it cancels). Only an attack still winding up or hitting is committed and cannot be blocked out of.
        val committed = fighter.action != null && !moves.inRecovery(fighter)
        if (fighter.blocking || committed) return fighter
        val cost = table.block.energyCost
        // Unlike attacks, a block the table prices at 0 is free even at 0 energy, so a drained Fighter can defend.
        return if (fighter.energy < cost) {
            events += CombatEvent.InsufficientEnergy(side)
            fighter.copy(indicatorTicks = table.insufficientEnergyIndicatorTicks)
        } else {
            fighter.copy(energy = fighter.energy - cost, blocking = true, action = null, dash = null)
        }
    }
}

/** [f] after a jump press. Only a Fighter on the floor that is not attacking, blocking or dashing jumps. */
private fun jumped(f: FighterState): FighterState {
    val canJump = f.airTick == null && f.action == null && !f.blocking && f.dash == null
    return if (canJump) f.copy(airTick = 0, crouching = false) else f
}

/** [f] after a crouch press. Only a Fighter on the floor that is not attacking or dashing crouches. */
private fun crouched(f: FighterState): FighterState {
    // A held crouch repeats every tick, so a crouch ignored during a dash takes effect when the dash ends.
    val canCrouch = f.airTick == null && f.action == null && f.dash == null
    return if (canCrouch) f.copy(crouching = true) else f
}
