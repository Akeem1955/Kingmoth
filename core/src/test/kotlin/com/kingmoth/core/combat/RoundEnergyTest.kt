package com.kingmoth.core.combat

import com.kingmoth.core.config.BundledConfig
import com.kingmoth.core.config.ConfigLoadResult
import com.kingmoth.core.config.DashDef
import com.kingmoth.core.stats.FighterStats
import io.kotest.assertions.withClue
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.property.Arb
import io.kotest.property.PropTestConfig
import io.kotest.property.arbitrary.int
import io.kotest.property.checkAll

private val energyGame by lazy { (BundledConfig.load() as ConfigLoadResult.Loaded).config }
private val energyConfig = PropTestConfig(iterations = 100)

/** Unit tests for [RoundEnergy] and [DashArc] (fight-energy-actions-fix spec, task 3.2). */
class RoundEnergyTest :
    FunSpec({
        val table = energyGame.combat
        val rounds = table.regularRounds
        val engine = CombatEngine(table, energyGame.fighters)

        fun opened(pool: Int) =
            engine.newMatch(
                FighterInit.fresh(FighterStats(100, 0, 0, 0), pool, null),
                FighterInit.fresh(FighterStats(100, 0, 0, 0), pool, null),
            )

        test("regularRounds is 2 × roundsToWin − 1") {
            rounds shouldBe 2 * table.roundsToWin - 1
        }

        test("share and opening split pools 0, 1, 2, 3, 20, 21 and 30 over the bundled regular rounds") {
            listOf(0, 1, 2, 3, 20, 21, 30).forEach { pool ->
                val share = RoundEnergy.share(pool, rounds)
                val opening = RoundEnergy.opening(pool, rounds)
                withClue("pool $pool over $rounds regular rounds: share $share, opening $opening") {
                    // The share is the pool over the rounds rounded down, and round 1 also gets the remainder.
                    (share * rounds <= pool && pool < (share + 1) * rounds) shouldBe true
                    opening shouldBe share + (pool - share * rounds)
                    opening + (rounds - 1) * share shouldBe pool
                    if (pool < rounds) (share to opening) shouldBe (0 to pool)
                }
            }
        }

        test("the design's worked examples hold with the bundled three regular rounds") {
            rounds shouldBe 3
            // Pool to (share, opening).
            val expected =
                mapOf(
                    0 to (0 to 0),
                    1 to (0 to 1),
                    2 to (0 to 2),
                    3 to (1 to 1),
                    20 to (6 to 8),
                    21 to (7 to 7),
                    30 to (10 to 10),
                )
            expected.forEach { (pool, shareAndOpening) ->
                withClue("pool $pool") {
                    (RoundEnergy.share(pool, rounds) to RoundEnergy.opening(pool, rounds)) shouldBe shareAndOpening
                }
            }
        }

        test("release adds the next share to the leftover and uses the share up") {
            val f = opened(20).a.copy(energy = 5)
            f.unreleasedShares shouldBe rounds - 1
            val released = RoundEnergy.release(f)
            released.energy shouldBe 5 + f.roundShare
            released.unreleasedShares shouldBe f.unreleasedShares - 1
            released.remainingPool shouldBe f.remainingPool
        }

        test("release with no unreleased share leaves the Fighter unchanged") {
            val drained = (1 until rounds).fold(opened(30).a) { f, _ -> RoundEnergy.release(f) }
            drained.unreleasedShares shouldBe 0
            drained.energy shouldBe 30
            RoundEnergy.release(drained) shouldBe drained
        }

        test("opening plus every released share is the whole pool, for any pool") {
            checkAll(energyConfig, Arb.int(0..600)) { pool ->
                val start = opened(pool).a
                start.energy shouldBe RoundEnergy.opening(pool, rounds)
                start.remainingPool shouldBe pool
                val states = (1..rounds).runningFold(start) { f, _ -> RoundEnergy.release(f) }
                states.forEach { it.remainingPool shouldBe pool }
                states.last().energy shouldBe pool
            }
        }

        test("the bundled dash steps add up to the dash distance") {
            val dash = table.dash
            val steps = (0 until dash.durationTicks).map { DashArc.step(it, dash) }
            steps.sum() shouldBe dash.distance
            steps.all { it >= 0 } shouldBe true
        }

        test("dash steps add up to the distance and differ by at most 1 pixel, for any distance and duration") {
            checkAll(energyConfig, Arb.int(1..table.arenaWidth), Arb.int(1..60)) { distance, duration ->
                val dash = DashDef(distance, duration, table.dash.energyCost, table.dash.doubleTapWindowTicks)
                val steps = (0 until duration).map { DashArc.step(it, dash) }
                steps.sum() shouldBe distance
                (steps.max() - steps.min() <= 1) shouldBe true
            }
        }
    })
