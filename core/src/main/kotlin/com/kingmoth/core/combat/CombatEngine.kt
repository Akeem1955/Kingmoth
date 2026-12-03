package com.kingmoth.core.combat

import com.kingmoth.core.config.ActionDef
import com.kingmoth.core.config.CombatTable
import com.kingmoth.core.config.FightersConfig
import com.kingmoth.core.config.JumpDef
import com.kingmoth.core.stats.FighterStats

/**
 * A Fighter's state in a Match. [x] is the Fighter's center along the Arena floor. [energy] is the round energy,
 * what the Fighter can spend in the current round, and [startEnergy] is the Energy_Pool it brought in.
 * [fighterId] names the roster Fighter, whose special replaces the combo; it is null in Stages. [airTick] counts
 * ticks since a jump started and is null on the floor. [bufferedAttack] is an attack pressed while busy, started as
 * soon as the Fighter is free within [bufferTicks] more ticks.
 *
 * [roundShare] is the energy each later round releases and [unreleasedShares] how many shares no round has
 * received yet (see [RoundEnergy]). Stages keep the defaults of 0, so a Stage plays on one pool. [dash] is the
 * general dash in progress, or null. [jumpDir] is the direction of a diagonal jump in progress, or null for a
 * straight jump or on the floor. [projectile] is the shot this Fighter's special launched, while it flies.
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
    val bufferedAttack: AttackKind? = null,
    val bufferTicks: Int = 0,
    val roundShare: Int = 0,
    val unreleasedShares: Int = 0,
    val dash: DashPhase? = null,
    val jumpDir: Dir? = null,
    val projectile: ProjectileState? = null,
) {
    /**
     * The Energy_Pool the Fighter still holds for this Match: its round energy plus every unreleased share. It
     * stays between 0 and [startEnergy].
     */
    public val remainingPool: Int get() = energy + unreleasedShares * roundShare

    /** True while the Fighter is in a diagonal jump, which carries it over the opponent. */
    public val leaping: Boolean get() = jumpDir != null && airTick != null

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

/**
 * The end of a Match: who won or whether it was a draw, the rounds won, and each Fighter's remaining health and
 * remaining Energy_Pool ([FighterState.remainingPool]), which a Tournament carries into the next Match.
 */
public data class MatchResult(
    val outcome: MatchOutcome,
    val roundWinsA: Int,
    val roundWinsB: Int,
    val remainingHealthA: Int,
    val remainingHealthB: Int,
    val remainingEnergyA: Int,
    val remainingEnergyB: Int,
)

