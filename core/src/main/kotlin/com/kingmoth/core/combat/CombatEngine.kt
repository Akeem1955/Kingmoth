package com.kingmoth.core.combat

import com.kingmoth.core.config.ActionDef
import com.kingmoth.core.config.CombatTable
import com.kingmoth.core.config.FightersConfig
import com.kingmoth.core.config.JumpDef
import com.kingmoth.core.stats.FighterStats

/**
 * A Fighter's state in a Match. [x] is the Fighter's center along the Arena floor. [fighterId] names the roster
 * Fighter, whose special replaces the combo; it is null in Stages. [airTick] counts ticks since a jump started and
 * is null on the floor.
 */
public data class FighterState(
    val x: Int,
    val facing: Dir,
    val health: Int,
    val maxHealth: Int,
    val armor: Int,
    val attack: Int,
    val energy: Int,
    val startEnergy: Int,
    val action: ActionPhase?,
    val blocking: Boolean,
    val indicatorTicks: Int,
    val fighterId: String? = null,
    val airTick: Int? = null,
    val crouching: Boolean = false,
) {
    /** How high above the floor the Fighter is, in Arena pixels, on the jump arc from [table]. */
    public fun height(table: CombatTable): Int = airTick?.let { JumpArc.height(it, table.jump) } ?: 0
}

/** The jump arc: a parabola that leaves and returns to the floor. */
public object JumpArc {
    /** The height after [tick] ticks in the air. */
    public fun height(
        tick: Int,
        jump: JumpDef,
    ): Int {
        val t = tick.coerceIn(0, jump.airTicks).toLong()
        val total = jump.airTicks.toLong()
        return (ARC_FACTOR * jump.height * t * (total - t) / (total * total)).toInt()
    }

    private const val ARC_FACTOR = 4L
}

/**
 * What a Fighter brings into a Match: derived stats, the Energy_Pool, the health to start with, and the roster
 * Fighter it plays as.
 */
public data class FighterInit(
    val stats: FighterStats,
    val energy: Int,
    val health: Int,
    val fighterId: String?,
) {
    public companion object {
        /** A Fighter at full derived health. */
        public fun fresh(
            stats: FighterStats,
            energy: Int,
            fighterId: String?,
        ): FighterInit = FighterInit(stats, energy, stats.health, fighterId)
    }
}

/** The phase of a Match. */
public enum class MatchPhase {
    ROUND,
    SUDDEN_DEATH,

    /** The pause after a round ends, so the KO or time-up is visible before the next round resets the Fighters. */
    ROUND_BREAK,
    MATCH_END,
}

/** The outcome of a Match, including each Fighter's remaining health and energy. */
public data class MatchResult(
    val winner: Side,
    val roundWinsA: Int,
    val roundWinsB: Int,
    val remainingHealthA: Int,
    val remainingHealthB: Int,
    val remainingEnergyA: Int,
    val remainingEnergyB: Int,
)

/** The full Match state. Advanced only by [CombatEngine.step]. */
public data class MatchState(
    val tick: Long,
    val round: Int,
    val roundsToWin: Int,
    val roundTicksLeft: Int?,
    val a: FighterState,
    val b: FighterState,
    val roundWinsA: Int,
    val roundWinsB: Int,
    val roundStartHealthA: Int,
    val roundStartHealthB: Int,
    val phase: MatchPhase,
    val events: List<CombatEvent>,
    val result: MatchResult?,
    val breakTicksLeft: Int,
    val afterBreak: MatchPhase?,
) {
    /** The Fighter on [side]. */
    public fun fighter(side: Side): FighterState = if (side == Side.A) a else b

    internal fun withFighter(
        side: Side,
        fighter: FighterState,
    ): MatchState = if (side == Side.A) copy(a = fighter) else copy(b = fighter)
}

