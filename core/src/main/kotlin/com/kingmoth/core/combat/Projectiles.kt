package com.kingmoth.core.combat

import com.kingmoth.core.config.CombatTable
import com.kingmoth.core.config.SpecialEffect

/**
 * A projectile in flight: its center [x] on the Arena floor, the [dir] it flies in, how far it has [travelled]
 * and its speed in [pxPerTick]. It belongs to the Fighter whose special launched it.
 */
public data class ProjectileState(
    val x: Int,
    val dir: Dir,
    val travelled: Int,
    val pxPerTick: Int,
)

/**
 * Projectile specials: the shot leaves on the special's first active tick, flies at its own speed, and hits the
 * opponent only when it reaches them. A stance that dodges its hit level lets it fly past; a hit, an absorbing
 * counter or the end of the special's reach removes it.
 */
internal class Projectiles(
    private val table: CombatTable,
    private val moves: MoveTable,
    private val rules: FighterRules,
    private val specials: SpecialMoves,
) {
    /** Launches the shot of every Fighter whose projectile special turns active this tick. */
    fun launch(state: MatchState): MatchState {
        var s = state
        Side.entries.forEach { side ->
            val f = s.fighter(side)
            val effect = moves.activeEffect(f)
            if (effect is SpecialEffect.Projectile && moves.firstActiveTick(f)) {
                val shot = ProjectileState(f.x + f.facing.sign * table.fighterWidth / 2, f.facing, 0, effect.pxPerTick)
                s = s.withFighter(side, f.copy(projectile = shot))
            }
        }
        return s
    }

    /** Moves every shot one tick and resolves the ones that reach their target. */
    fun fly(
        state: MatchState,
        events: MutableList<CombatEvent>,
    ): MatchState {
        var s = state
        Side.entries.forEach { side -> s = flyOne(s, side, events) }
        return s
    }

    private fun flyOne(
        state: MatchState,
        side: Side,
        events: MutableList<CombatEvent>,
    ): MatchState {
        val owner = state.fighter(side)
        val shot = owner.projectile ?: return state
        val target = state.fighter(side.opponent)
        val next = shot.copy(x = shot.x + shot.dir.sign * shot.pxPerTick, travelled = shot.travelled + shot.pxPerTick)
        val reach = moves.def(owner, AttackKind.COMBO).reach
        // The shot reaches the target when its path this tick overlaps the target's body, so a point-blank shot
        // hits on its first tick and a fast one cannot skip over a Fighter between two ticks.
        val half = table.fighterWidth / 2
        val reaches = maxOf(shot.x, next.x) >= target.x - half && minOf(shot.x, next.x) <= target.x + half
        val connects = reaches && !rules.dodges(moves.hitLevel(owner, AttackKind.COMBO), target)
        return when {
            connects -> hit(state, side, owner, target, events)
            next.travelled >= reach || next.x !in 0..table.arenaWidth -> state.withFighter(side, owner.copy(projectile = null))
            else -> state.withFighter(side, owner.copy(projectile = next))
        }
    }

    private fun hit(
        state: MatchState,
        side: Side,
        owner: FighterState,
        target: FighterState,
        events: MutableList<CombatEvent>,
    ): MatchState {
        val spent = state.withFighter(side, owner.copy(projectile = null))
        if (specials.absorbs(target)) {
            events += CombatEvent.Absorbed(side)
            return spent
        }
        val base = moves.def(owner, AttackKind.COMBO).damage + owner.attack
        // A blocked shot is a special: the block stops only its special share.
        val dealt = Damage.dealt(base, target.armor, target.blocking, table.specialBlockReductionPct)
        val damage = specials.afterArmor(target, dealt)
        events += CombatEvent.Hit(side, damage, target.blocking)
        val hurt = target.copy(health = (target.health - damage).coerceAtLeast(0))
        return spent.withFighter(side.opponent, hurt).withLastHit(side)
    }
}
