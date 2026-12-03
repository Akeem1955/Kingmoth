package com.kingmoth.core.combat

import com.kingmoth.core.stats.FighterStats
import io.kotest.assertions.withClue
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.ints.shouldBeGreaterThan
import io.kotest.matchers.shouldBe
import io.kotest.property.Arb
import io.kotest.property.arbitrary.boolean
import io.kotest.property.arbitrary.int
import io.kotest.property.checkAll

/** Low health, so fight-prone logs KO Fighters and Matches run through several rounds. */
private val lowHealthArb: Arb<Int> = Arb.int(1..60)

/** How the round rules call the tick from one state to the next. */
private sealed interface RoundCall {
    /** [side] wins the round. */
    data class Winner(
        val side: Side,
    ) : RoundCall

    /** Nobody wins the round, and sudden death follows. */
    data object Tie : RoundCall

    /** The round goes on. */
    data object Continues : RoundCall
}

/** KO goes to the opponent, a double KO ties; at time-up the higher health wins and equal health ties. */
private fun expectedCall(
    before: MatchState,
    after: MatchState,
): RoundCall {
    val koA = after.a.health == 0
    val koB = after.b.health == 0
    val timeUp = before.phase == MatchPhase.ROUND && after.roundTicksLeft == 0
    return when {
        koA && koB -> RoundCall.Tie
        koA -> RoundCall.Winner(Side.B)
        koB -> RoundCall.Winner(Side.A)
        !timeUp -> RoundCall.Continues
        after.a.health == after.b.health -> RoundCall.Tie
        after.a.health > after.b.health -> RoundCall.Winner(Side.A)
        else -> RoundCall.Winner(Side.B)
    }
}

private fun roundEnds(state: MatchState) = state.events.filterIsInstance<CombatEvent.RoundEnded>()

/** Checks the round outcome of the fighting tick from [before] to [after] against [call]. */
private fun assertRoundCall(
    before: MatchState,
    after: MatchState,
    call: RoundCall,
) {
    withClue({ "tick ${after.tick}, ${before.phase}, health ${after.a.health}/${after.b.health}, $call" }) {
        when (call) {
            RoundCall.Continues -> {
                roundEnds(after) shouldBe emptyList()
                after.phase shouldBe before.phase
            }
            RoundCall.Tie -> {
                roundEnds(after) shouldBe listOf(CombatEvent.RoundEnded(null))
                (after.phase to after.afterBreak) shouldBe (MatchPhase.ROUND_BREAK to MatchPhase.SUDDEN_DEATH)
                (after.roundWinsA to after.roundWinsB) shouldBe (before.roundWinsA to before.roundWinsB)
            }
            is RoundCall.Winner -> {
                roundEnds(after) shouldBe listOf(CombatEvent.RoundEnded(call.side))
                val winsA = before.roundWinsA + if (call.side == Side.A) 1 else 0
                val winsB = before.roundWinsB + if (call.side == Side.B) 1 else 0
                (after.roundWinsA to after.roundWinsB) shouldBe (winsA to winsB)
                val over = maxOf(winsA, winsB) == preservedTable.roundsToWin
                after.phase shouldBe if (over) MatchPhase.MATCH_END else MatchPhase.ROUND_BREAK
                if (!over) after.afterBreak shouldBe MatchPhase.ROUND
            }
        }
    }
}

/** A new round or sudden-death round restores the start positions, facing and health, and clears every action. */
private fun assertReset(
    before: MatchState,
    s: MatchState,
) {
    val center = preservedTable.arenaWidth / 2
    val half = preservedTable.startGap / 2
    (s.a.x to s.b.x) shouldBe (center - half to center + half)
    (s.a.facing to s.b.facing) shouldBe (Dir.RIGHT to Dir.LEFT)
    (s.a.health to s.b.health) shouldBe (s.roundStartHealthA to s.roundStartHealthB)
    listOf(s.a, s.b).forEach { f ->
        f.action shouldBe null
        f.blocking shouldBe false
        f.airTick shouldBe null
        f.crouching shouldBe false
        f.bufferedAttack shouldBe null
        f.bufferTicks shouldBe 0
        f.indicatorTicks shouldBe 0
    }
    if (s.phase == MatchPhase.ROUND) {
        s.round shouldBe before.round + 1
        s.roundTicksLeft shouldBe preservedRoundTicks
    } else {
        s.round shouldBe before.round
        s.roundTicksLeft shouldBe null
    }
}

/**
 * Preservation properties for the fight-energy-actions-fix spec (Property 2) on round resets, round outcomes,
 * sudden death and the end of the Match. Written before the fix and kept valid after it: rules that hold for any
 * input run on any pool, and rules about how a round ends run only on Matches with no stuck sudden-death tick,
 * which the fix ends differently.
 *
 * Observed on the unfixed engine with the bundled tables: a round ends in the tick that brings a Fighter to 0
 * health or the timer to 0, with exactly one `RoundEnded`; a tie always goes through the 60-tick break into
 * sudden death with no timer; the reset after a break puts the Fighters at 70 and 170 facing each other with their
 * round-start health; a sudden death in which someone could still attack ended only on a KO.
 */