/**
 * The full Match state. Advanced only by [CombatEngine.step]. [lastHitTickA] and [lastHitTickB] are the ticks of
 * each side's most recent hit in the Match, blocked or not, or null before its first hit; they decide a stuck
 * sudden death with equal health. [roundWinner] is the side that won the round that just ended, from the end of the
 * round until the next round starts, and null otherwise.
 */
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
    val lastHitTickA: Long?,
    val lastHitTickB: Long?,
    val roundWinner: Side?,
) {
    /** The Fighter on [side]. */
    public fun fighter(side: Side): FighterState = if (side == Side.A) a else b

    internal fun withFighter(
        side: Side,
        fighter: FighterState,
    ): MatchState = if (side == Side.A) copy(a = fighter) else copy(b = fighter)

    /** This state with [side]'s last hit on the current tick. */
    internal fun withLastHit(side: Side): MatchState =
        if (side == Side.A) copy(lastHitTickA = tick) else copy(lastHitTickB = tick)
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
    private val projectiles = Projectiles(table, moves, rules, specials)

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
            lastHitTickA = null,
            lastHitTickB = null,
            roundWinner = null,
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
        s = projectiles.launch(s)
        s = resolveAttacks(s, events)
        s = projectiles.fly(s, events)
        Side.entries.forEach { side ->
            s = s.withFighter(side, rules.dashes.advanceDash(rules.advanceJump(s.fighter(side))))
        }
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
            val step = floorStep(table, fighter, other, dir, specials.dashStep(fighter))
            // A diagonal jump passes over the opponent; every other step stops at them.
            val x =
                if (fighter.leaping) {
                    (fighter.x + step).coerceIn(0, table.arenaWidth)
                } else {
                    movedX(table, fighter.x, other.x, step)
                }
            if (step != 0) s = s.withFighter(side, fighter.copy(x = x))
        }
        s = separated(table, s)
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
                    val dealt = Damage.dealt(hit, defender.armor, defender.blocking, table.blockReduction(attacker))
                    val damage = specials.afterArmor(defender, dealt)
                    events += CombatEvent.Hit(side, damage, defender.blocking)
                    val hurt = defender.copy(health = (defender.health - damage).coerceAtLeast(0))
                    s = s.withFighter(side.opponent, hurt).withLastHit(side)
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
        val winner = roundWinnerThisTick(state, timeUp)
        // With no attack in progress and none affordable by either Fighter nothing can change the health, so the
        // round ends now instead of running out the clock (or, in sudden death, forever).
        val stuck =
            state.a.action == null &&
                state.b.action == null &&
                state.a.projectile == null &&
                state.b.projectile == null &&
                !rules.canAffordAnyAttack(state.a) &&
                !rules.canAffordAnyAttack(state.b)
        val next =
            when {
                winner != null -> awardRound(state, winner, events)
                timeUp || doubleKo -> {
                    events += CombatEvent.RoundEnded(null)
                    startBreak(state, MatchPhase.SUDDEN_DEATH)
                }
                stuck -> endStuck(state, events)
                else -> state
            }
        // A shot still in the air when the round ends would hang frozen over the break, so it vanishes.
        return if (next.phase != state.phase) {
            next.copy(a = next.a.copy(projectile = null), b = next.b.copy(projectile = null))
        } else {
            next
        }
    }

    /**
     * Ends a round neither Fighter can fight on: the Fighter with more health wins it, then the later last hit
     * ([resolveStuck]). When neither Fighter has energy left for a later round either, the whole Match ends there,
     * as a draw when nothing decides it. A tie with energy still to come goes to sudden death.
     */
    private fun endStuck(
        state: MatchState,
        events: MutableList<CombatEvent>,
    ): MatchState {
        val winner = resolveStuck(state)
        val drained = state.a.remainingPool == state.a.energy && state.b.remainingPool == state.b.energy
        return when {
            drained -> endDrained(state, winner, events)
            winner != null -> awardRound(state, winner, events)
            else -> {
                events += CombatEvent.RoundEnded(null)
                startBreak(state, MatchPhase.SUDDEN_DEATH)
            }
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
        val counted = state.copy(roundWinsA = winsA, roundWinsB = winsB, roundWinner = winner)
        if (winsA < state.roundsToWin && winsB < state.roundsToWin) return startBreak(counted, MatchPhase.ROUND)
        val result = matchResult(counted, MatchOutcome.Won(winner))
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

    /**
     * Next round or sudden-death round: positions, facing and health reset and every action clears. Each Fighter
     * keeps the energy it did not spend and receives its next unreleased round share, if any is left
     * ([RoundEnergy.release]). This is the only time energy goes up.
     */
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
        ) = RoundEnergy.release(f).copy(
            x = x,
            facing = facing,
            health = health,
            action = null,
            blocking = false,
            indicatorTicks = 0,
            airTick = null,
            crouching = false,
            bufferedAttack = null,
            bufferTicks = 0,
            dash = null,
            jumpDir = null,
            projectile = null,
        )
        return state.copy(
            a = reset(state.a, center - half, Dir.RIGHT, state.roundStartHealthA),
            b = reset(state.b, center + half, Dir.LEFT, state.roundStartHealthB),
            round = if (phase == MatchPhase.ROUND) state.round + 1 else state.round,
            roundTicksLeft = if (phase == MatchPhase.ROUND) roundTicks else null,
            phase = phase,
            breakTicksLeft = 0,
            afterBreak = null,
            roundWinner = null,
        )
    }
}

/**
 * Ends the Match because both Fighters are out of energy for good: [winner] takes it, or it is a draw when nothing
 * decided the stuck round. The round goes to the winner too.
 */
private fun endDrained(
    state: MatchState,
    winner: Side?,
    events: MutableList<CombatEvent>,
): MatchState {
    events += CombatEvent.RoundEnded(winner)
    val counted =
        state.copy(
            roundWinsA = state.roundWinsA + if (winner == Side.A) 1 else 0,
            roundWinsB = state.roundWinsB + if (winner == Side.B) 1 else 0,
            roundWinner = winner,
        )
    val result = matchResult(counted, winner?.let { MatchOutcome.Won(it) } ?: MatchOutcome.Draw)
    events += CombatEvent.MatchEnded(result)
    return counted.copy(phase = MatchPhase.MATCH_END, result = result)
}

/** The result of a Match ending in [state] with [outcome]. */
private fun matchResult(
    state: MatchState,
    outcome: MatchOutcome,
): MatchResult =
    MatchResult(
        outcome = outcome,
        roundWinsA = state.roundWinsA,
        roundWinsB = state.roundWinsB,
        remainingHealthA = state.a.health,
        remainingHealthB = state.b.health,
        remainingEnergyA = state.a.remainingPool,
        remainingEnergyB = state.b.remainingPool,
    )

