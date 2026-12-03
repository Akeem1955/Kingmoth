package com.kingmoth.core.combat

import com.kingmoth.core.config.CombatTable
import com.kingmoth.core.config.FightersConfig
import com.kingmoth.core.config.OpponentConfig

/** The computer opponent's inputs for one tick, the advanced random generator and what it now remembers. */
public data class OpponentMove(
    val actions: List<Action>,
    val rng: SplitMix64,
    val memory: OpponentMemory = OpponentMemory(),
)

/**
 * A computer-controlled Fighter for practice Matches. It reads only the public Match state and answers in priority
 * order, the way a person fights:
 *
 * 1. A projectile flying at it: jump over it when the timing works, otherwise block.
 * 2. Defense: once an incoming attack has been visible for its reaction time, which varies for every attack, it
 *    answers correctly: crouch under a high hit, jump a low special, dash away from a special, otherwise block.
 * 3. Punish: during the recovery of an attack that missed or was blocked, it hits back with its strongest attack that
 *    starts in time.
 * 4. Anti-air: it hits a jumping player on the way down, and blocks a jump that crosses over it.
 * 5. Neutral game: a lookahead search with the real Combat_Engine against the player's predicted habits
 *    ([OpponentMemory] learns them during the Match), tilted by its mood and with the occasional human mistake.
 *
 * It spends energy under the same rules as a player. It is deterministic: the same state, generator and memory
 * always give the same move.
 */
public class ComputerOpponent(
    table: CombatTable,
    fighters: FightersConfig,
    private val config: OpponentConfig,
) {
    private val tactics =
        OpponentTactics(table, MoveTable(table, fighters.byId), config, OpponentPlanner(table, fighters, config))

    /** The inputs [side] sends this tick, given what it remembers from earlier ticks of this Match. */
    public fun decide(
        state: MatchState,
        side: Side,
        rng: SplitMix64,
        memory: OpponentMemory = OpponentMemory(),
    ): OpponentMove {
        val idle = state.phase == MatchPhase.MATCH_END || state.phase == MatchPhase.ROUND_BREAK
        if (idle) return OpponentMove(emptyList(), rng, memory)
        val me = state.fighter(side)
        val them = state.fighter(side.opponent)
        val band = band(kotlin.math.abs(them.x - me.x))
        // Every new attack gets its own reaction time, so the computer does not react with machine regularity.
        val (delay, afterDelay) = reaction(memory, them, rng)
        val seen = memory.observe(them, me.x, band, config.idleAfterTicks).copy(reactionDelay = delay)
        val situation =
            Situation(
                me,
                them,
                state.tick,
                sinceAttack = seen.lastAttackTick?.let { state.tick - it } ?: Long.MAX_VALUE,
                sinceSpecial = seen.lastSpecialTick?.let { state.tick - it } ?: Long.MAX_VALUE,
                reaction = delay,
                band = band,
                state = state,
                side = side,
            )
        val plan = tactics.plan(situation, seen, afterDelay)
        val planned = plan.intent?.let { seen.copy(plan = it, planTick = state.tick) } ?: seen
        return OpponentMove(released(me, plan.actions) + plan.actions, plan.rng, planned.acted(plan.actions, state.tick))
    }

    private fun reaction(
        memory: OpponentMemory,
        them: FighterState,
        rng: SplitMix64,
    ): Pair<Int, SplitMix64> {
        val attack = them.action
        val before = memory.lastSeen?.action
        val fresh = attack != null && (before == null || attack.elapsed < before.elapsed)
        if (!fresh) return memory.reactionDelay to rng
        val (jitter, next) = rng.nextInt(config.reactionJitterTicks + 1)
        return config.reactionTicks + jitter to next
    }

    /** The distance band of [gap]: 0 close, 1 mid, 2 far, around the preferred spacing. */
    private fun band(gap: Int): Int =
        when {
            gap <= config.preferredGap + config.approachSlack -> 0
            gap <= (config.preferredGap + config.approachSlack) * 2 -> 1
            else -> OpponentMemory.BANDS - 1
        }
}

/** Lowers a held guard or stands up when this tick's plan does not keep it. */
private fun released(
    me: FighterState,
    actions: List<Action>,
): List<Action> =
    listOfNotNull(
        Action.BlockEnd.takeIf { me.blocking && Action.BlockStart !in actions },
        Action.CrouchEnd.takeIf { me.crouching && Action.CrouchStart !in actions },
    )
