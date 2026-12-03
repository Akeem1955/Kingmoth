package com.kingmoth.core.combat

import com.kingmoth.core.config.CombatTable
import com.kingmoth.core.config.FightersConfig
import com.kingmoth.core.config.OpponentConfig

/** One plan the computer can commit to in the neutral game. */
public enum class OpponentIntent {
    PUNCH,
    KICK,
    SPECIAL,
    BLOCK,
    JUMP_IN,
    DASH_IN,
    DASH_OUT,
    WALK_IN,
    WALK_OUT,
    WAIT,
}

/**
 * The computer's neutral-game brain: a short lookahead search with the real Combat_Engine. For every [OpponentIntent] it
 * plays the Match forward [OpponentConfig.lookaheadTicks] ticks against the player's most likely responses from the
 * habit model ([OpponentMemory.predict]) and scores the damage it deals against the damage it takes, weighted by its
 * mood. The engine is pure and deterministic, so the search reads the future exactly as the Match would play it.
 *
 * It then picks like a person: usually the best plan, sometimes the second best ([OpponentConfig.mistakeChancePct]).
 */
internal class OpponentPlanner(
    private val table: CombatTable,
    fighters: FightersConfig,
    private val config: OpponentConfig,
) {
    private val engine = CombatEngine(table, fighters)

    /** The intent [side] commits to now, among [allowed], and the generator after the mistake roll. */
    fun choose(
        state: MatchState,
        side: Side,
        memory: OpponentMemory,
        band: Int,
        allowed: List<OpponentIntent>,
        rng: SplitMix64,
    ): Pair<OpponentIntent, SplitMix64> {
        val responses = likelyResponses(memory, band)
        val risk = riskWeight(state.fighter(side), state.fighter(side.opponent))
        val ranked =
            allowed
                .map { intent ->
                    val value = responses.sumOf { (habit, p) -> p * score(state, side, intent, habit, risk) }
                    intent to varied(intent, memory.plan, value)
                }.sortedByDescending { it.second }
        val (mistake, next) = roll(config.mistakeChancePct, rng)
        val pick = if (mistake && ranked.size > 1) ranked[1].first else ranked.first().first
        return pick to next
    }

    /**
     * [value] lowered by [OpponentConfig.repeatPenaltyPct] when [intent] repeats the last plan, so the computer mixes
     * its game up like a person instead of repeating the single best move.
     */
    private fun varied(
        intent: OpponentIntent,
        last: OpponentIntent?,
        value: Double,
    ): Double = if (intent == last && value > 0) value * (PERCENT - config.repeatPenaltyPct) / PERCENT else value

    /** The player's [OpponentConfig.predictedResponses] most likely habits, renormalized. */
    private fun likelyResponses(
        memory: OpponentMemory,
        band: Int,
    ): List<Pair<PlayerHabit, Double>> {
        val top =
            memory
                .predict(band)
                .entries
                .sortedByDescending { it.value }
                .take(config.predictedResponses)
        val total = top.sumOf { it.value }
        return top.map { it.key to it.value / total }
    }

    /**
     * How much damage taken counts against damage dealt: more careful when ahead on health, more reckless when
     * behind and hurt, as a person plays.
     */
    private fun riskWeight(
        me: FighterState,
        them: FighterState,
    ): Double {
        val hurt = me.health * PERCENT < me.maxHealth * config.lowHealthPct
        val pct =
            when {
                me.health > them.health -> config.leadRiskPct
                me.health < them.health && hurt -> config.tiltRiskPct
                else -> config.riskPct
            }
        return pct / PERCENT.toDouble()
    }

    private fun score(
        start: MatchState,
        side: Side,
        intent: OpponentIntent,
        habit: PlayerHabit,
        risk: Double,
    ): Double {
        var s = start
        val energyBefore = start.fighter(side).energy
        for (t in 0 until config.lookaheadTicks) {
            if (s.phase != MatchPhase.ROUND && s.phase != MatchPhase.SUDDEN_DEATH) break
            val mine = actions(intent, t, s.fighter(side), s.fighter(side.opponent))
            val theirs = habitActions(habit, t, s.fighter(side.opponent), s.fighter(side))
            s = engine.step(s, mapOf(side to mine, side.opponent to theirs))
        }
        val dealt = start.fighter(side.opponent).health - s.fighter(side.opponent).health
        val taken = start.fighter(side).health - s.fighter(side).health
        val spent = energyBefore - s.fighter(side).energy
        val ko = if (s.fighter(side.opponent).health == 0) KO_BONUS else 0.0
        // Position is worth something on its own: ending at fighting distance keeps the pressure on, as people do.
        val gap = kotlin.math.abs(s.fighter(side).x - s.fighter(side.opponent).x)
        val spaced = if (gap <= config.preferredGap + config.approachSlack) config.spacingValue.toDouble() else 0.0
        return dealt - risk * taken - spent * config.energyPenaltyPct / PERCENT.toDouble() + ko + spaced
    }

    /** The computer's inputs on tick [t] of its plan [intent]. */
    fun actions(
        intent: OpponentIntent,
        t: Int,
        me: FighterState,
        them: FighterState,
    ): List<Action> {
        val toward = if (them.x >= me.x) Dir.RIGHT else Dir.LEFT
        val away = if (toward == Dir.RIGHT) Dir.LEFT else Dir.RIGHT
        val first = t == 0
        return when (intent) {
            OpponentIntent.PUNCH -> listOfNotNull(Action.Attack(AttackKind.PUNCH).takeIf { first })
            OpponentIntent.KICK -> listOfNotNull(Action.Attack(AttackKind.KICK).takeIf { first })
            OpponentIntent.SPECIAL -> listOfNotNull(Action.Attack(AttackKind.COMBO).takeIf { first })
            OpponentIntent.BLOCK -> if (t < HOLD_TICKS) listOf(Action.BlockStart) else listOf(Action.BlockEnd)
            OpponentIntent.JUMP_IN -> if (first) listOf(Action.Move(toward), Action.Jump) else emptyList()
            OpponentIntent.DASH_IN -> listOfNotNull(Action.Dash(toward).takeIf { first })
            OpponentIntent.DASH_OUT -> listOfNotNull(Action.Dash(away).takeIf { first })
            OpponentIntent.WALK_IN -> if (t < HOLD_TICKS) listOf(Action.Move(toward)) else emptyList()
            OpponentIntent.WALK_OUT -> if (t < HOLD_TICKS) listOf(Action.Move(away)) else emptyList()
            OpponentIntent.WAIT -> emptyList()
        }
    }

    /** What a player with [habit] does on tick [t]: a simple script of that habit. */
    private fun habitActions(
        habit: PlayerHabit,
        t: Int,
        them: FighterState,
        me: FighterState,
    ): List<Action> {
        val toward = if (me.x >= them.x) Dir.RIGHT else Dir.LEFT
        val away = if (toward == Dir.RIGHT) Dir.LEFT else Dir.RIGHT
        val gap = kotlin.math.abs(me.x - them.x)
        return when (habit) {
            // An attacking player closes in and throws the fast punch once it reaches.
            PlayerHabit.ATTACK ->
                if (gap <= table.punch.reach) listOf(Action.Attack(AttackKind.PUNCH)) else listOf(Action.Move(toward))
            PlayerHabit.BLOCK -> listOf(Action.BlockStart)
            PlayerHabit.JUMP -> if (t == 0) listOf(Action.Move(toward), Action.Jump) else emptyList()
            PlayerHabit.CROUCH -> listOf(Action.CrouchStart)
            PlayerHabit.APPROACH -> listOf(Action.Move(toward))
            PlayerHabit.RETREAT -> listOf(Action.Move(away))
            PlayerHabit.IDLE -> emptyList()
        }
    }

    private companion object {
        const val PERCENT = 100

        // Walks and blocks in a plan are held this long, about a third of a second.
        const val HOLD_TICKS = 10

        // Finishing the opponent is worth far more than any trade.
        const val KO_BONUS = 1000.0
    }
}
