package com.kingmoth.core.combat

import com.kingmoth.core.config.BundledConfig
import com.kingmoth.core.config.CombatTable
import com.kingmoth.core.config.ConfigLoadResult
import com.kingmoth.core.stats.FighterStats
import io.kotest.assertions.assertSoftly
import io.kotest.assertions.withClue
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContain
import io.kotest.matchers.collections.shouldNotContain
import io.kotest.matchers.shouldBe
import io.kotest.property.Arb
import io.kotest.property.PropTestConfig
import io.kotest.property.arbitrary.int
import io.kotest.property.checkAll

private val bugGame by lazy { (BundledConfig.load() as ConfigLoadResult.Loaded).config }
private val bugTable: CombatTable by lazy { bugGame.combat }
private val bugConfig = PropTestConfig(iterations = 100)

/** 2 × roundsToWin − 1, computed here because `CombatTable.regularRounds` does not exist before the fix. */
private val regularRounds: Int get() = 2 * bugTable.roundsToWin - 1
private val roundTicks: Int get() = bugTable.roundSeconds * bugTable.ticksPerSecond

private val noInput: Map<Side, List<Action>> = emptyMap()
private val punchA: Map<Side, List<Action>> = mapOf(Side.A to listOf(Action.Attack(AttackKind.PUNCH)))

private fun plainFighter(
    health: Int,
    pool: Int,
) = FighterInit.fresh(FighterStats(health, 0, 0, 0), pool, null)

/** Steps with [input] while the Match is in [phase], for at most [limit] ticks, so no loop can run forever. */
private fun CombatEngine.stepWhile(
    start: MatchState,
    phase: MatchPhase,
    limit: Int,
    input: (MatchState) -> Map<Side, List<Action>>,
): MatchState =
    generateSequence(start) { s -> if (s.phase == phase) step(s, input(s)) else null }
        .take(limit + 1)
        .last()

/**
 * Bug condition exploration for the fight-energy-actions-fix spec (Property 1: per-round energy allocation and the
 * sudden-death exit). Every case encodes the fixed behavior, so it fails on the unfixed engine and passes once the
 * fix is in. Values below use the bundled `combat.json`: 3 regular rounds, punch cost 2, 1800-tick rounds, a
 * 60-tick round break, start gap 100 and punch reach 48, so punches from the start positions always miss.
 *
 * Counterexamples observed on the unfixed engine:
 * - Round 2 at zero: pool A 6 and pool B 0 (shrunk from 214 and 223). Round 1 spent the whole pool on three missed
 *   punches, so round 2 started with energy 0 instead of 0 + 2, and the round-2 punch emitted only
 *   `InsufficientEnergy(A)` and no `AttackStarted(A, PUNCH)`.
 * - Round 1 allocation: pool 3 (shrunk from 175) opened round 1 with 3 instead of 1, and pool 20 opened it with 20
 *   instead of 8. Round 1 receives the whole pool.
 * - Sudden death refill: pool 30, equal health 1 (shrunk from 172), 4 spent on two missed punches in round 1. Sudden
 *   death started with 26, the whole unspent pool, instead of 10 - 4 + 10 = 16.
 * - Stuck sudden death: pools 0 and 0, equal health 1 (shrunk from 50), no inputs. After round 1, the break and
 *   `roundBreakTicks + 1` more ticks the Match was still in `SUDDEN_DEATH` (62 states in that phase), no
 *   `MatchEnded` was emitted, and `endRoundIfDone` has no branch that could ever end it.
 * - Dash (not tested here, because `Action.Dash` does not exist before the fix): a double tap sent as raw
 *   `Action.Move(LEFT)`, three empty ticks, `Action.Move(LEFT)` moved Fighter A from x 70 to 68 and then to 66,
 *   two walking steps of 2 px (4 px in total), with energy unchanged at 30 and no event. The same sequence to the
 *   right moved it from 70 to 74. The fixed engine dashes 48 px over 8 ticks for a cost of 2.
 */