/**
 * The winner of a stuck sudden-death round in [state]: the Fighter with more health, or with equal health the one
 * whose most recent hit in the Match landed on a later tick. Null means a draw: equal health and either no hit in
 * the Match or both last hits on the same tick.
 */
internal fun resolveStuck(state: MatchState): Side? {
    val hitA = state.lastHitTickA
    val hitB = state.lastHitTickB
    return when {
        state.a.health > state.b.health -> Side.A
        state.b.health > state.a.health -> Side.B
        hitA != null && (hitB == null || hitA > hitB) -> Side.A
        hitB != null && (hitA == null || hitB > hitA) -> Side.B
        else -> null
    }
}

/**
 * A Fighter at its round-start position: [CombatTable.startGap] apart around the Arena center, facing inward, with
 * round 1's energy ([RoundEnergy.opening]) and the other round shares unreleased.
 */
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
        energy = RoundEnergy.opening(init.energy, table.regularRounds),
        startEnergy = init.energy,
        action = null,
        blocking = false,
        indicatorTicks = 0,
        fighterId = init.fighterId,
        roundShare = RoundEnergy.share(init.energy, table.regularRounds),
        unreleasedShares = table.regularRounds - 1,
    )
}

/** A signed [step] along the floor, kept inside the Arena and never through the opponent, even in a jump. */
private fun movedX(
    table: CombatTable,
    x: Int,
    otherX: Int,
    step: Int,
): Int {
    val target = (x + step).coerceIn(0, table.arenaWidth)
    val towardOther = (otherX - x) * step > 0
    val gapAfter = kotlin.math.abs(otherX - target)
    return if (towardOther && gapAfter < table.fighterWidth) x else target
}

/** How much a block cuts [attacker]'s current attack: a special breaks through more than a punch or kick. */
internal fun CombatTable.blockReduction(attacker: FighterState): Int =
    if (attacker.action?.kind == AttackKind.COMBO) specialBlockReductionPct else blockReductionPct

/**
 * How far [fighter] moves along the floor this tick before the Arena edges and [other] limit it: a dash, Lunar
 * Drift ([drift]), a diagonal jump, or a walk in [dir]. A dashing or diagonally jumping Fighter ignores Move. A dash
 * and Lunar Drift never overlap, and neither starts in the air.
 */
private fun floorStep(
    table: CombatTable,
    fighter: FighterState,
    other: FighterState,
    dir: Dir?,
    drift: Int?,
): Int {
    val dash = fighter.dash
    val leap = fighter.jumpDir
    val canWalk = fighter.action == null && !fighter.blocking
    // A crouching Fighter shuffles at the slower crouch-walk speed and stays low, so high hits still miss it.
    val speed = if (fighter.crouching) table.crouchWalkSpeedPerTick else table.moveSpeedPerTick
    return when {
        dash != null -> dash.dir.sign * DashArc.step(dash.elapsed, table.dash)
        drift != null -> (if (other.x >= fighter.x) Dir.RIGHT else Dir.LEFT).sign * drift
        leap != null && fighter.leaping -> leap.sign * table.jump.sidewaysPxPerTick
        dir != null && canWalk -> dir.sign * speed
        else -> 0
    }
}

/**
 * [state] with the Fighters pushed apart when they overlap and neither is in a diagonal jump, which happens only
 * when one lands from a jump over the other. Each keeps its side: the one further left (or, at the same x, the one
 * facing right) stays on the left. Both move by half the overlap, kept inside the Arena.
 */
private fun separated(
    table: CombatTable,
    state: MatchState,
): MatchState {
    val overlapping = kotlin.math.abs(state.a.x - state.b.x) < table.fighterWidth
    if (state.a.leaping || state.b.leaping || !overlapping) return state
    val aLeft = state.a.x < state.b.x || (state.a.x == state.b.x && state.a.facing == Dir.RIGHT)
    val mid = (state.a.x + state.b.x) / 2
    val leftX = (mid - table.fighterWidth / 2).coerceIn(0, table.arenaWidth - table.fighterWidth)
    val rightX = leftX + table.fighterWidth
    return state.copy(
        a = state.a.copy(x = if (aLeft) leftX else rightX),
        b = state.b.copy(x = if (aLeft) rightX else leftX),
    )
}

/** The side that won the round this tick by a KO or on time, or null for no winner yet or a tie. */
private fun roundWinnerThisTick(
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
