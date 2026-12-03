package com.kingmoth.core.combat

import com.kingmoth.core.config.BundledConfig
import com.kingmoth.core.config.CombatTable
import com.kingmoth.core.config.ConfigLoadResult
import com.kingmoth.core.config.GameConfig
import com.kingmoth.core.stats.FighterStats
import io.kotest.property.Arb
import io.kotest.property.PropTestConfig
import io.kotest.property.arbitrary.arbitrary
import io.kotest.property.arbitrary.boolean
import io.kotest.property.arbitrary.choice
import io.kotest.property.arbitrary.constant
import io.kotest.property.arbitrary.enum
import io.kotest.property.arbitrary.int
import io.kotest.property.arbitrary.list
import io.kotest.property.arbitrary.map
import io.kotest.property.arbitrary.of

// Shared by the FightEnergyPreservation* tests (fight-energy-actions-fix spec, Property 2: Preservation). Everything
// here uses only the core API that exists before the fix, so the same tests run before and after it.

internal val preservedGame: GameConfig by lazy { (BundledConfig.load() as ConfigLoadResult.Loaded).config }
internal val preservedTable: CombatTable get() = preservedGame.combat
internal val preservedEngine: CombatEngine by lazy { CombatEngine(preservedTable, preservedGame.fighters) }
internal val preservedConfig = PropTestConfig(iterations = 100)

/** 2 × roundsToWin − 1, computed here because `CombatTable.regularRounds` does not exist before the fix. */
internal val preservedRounds: Int get() = 2 * preservedTable.roundsToWin - 1

/** The ticks of one regular round. */
internal val preservedRoundTicks: Int get() = preservedTable.roundSeconds * preservedTable.ticksPerSecond

/** A regular round plus the break after it, in ticks. */
internal val roundWithBreakTicks: Int get() = preservedRoundTicks + preservedTable.roundBreakTicks

/** The phases in which Fighters act on their inputs. */
internal val fightingPhases: Set<MatchPhase> = setOf(MatchPhase.ROUND, MatchPhase.SUDDEN_DEATH)

/** Pools below the number of regular rounds: outside the energy bug condition, so round shares are 0. */
internal val smallPoolArb: Arb<Int> by lazy { Arb.int(0 until preservedRounds) }

/** Any pool, with low pools common so refusals and zero energy show up often. */
internal val anyPoolArb: Arb<Int> = Arb.choice(Arb.int(0..30), Arb.int(0..600))

/** Every Match action except a dash, which does not exist before the fix. */
internal val matchActionArb: Arb<Action> =
    Arb.choice(
        Arb.enum<Dir>().map { Action.Move(it) },
        Arb.enum<AttackKind>().map { Action.Attack(it) },
        Arb.of(Action.BlockStart, Action.BlockEnd, Action.Jump, Action.CrouchStart, Action.CrouchEnd),
    )

/** Mostly walks [toward] the opponent and attacks, so Fighters meet, hit and KO each other. */
private fun fightActionArb(toward: Dir): Arb<Action> =
    Arb.choice(
        Arb.constant(Action.Move(toward)),
        Arb.constant(Action.Move(toward)),
        Arb.constant(Action.Attack(AttackKind.PUNCH)),
        Arb.enum<AttackKind>().map { Action.Attack(it) },
        matchActionArb,
    )

private fun ticksArb(
    a: Arb<Action>,
    b: Arb<Action>,
): Arb<Map<Side, List<Action>>> =
    arbitrary { mapOf(Side.A to Arb.list(a, 0..2).bind(), Side.B to Arb.list(b, 0..2).bind()) }

/** Up to two random actions per side per tick. */
internal val randomTicksArb: Arb<Map<Side, List<Action>>> = ticksArb(matchActionArb, matchActionArb)

/** Up to two actions per side per tick, biased toward closing in and attacking (A starts left, B right). */
internal val fightTicksArb: Arb<Map<Side, List<Action>>> =
    ticksArb(fightActionArb(Dir.RIGHT), fightActionArb(Dir.LEFT))

/**
 * A Match input log of 1 to [maxTicks] ticks: a random pattern of up to 300 ticks from [ticks], repeated, so logs can
 * span several 1800-tick rounds without generating every tick separately.
 */
internal fun matchLogArb(
    ticks: Arb<Map<Side, List<Action>>>,
    maxTicks: Int,
): Arb<List<Map<Side, List<Action>>>> =
    arbitrary {
        val pattern = Arb.list(ticks, 1..PATTERN_TICKS).bind()
        val length = Arb.int(1..maxTicks).bind()
        List(length) { pattern[it % pattern.size] }
    }

/** A random or a fight-prone log of up to [maxTicks] ticks. */
internal fun mixedLogArb(maxTicks: Int): Arb<List<Map<Side, List<Action>>>> =
    Arb.choice(matchLogArb(randomTicksArb, maxTicks), matchLogArb(fightTicksArb, maxTicks))

/** A Fighter with random stats, a pool from [pools], health from [health], and a random roster Fighter or none. */
internal fun preservedFighterArb(
    pools: Arb<Int>,
    health: Arb<Int>,
): Arb<FighterInit> =
    arbitrary {
        val stats = FighterStats(health.bind(), Arb.int(0..20).bind(), Arb.int(0..50).bind(), 0)
        val fighterId = Arb.choice(Arb.constant(null), Arb.of(preservedGame.fighters.fighters.map { it.id })).bind()
        FighterInit.fresh(stats, pools.bind(), fighterId)
    }

/** Two Fighters. Half the time they get equal health, so a time-up with no hits ties and starts sudden death. */
internal fun fighterPairArb(
    pools: Arb<Int>,
    health: Arb<Int>,
): Arb<Pair<FighterInit, FighterInit>> =
    arbitrary {
        val a = preservedFighterArb(pools, health).bind()
        val b = preservedFighterArb(pools, health).bind()
        if (Arb.boolean().bind()) a to b.copy(stats = b.stats.copy(health = a.health), health = a.health) else a to b
    }

/** Every state of the Match from [start] through each tick of [log]. */
internal fun CombatEngine.playMatch(
    start: MatchState,
    log: List<Map<Side, List<Action>>>,
): List<MatchState> = log.runningFold(start) { s, input -> step(s, input) }

/** A stuck sudden-death tick: sudden death, no attack in progress, and neither Fighter can afford any attack. */
internal fun CombatEngine.isStuckSuddenDeath(state: MatchState): Boolean {
    fun canAffordAnyAttack(f: FighterState) =
        f.energy > 0 && AttackKind.entries.any { f.energy >= attackDef(f, it).energyCost }
    val idle = state.a.action == null && state.b.action == null
    val broke = !canAffordAnyAttack(state.a) && !canAffordAnyAttack(state.b)
    return state.phase == MatchPhase.SUDDEN_DEATH && idle && broke
}

/**
 * True when the Match leaves the preserved domain through a stuck sudden-death tick. The unfixed engine stays in
 * sudden death on such a tick, so the first clause finds it. The fixed engine ends the round on that tick without a
 * KO, so the second clause finds it there; the unfixed engine never leaves sudden death without a KO.
 */
internal fun CombatEngine.reachesStuckSuddenDeath(states: List<MatchState>): Boolean =
    states.any { isStuckSuddenDeath(it) } ||
        states.zipWithNext().any { (before, after) ->
            val leftSuddenDeath = before.phase == MatchPhase.SUDDEN_DEATH && after.phase != MatchPhase.SUDDEN_DEATH
            leftSuddenDeath && after.a.health > 0 && after.b.health > 0
        }

private const val PATTERN_TICKS = 300