class FightEnergyPreservationRoundTest :
    FunSpec({
        val engine = preservedEngine
        val table = preservedTable

        test("Property 2 (round reset): positions, facing and health reset and every action clears") {
            var resets = 0
            checkAll(
                preservedConfig,
                fighterPairArb(anyPoolArb, lowHealthArb),
                mixedLogArb(preservedRounds * roundWithBreakTicks),
            ) { (a, b), log ->
                val states = engine.playMatch(engine.newMatch(a, b), log)
                states.zipWithNext().forEach { (before, after) ->
                    if (before.phase == MatchPhase.ROUND_BREAK && after.phase in fightingPhases) {
                        assertReset(before, after)
                        (after.a.health to after.b.health) shouldBe (a.health to b.health)
                        resets++
                    }
                }
            }
            resets shouldBeGreaterThan 0
        }

        test("Property 2 (round outcome): KO, time-up with unequal health and a tie end the round as before") {
            var kos = 0
            var timeUps = 0
            checkAll(
                preservedConfig,
                fighterPairArb(anyPoolArb, lowHealthArb),
                mixedLogArb(preservedRounds * roundWithBreakTicks),
            ) { (a, b), log ->
                val states = engine.playMatch(engine.newMatch(a, b), log)
                if (!engine.reachesStuckSuddenDeath(states)) {
                    states.zipWithNext().filter { (before, _) -> before.phase in fightingPhases }.forEach { (x, y) ->
                        val call = expectedCall(x, y)
                        assertRoundCall(x, y, call)
                        if (call != RoundCall.Continues && (y.a.health == 0 || y.b.health == 0)) kos++
                        if (call != RoundCall.Continues && y.roundTicksLeft == 0) timeUps++
                    }
                }
            }
            kos shouldBeGreaterThan 0
            timeUps shouldBeGreaterThan 0
        }

        test("Property 2 (time-up): the higher health wins the round, and equal health starts sudden death") {
            // Pools that afford a punch in sudden death before and after the fix, so no tie is stuck.
            val pools = Arb.int(table.punch.energyCost * preservedRounds..600)
            checkAll(preservedConfig, Arb.int(1..200), Arb.int(1..200), Arb.boolean(), pools) { ha, hb, tie, pool ->
                val healthB = if (tie) ha else hb
                val fighter = { h: Int -> FighterInit.fresh(FighterStats(h, 0, 0, 0), pool, null) }
                val start = engine.newMatch(fighter(ha), fighter(healthB))
                val timedOut = (1..preservedRoundTicks).fold(start) { s, _ -> engine.step(s, emptyMap()) }
                val expected =
                    when {
                        ha > healthB -> Side.A
                        healthB > ha -> Side.B
                        else -> null
                    }
                roundEnds(timedOut) shouldBe listOf(CombatEvent.RoundEnded(expected))
                timedOut.phase shouldBe MatchPhase.ROUND_BREAK
                val next = (1..table.roundBreakTicks).fold(timedOut) { s, _ -> engine.step(s, emptyMap()) }
                if (expected == null) {
                    next.phase shouldBe MatchPhase.SUDDEN_DEATH
                    next.roundTicksLeft shouldBe null
                } else {
                    next.phase shouldBe MatchPhase.ROUND
                    next.round shouldBe 2
                }
            }
        }

        test("Property 2 (sudden death): while an attack is affordable or in progress, only a KO ends it") {
            var kos = 0
            val ids = preservedGame.fighters.fighters.map { it.id }
            checkAll(
                preservedConfig,
                lowHealthArb,
                Arb.int(table.punch.energyCost * preservedRounds..600),
                Arb.int(table.punch.energyCost * preservedRounds..600),
                Arb.int(0..ids.size),
                matchLogArb(fightTicksArb, 900),
            ) { health, poolA, poolB, idIndex, log ->
                val id = ids.getOrNull(idIndex)
                val start =
                    engine.newMatch(
                        FighterInit.fresh(FighterStats(health, 0, 0, 0), poolA, id),
                        FighterInit.fresh(FighterStats(health, 0, health, 0), poolB, null),
                    )
                val idle = (1..roundWithBreakTicks).fold(start) { s, _ -> engine.step(s, emptyMap()) }
                idle.phase shouldBe MatchPhase.SUDDEN_DEATH
                val states = engine.playMatch(idle, log)
                if (!engine.reachesStuckSuddenDeath(states)) {
                    val suddenDeathTicks =
                        states.zipWithNext().filter { (before, _) -> before.phase == MatchPhase.SUDDEN_DEATH }
                    suddenDeathTicks.forEach { (before, after) ->
                        before.roundTicksLeft shouldBe null
                        val ko = after.a.health == 0 || after.b.health == 0
                        (after.phase != MatchPhase.SUDDEN_DEATH) shouldBe ko
                        if (ko) roundEnds(after).size shouldBe 1 else roundEnds(after) shouldBe emptyList()
                        if (ko) kos++
                    }
                }
            }
            kos shouldBeGreaterThan 0
        }

        test("Property 2 (Match end): the Match ends exactly when a Fighter first reaches roundsToWin") {
            var ends = 0
            checkAll(
                preservedConfig,
                fighterPairArb(anyPoolArb, lowHealthArb),
                mixedLogArb(preservedRounds * roundWithBreakTicks),
            ) { (a, b), log ->
                val states = engine.playMatch(engine.newMatch(a, b), log)
                if (!engine.reachesStuckSuddenDeath(states)) {
                    val endIndex = states.indexOfFirst { it.phase == MatchPhase.MATCH_END }
                    val wins = states.map { maxOf(it.roundWinsA, it.roundWinsB) }
                    if (endIndex >= 0) {
                        val end = states[endIndex]
                        val result = checkNotNull(end.result)
                        wins[endIndex] shouldBe table.roundsToWin
                        wins.take(endIndex).all { it < table.roundsToWin } shouldBe true
                        (result.roundWinsA to result.roundWinsB) shouldBe (end.roundWinsA to end.roundWinsB)
                        end.events shouldContain CombatEvent.MatchEnded(result)
                        states.drop(endIndex + 1).forEach { it shouldBe end.copy(events = emptyList()) }
                        ends++
                    } else {
                        wins.all { it < table.roundsToWin } shouldBe true
                    }
                }
            }
            ends shouldBeGreaterThan 0
        }
    })