/** A pure, deterministic 1v1 Match simulation at the combat table's tick rate. */
public class CombatEngine(
    private val table: CombatTable,
    private val fighters: FightersConfig,
) {
    private val roundTicks = table.roundSeconds * table.ticksPerSecond
    private val moves = MoveTable(table, fighters.byId)
    private val rules = FighterRules(table, moves)
    private val specials = SpecialMoves(moves)

    /** The frame data of [kind] for [fighter], with a roster Fighter's special in place of the combo. */
    public fun attackDef(
        fighter: FighterState,
        kind: AttackKind,
    ): ActionDef = moves.def(fighter, kind)

    /** A new Match. Both Fighters start [CombatTable.startGap] apart around the Arena center, facing each other. */
    public fun newMatch(
        a: FighterInit,
        b: FighterInit,
    ): MatchState {
        require(a.health > 0 && b.health > 0) { "a Fighter with no health cannot enter a Match" }
        listOf(a, b).forEach { init ->
            init.fighterId?.let { require(it in fighters.byId) { "unknown Fighter $it" } }
        }
        return MatchState(
            tick = 0,
            round = 1,
            roundsToWin = table.roundsToWin,
            roundTicksLeft = roundTicks,
            a = startFighter(a, Side.A, table),
            b = startFighter(b, Side.B, table),
            roundWinsA = 0,
            roundWinsB = 0,
            roundStartHealthA = a.health,
            roundStartHealthB = b.health,
            phase = MatchPhase.ROUND,
            events = emptyList(),
            result = null,
            breakTicksLeft = 0,
            afterBreak = null,
        )
    }

    /** Advances one tick with each side's inputs. A finished Match is returned unchanged. */
    public fun step(
        state: MatchState,
        inputs: Map<Side, List<Action>>,
    ): MatchState {
        if (state.phase == MatchPhase.MATCH_END || state.phase == MatchPhase.ROUND_BREAK) return pausedTick(state)
        val events = mutableListOf<CombatEvent>()
        var s = state.copy(tick = state.tick + 1, events = emptyList())
        Side.entries.forEach { side ->
            val input = inputs[side].orEmpty()
            val moved = rules.applyInputs(s.fighter(side), input, side, events)
            s = s.withFighter(side, moved)
        }
        s = resolveMovement(s, inputs)
        s = specials.heal(s, events)
        s = resolveAttacks(s, events)
        Side.entries.forEach { side -> s = s.withFighter(side, rules.advanceJump(s.fighter(side))) }
        s = s.copy(roundTicksLeft = s.roundTicksLeft?.let { it - 1 })
        return endRoundIfDone(s, events).let { it.copy(events = it.events + events) }
    }

    private fun resolveMovement(
        state: MatchState,
        inputs: Map<Side, List<Action>>,
    ): MatchState {
        var s = state
        Side.entries.forEach { side ->
            val dir =
                inputs[side]
                    .orEmpty()
                    .filterIsInstance<Action.Move>()
                    .lastOrNull()
                    ?.dir
            val fighter = s.fighter(side)
            val other = s.fighter(side.opponent)
            val dash = specials.dashStep(fighter)
            // High in a jump, a Fighter passes over the opponent instead of stopping against it.
            val over = maxOf(fighter.height(table), other.height(table)) > table.airHitMaxHeight
            when {
                dash != null -> {
                    val toward = if (other.x >= fighter.x) Dir.RIGHT else Dir.LEFT
                    s =
                        s.withFighter(
                            side,
                            fighter.copy(x = movedX(table, fighter.x, other.x, toward.sign * dash, over)),
                        )
                }
                dir != null && fighter.action == null && !fighter.blocking && !fighter.crouching ->
                    s =
                        s.withFighter(
                            side,
                            fighter.copy(
                                x = movedX(table, fighter.x, other.x, dir.sign * table.moveSpeedPerTick, over),
                            ),
                        )
                else -> Unit
            }
        }
        s = separated(s, table)
        val facingA = if (s.a.x <= s.b.x) Dir.RIGHT else Dir.LEFT
        return s.copy(
            a = s.a.copy(facing = facingA),
            b =
                s.b.copy(
                    facing =
                        if (facingA ==
                            Dir.RIGHT
                        ) {
                            Dir.LEFT
                        } else {
                            Dir.RIGHT
                        },
                ),
        )
    }

    private fun resolveAttacks(
        state: MatchState,
        events: MutableList<CombatEvent>,
    ): MatchState {
        var s = state
        Side.entries.forEach { side ->
            val attacker = s.fighter(side)
            val defender = s.fighter(side.opponent)
            val hit = rules.hitThisTick(attacker, defender)
            if (hit != null) {
                s = s.withFighter(side, attacker.copy(action = attacker.action?.copy(connected = true)))
                if (specials.absorbs(defender)) {
                    events += CombatEvent.Absorbed(side)
                } else {
                    val dealt = Damage.dealt(hit, defender.armor, defender.blocking, table.blockReductionPct)
                    val damage = specials.afterArmor(defender, dealt)
                    events += CombatEvent.Hit(side, damage, defender.blocking)
                    val hurt = defender.copy(health = (defender.health - damage).coerceAtLeast(0))
                    s = s.withFighter(side.opponent, hurt)
                }
            }
        }
        Side.entries.forEach { side -> s = s.withFighter(side, rules.advanceAction(s.fighter(side))) }
        return s
    }

    private fun endRoundIfDone(
        state: MatchState,
        events: MutableList<CombatEvent>,
    ): MatchState {
        val doubleKo = state.a.health == 0 && state.b.health == 0
        val timeUp = state.roundTicksLeft == 0
        val winner = roundWinner(state, timeUp)
        return when {
            winner != null -> awardRound(state, winner, events)
            timeUp || doubleKo -> {
                events += CombatEvent.RoundEnded(null)
                startBreak(state, MatchPhase.SUDDEN_DEATH)
            }
            else -> state
        }
    }

    private fun awardRound(
        state: MatchState,
        winner: Side,
        events: MutableList<CombatEvent>,
    ): MatchState {
        events += CombatEvent.RoundEnded(winner)
        val winsA = state.roundWinsA + if (winner == Side.A) 1 else 0
        val winsB = state.roundWinsB + if (winner == Side.B) 1 else 0
        val counted = state.copy(roundWinsA = winsA, roundWinsB = winsB)
        if (winsA < state.roundsToWin && winsB < state.roundsToWin) return startBreak(counted, MatchPhase.ROUND)
        val result =
            MatchResult(
                winner = winner,
                roundWinsA = winsA,
                roundWinsB = winsB,
                remainingHealthA = state.a.health,
                remainingHealthB = state.b.health,
                remainingEnergyA = state.a.energy,
                remainingEnergyB = state.b.energy,
            )
        events += CombatEvent.MatchEnded(result)
        return counted.copy(phase = MatchPhase.MATCH_END, result = result)
    }

    /** Holds the end of a round on screen for [CombatTable.roundBreakTicks], then starts [next]. */
    private fun startBreak(
        state: MatchState,
        next: MatchPhase,
    ): MatchState =
        if (table.roundBreakTicks == 0) {
            resetRound(state, next)
        } else {
            state.copy(phase = MatchPhase.ROUND_BREAK, breakTicksLeft = table.roundBreakTicks, afterBreak = next)
        }

    /**
     * A tick in which nobody fights: a finished Match stays as it is, and a round break counts down, ignoring inputs,
     * then starts the next round.
     */
    private fun pausedTick(state: MatchState): MatchState {
        if (state.phase == MatchPhase.MATCH_END) return state.copy(events = emptyList())
        val left = state.breakTicksLeft - 1
        val s = state.copy(tick = state.tick + 1, events = emptyList(), breakTicksLeft = left)
        return if (left > 0) s else resetRound(s, checkNotNull(state.afterBreak) { "a round break knows what follows" })
    }

    /** Next round: positions and health reset, energy carries over because it never recharges. */
    private fun resetRound(
        state: MatchState,
        phase: MatchPhase,
    ): MatchState {
        val center = table.arenaWidth / 2
        val half = table.startGap / 2

        fun reset(
            f: FighterState,
            x: Int,
            facing: Dir,
            health: Int,
        ) = f.copy(
            x = x,
            facing = facing,
            health = health,
            action = null,
            blocking = false,
            indicatorTicks = 0,
            airTick = null,
            crouching = false,
        )
        return state.copy(
            a = reset(state.a, center - half, Dir.RIGHT, state.roundStartHealthA),
            b = reset(state.b, center + half, Dir.LEFT, state.roundStartHealthB),
            round = if (phase == MatchPhase.ROUND) state.round + 1 else state.round,
            roundTicksLeft = if (phase == MatchPhase.ROUND) roundTicks else null,
            phase = phase,
            breakTicksLeft = 0,
            afterBreak = null,
        )
    }
}