class FightEnergyBugConditionTest :
    FunSpec({
        val engine = CombatEngine(bugTable, bugGame.fighters)

        test("Property 1 (round 2 at zero): round 2 starts with the leftover plus one share, and a punch starts") {
            val rounds = regularRounds
            checkAll(
                bugConfig,
                Arb.int(rounds * bugTable.punch.energyCost..600),
                Arb.int(0..600),
            ) { poolA, poolB ->
                val start = engine.newMatch(plainFighter(100, poolA), plainFighter(50, poolB))
                val roundOneOver = engine.stepWhile(start, MatchPhase.ROUND, roundTicks) { punchA }
                roundOneOver.phase shouldBe MatchPhase.ROUND_BREAK
                roundOneOver.roundWinsA shouldBe 1
                // B keeps its health, so every punch from the start gap missed.
                roundOneOver.b.health shouldBe 50
                val leftover = roundOneOver.a.energy
                val roundTwo =
                    engine.stepWhile(roundOneOver, MatchPhase.ROUND_BREAK, bugTable.roundBreakTicks) { noInput }
                roundTwo.phase shouldBe MatchPhase.ROUND
                roundTwo.round shouldBe 2
                val punched = engine.step(roundTwo, punchA)
                withClue("pool $poolA, round-1 leftover $leftover, round-2 energy ${roundTwo.a.energy}") {
                    assertSoftly {
                        roundTwo.a.energy shouldBe leftover + poolA / rounds
                        punched.events shouldContain CombatEvent.AttackStarted(Side.A, AttackKind.PUNCH)
                        punched.events shouldNotContain CombatEvent.InsufficientEnergy(Side.A)
                    }
                }
            }
        }

        test("Property 1 (round 1 allocation): round 1 opens with one share plus the remainder") {
            val rounds = regularRounds
            checkAll(bugConfig, Arb.int(rounds..600)) { pool ->
                val start = engine.newMatch(plainFighter(100, pool), plainFighter(100, pool))
                withClue("pool $pool") {
                    start.a.energy shouldBe pool / rounds + pool % rounds
                    start.b.energy shouldBe pool / rounds + pool % rounds
                }
            }
        }

        test("Property 1 (round 1 allocation): a pool of 20 opens round 1 with 8") {
            val start = engine.newMatch(plainFighter(100, 20), plainFighter(100, 20))
            withClue("pool 20 over $regularRounds regular rounds") { start.a.energy shouldBe 8 }
        }

        test("Property 1 (sudden death refill): sudden death starts with the tied round's leftover plus one share") {
            val rounds = regularRounds
            val pool = 30
            val spend = 2 * bugTable.punch.energyCost
            val opening = pool / rounds + pool % rounds
            checkAll(bugConfig, Arb.int(1..200)) { health ->
                val start = engine.newMatch(plainFighter(health, pool), plainFighter(health, pool))
                val roundStartEnergy = start.a.energy
                val tied =
                    engine.stepWhile(start, MatchPhase.ROUND, roundTicks) { s ->
                        if (roundStartEnergy - s.a.energy < spend) punchA else noInput
                    }
                tied.phase shouldBe MatchPhase.ROUND_BREAK
                (tied.roundWinsA to tied.roundWinsB) shouldBe (0 to 0)
                (roundStartEnergy - tied.a.energy) shouldBe spend
                val suddenDeath =
                    engine.stepWhile(tied, MatchPhase.ROUND_BREAK, bugTable.roundBreakTicks) { noInput }
                suddenDeath.phase shouldBe MatchPhase.SUDDEN_DEATH
                withClue("health $health, pool $pool, spent $spend in round 1") {
                    // 10 - 4 + 10 = 16 with the bundled table.
                    suddenDeath.a.energy shouldBe opening - spend + pool / rounds
                }
            }
        }

        test("Property 1 (stuck sudden death): sudden death with no affordable attack ends the Match") {
            val total = roundTicks + bugTable.roundBreakTicks + bugTable.roundBreakTicks + 1
            checkAll(bugConfig, Arb.int(1..200)) { health ->
                val start = engine.newMatch(plainFighter(health, 0), plainFighter(health, 0))
                val states = (1..total).runningFold(start) { s, _ -> engine.step(s, noInput) }
                states.any { it.phase == MatchPhase.SUDDEN_DEATH } shouldBe true
                val suddenDeathTicks = states.count { it.phase == MatchPhase.SUDDEN_DEATH }
                withClue("health $health, $suddenDeathTicks ticks in SUDDEN_DEATH, last phase ${states.last().phase}") {
                    assertSoftly {
                        states.last().phase shouldBe MatchPhase.MATCH_END
                        states.flatMap { it.events }.any { it is CombatEvent.MatchEnded } shouldBe true
                    }
                }
            }
        }
    })
