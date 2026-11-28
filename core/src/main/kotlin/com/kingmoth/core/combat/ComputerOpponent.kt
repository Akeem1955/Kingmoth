package com.kingmoth.core.combat

import com.kingmoth.core.config.CombatTable
import com.kingmoth.core.config.FightersConfig
import com.kingmoth.core.config.HitLevel
import com.kingmoth.core.config.OpponentConfig

/** The computer opponent's inputs for one tick and the advanced random generator. */
public data class OpponentMove(
    val actions: List<Action>,
    val rng: SplitMix64,
)

/**
 * A computer-controlled Fighter for practice Matches. It reads only the public Match state, reacts to an attack
 * after [OpponentConfig.reactionTicks], and spends energy under the same rules as a player. It is deterministic:
 * the same state and generator always give the same move.
 */
public class ComputerOpponent(
    private val table: CombatTable,
    fighters: FightersConfig,
    private val config: OpponentConfig,
) {
    private val moves = MoveTable(table, fighters.byId)

    /** The inputs [side] sends this tick. */
    public fun decide(
        state: MatchState,
        side: Side,
        rng: SplitMix64,
    ): OpponentMove {
        if (state.phase == MatchPhase.MATCH_END) return OpponentMove(emptyList(), rng)
        val me = state.fighter(side)
        val them = state.fighter(side.opponent)
        val threat = threatLevel(them, me)
        return if (threat != null) defend(me, threat, rng) else engage(state, me, them, rng)
    }

    /** The hit level of an attack that is about to land on [me], once the reaction delay has passed. */
    private fun threatLevel(
        them: FighterState,
        me: FighterState,
    ): HitLevel? {
        val phase = them.action ?: return null
        val def = moves.def(them, phase.kind)
        val seen = phase.elapsed >= config.reactionTicks
        val pending = phase.elapsed < def.startupTicks + def.activeTicks && !phase.connected
        val near = kotlin.math.abs(them.x - me.x) <= def.reach + table.moveSpeedPerTick
        return moves.hitLevel(them, phase.kind).takeIf { seen && pending && near }
    }

    private fun defend(
        me: FighterState,
        level: HitLevel,
        rng: SplitMix64,
    ): OpponentMove {
        val busy = me.blocking || me.crouching || me.airTick != null || me.action != null
        if (busy) return OpponentMove(emptyList(), rng)
        val (defends, next) = roll(config.defendChancePct, rng)
        val canBlock = me.energy >= table.block.energyCost && me.energy > 0
        val action =
            when {
                !defends -> null
                level == HitLevel.HIGH -> Action.CrouchStart
                level == HitLevel.LOW -> Action.Jump
                canBlock -> Action.BlockStart
                else -> Action.Jump
            }
        return OpponentMove(listOfNotNull(action), next)
    }

    private fun engage(
        state: MatchState,
        me: FighterState,
        them: FighterState,
        rng: SplitMix64,
    ): OpponentMove {
        val release = listOfNotNull(Action.BlockEnd.takeIf { me.blocking }, Action.CrouchEnd.takeIf { me.crouching })
        val gap = kotlin.math.abs(them.x - me.x)
        val toward = if (them.x >= me.x) Dir.RIGHT else Dir.LEFT
        // Only close in once clearly too far, so the Fighter does not twitch back and forth at the boundary.
        val approach = listOfNotNull(Action.Move(toward).takeIf { gap > config.preferredGap + config.approachSlack })
        val free = me.action == null && me.airTick == null
        if (!free || state.tick % config.decisionIntervalTicks != 0L) return OpponentMove(release + approach, rng)
        val (attack, afterAttack) = chooseAttack(me, gap, rng)
        val (jumps, afterJump) = roll(config.jumpChancePct, afterAttack)
        val (retreats, afterRetreat) = roll(config.retreatChancePct, afterJump)
        val away = if (toward == Dir.RIGHT) Dir.LEFT else Dir.RIGHT
        val actions =
            when {
                attack != null -> listOf(Action.Attack(attack))
                retreats && gap < config.preferredGap -> listOfNotNull(Action.Jump.takeIf { jumps }, Action.Move(away))
                else -> listOfNotNull(Action.Jump.takeIf { jumps }) + approach
            }
        return OpponentMove(release + actions, afterRetreat)
    }

    /** An affordable attack that reaches the opponent, or null when the roll says wait. */
    private fun chooseAttack(
        me: FighterState,
        gap: Int,
        rng: SplitMix64,
    ): Pair<AttackKind?, SplitMix64> {
        val usable =
            AttackKind.entries.filter { kind ->
                val def = moves.def(me, kind)
                def.reach >= gap && me.energy >= def.energyCost && me.energy > 0
            }
        val (attacks, afterAttack) = roll(config.attackChancePct, rng)
        val (special, afterSpecial) = roll(config.specialChancePct, afterAttack)
        val (kick, afterKick) = roll(config.kickChancePct, afterSpecial)
        val choice =
            when {
                usable.isEmpty() || !attacks -> null
                special && AttackKind.COMBO in usable -> AttackKind.COMBO
                kick && AttackKind.KICK in usable -> AttackKind.KICK
                AttackKind.PUNCH in usable -> AttackKind.PUNCH
                else -> usable.first()
            }
        return choice to afterKick
    }

    private fun roll(
        pct: Int,
        rng: SplitMix64,
    ): Pair<Boolean, SplitMix64> {
        val (value, next) = rng.nextInt(PERCENT)
        return (value < pct) to next
    }

    private companion object {
        const val PERCENT = 100
    }
}