/** A Fighter at its round-start position: [CombatTable.startGap] apart around the Arena center, facing inward. */
private fun startFighter(
    init: FighterInit,
    side: Side,
    table: CombatTable,
): FighterState {
    val center = table.arenaWidth / 2
    val half = table.startGap / 2
    return FighterState(
        x = if (side == Side.A) center - half else center + half,
        facing = if (side == Side.A) Dir.RIGHT else Dir.LEFT,
        health = init.health,
        maxHealth = maxOf(init.stats.health, init.health),
        armor = init.stats.armor,
        attack = init.stats.attack,
        energy = init.energy,
        startEnergy = init.energy,
        action = null,
        blocking = false,
        indicatorTicks = 0,
        fighterId = init.fighterId,
    )
}

/** A signed [step] along the floor, kept inside the Arena and, unless [over] the opponent, never through it. */
private fun movedX(
    table: CombatTable,
    x: Int,
    otherX: Int,
    step: Int,
    over: Boolean,
): Int {
    val target = (x + step).coerceIn(0, table.arenaWidth)
    val towardOther = (otherX - x) * step > 0
    val gapAfter = kotlin.math.abs(otherX - target)
    return if (!over && towardOther && gapAfter < table.fighterWidth) x else target
}

/**
 * Pushes Fighters apart when both are low enough to touch but closer than [CombatTable.fighterWidth], which only
 * happens after one lands from a jump over the other. The one already on the left stays on the left.
 */
private fun separated(
    s: MatchState,
    table: CombatTable,
): MatchState {
    val low = s.a.height(table) <= table.airHitMaxHeight && s.b.height(table) <= table.airHitMaxHeight
    if (!low || kotlin.math.abs(s.a.x - s.b.x) >= table.fighterWidth) return s
    val aLeft = if (s.a.x != s.b.x) s.a.x < s.b.x else s.a.facing == Dir.RIGHT
    val left = ((s.a.x + s.b.x) / 2 - table.fighterWidth / 2).coerceIn(0, table.arenaWidth - table.fighterWidth)
    val right = left + table.fighterWidth
    return s.copy(a = s.a.copy(x = if (aLeft) left else right), b = s.b.copy(x = if (aLeft) right else left))
}

/** The side that won the round this tick, or null for no winner yet or a tie. */
private fun roundWinner(
    state: MatchState,
    timeUp: Boolean,
): Side? {
    val koA = state.a.health == 0
    val koB = state.b.health == 0
    return when {
        koA && koB -> null
        koA -> Side.B
        koB -> Side.A
        !timeUp || state.a.health == state.b.health -> null
        state.a.health > state.b.health -> Side.A
        else -> Side.B
    }
}
