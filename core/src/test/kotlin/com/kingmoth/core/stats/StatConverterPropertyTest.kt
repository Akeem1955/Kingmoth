package com.kingmoth.core.stats

import com.kingmoth.core.model.Exercise
import com.kingmoth.core.model.Rational
import com.kingmoth.core.model.Stat
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.ints.shouldBeLessThanOrEqual
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import io.kotest.property.Arb
import io.kotest.property.PropTestConfig
import io.kotest.property.arbitrary.enum
import io.kotest.property.arbitrary.int
import io.kotest.property.arbitrary.long
import io.kotest.property.checkAll

private val config = PropTestConfig(iterations = 200)

private fun expectedStat(
    reps: RepCounts,
    stat: Stat,
    cap: Int,
): Int {
    val sum =
        reps.byExercise.entries.sumOf { (exercise, count) ->
            val conversion = table.exercises.getValue(exercise)
            if (conversion.stat == stat) conversion.perRep.floorTimes(count) else 0L
        }
    return minOf(sum, cap.toLong()).toInt()
}

class StatConverterPropertyTest :
    FunSpec({
        // Feature: kingmoth, Property 1: Stat derivation formula
        test("Property 1: each stat is the capped sum of floor(count x multiplier) over its exercises") {
            checkAll(config, Arb.repCounts()) { reps ->
                val derived = StatConverter.derive(PoolInput.Tournament(reps), table).ok()
                derived.stats.health shouldBe expectedStat(reps, Stat.HEALTH, table.healthCap)
                derived.stats.armor shouldBe expectedStat(reps, Stat.ARMOR, table.armorCap)
                derived.stats.attack shouldBe expectedStat(reps, Stat.ATTACK, table.attackCap)
                derived.energy shouldBe
                    minOf(table.energyPerRep.floorTimes(reps.total), table.baseEnergyCap.toLong()).toInt()
            }
            StatConverter.derive(PoolInput.Tournament(RepCounts.NONE), table).ok() shouldBe
                Derived(FighterStats.ZERO, 0, table.baseEnergyCap)
        }

        test("Property 1: unverified Reps do not change the result") {
            checkAll(config, Arb.repCounts(200), Arb.repCounts(200)) { verified, unverified ->
                var id = 0

                fun records(
                    counts: RepCounts,
                    isVerified: Boolean,
                ) = counts.byExercise.flatMap { (exercise, count) ->
                    List(count.toInt()) { RepRecord("r${id++}", exercise, 0, 0, isVerified, RepScope.Lifetime) }
                }
                val all = records(verified, true) + records(unverified, false)
                val fromAll = StatConverter.derive(PoolInput.Tournament(RepPools.lifetime(all)), table)
                val fromVerified =
                    StatConverter.derive(
                        PoolInput.Tournament(RepPools.count(records(verified, true))),
                        table,
                    )
                fromAll shouldBe fromVerified
            }
        }

        // Feature: kingmoth, Property 2: Stat derivation is order and time independent
        test("Property 2: shuffling and re-timestamping records gives identical stats") {
            checkAll(config, Arb.repCounts(100), Arb.long(), Arb.long()) { counts, seed, shift ->
                val records =
                    counts.byExercise.flatMap { (exercise, count) ->
                        List(
                            count.toInt(),
                        ) { i -> RepRecord("$exercise-$i", exercise, i.toLong(), 0, true, RepScope.Lifetime) }
                    }
                val shuffled =
                    records.shuffled(kotlin.random.Random(seed)).map {
                        it.copy(
                            timestampMs =
                                it.timestampMs + shift,
                        )
                    }
                StatConverter.derive(PoolInput.Tournament(RepPools.lifetime(records)), table) shouldBe
                    StatConverter.derive(PoolInput.Tournament(RepPools.lifetime(shuffled)), table)
            }
        }

        // Feature: kingmoth, Property 3: Invalid conversion table is rejected
        test("Property 3: a table with a missing or negative value is rejected") {
            checkAll(config, Arb.enum<Exercise>(), Arb.int(0..4), Arb.long(-1000L..-1L)) { exercise, kind, negative ->
                val broken =
                    when (kind) {
                        0 -> table.copy(exercises = table.exercises - exercise)
                        1 ->
                            table.copy(
                                exercises =
                                    table.exercises +
                                        (
                                            exercise to
                                                table.exercises.getValue(exercise).copy(perRep = Rational.of(negative))
                                        ),
                            )
                        2 -> table.copy(energyPerRep = Rational.of(negative))
                        3 -> table.copy(healthCap = negative.toInt())
                        else -> table.copy(selfReportedCapFraction = Rational.of(1 - negative))
                    }
                StatConverter
                    .derive(
                        PoolInput.Tournament(RepCounts.NONE),
                        broken,
                    ).shouldBeInstanceOf<ConversionResult.Rejected>()
            }
        }

        // Feature: kingmoth, Property 4: Caterpillar size is monotone and bounded
        test("Property 4: caterpillar size is bounded, exact at both ends and never decreasing") {
            checkAll(config, Arb.int(1..10_000), Arb.int(0..10_000), Arb.int(0..10_000)) { cap, a, b ->
                val (low, high) = minOf(a, b) to maxOf(a, b)
                val sLow = StatConverter.caterpillarScale(low, cap, 0.2, 1.0)
                val sHigh = StatConverter.caterpillarScale(high, cap, 0.2, 1.0)
                (sLow in 0.2..1.0 && sHigh in 0.2..1.0) shouldBe true
                (sLow <= sHigh) shouldBe true
                StatConverter.caterpillarScale(0, cap, 0.2, 1.0) shouldBe 0.2
                StatConverter.caterpillarScale(cap, cap, 0.2, 1.0) shouldBe 1.0
            }
        }

        // Feature: kingmoth, Property 5: Zero-health fighter cannot enter a Match
        test("Property 5: entry is allowed exactly when health is above 0") {
            checkAll(config, Arb.int(0..500), Arb.int(0..50), Arb.int(0..50)) { health, armor, attack ->
                val stats = FighterStats(health, armor, attack, 0)
                StatConverter.canEnter(stats) shouldBe (health > 0)
            }
        }

        // Feature: kingmoth, Property 45: Mode pool isolation
        test("Property 45: runs and bonuses never change Tournament or Duel pools") {
            checkAll(config, Arb.repCounts(), Arb.runTotals(), Arb.dailyBonuses()) { reps, runs, bonuses ->
                val tournament = StatConverter.derive(PoolInput.Tournament(reps), table)
                val duel = StatConverter.derive(PoolInput.Duel(reps), table)
                val lifetimeNoExtras =
                    StatConverter
                        .derive(
                            PoolInput.Lifetime(reps, RunTotals.NONE, DailyBonuses.NONE),
                            table,
                        ).ok()
                tournament.ok().stats shouldBe lifetimeNoExtras.stats.copy(stamina = 0)
                duel shouldBe tournament
                // The lifetime pool does react to the same extras, which the Tournament input cannot even carry.
                val lifetime = StatConverter.derive(PoolInput.Lifetime(reps, runs, bonuses), table).ok()
                (lifetime.energyCap >= tournament.ok().energyCap) shouldBe true
            }
        }

        // Feature: kingmoth, Property 46: Self_Reported effects are capped
        test("Property 46: Rejuvenation and Nutrition_Bonus add at most floor(verified x fraction) per stat") {
            checkAll(config, Arb.repCounts(), Arb.dailyBonuses()) { reps, bonuses ->
                val verified = StatConverter.derive(PoolInput.Tournament(reps), table).ok().stats
                val added = StatConverter.selfReportedAdditions(verified, bonuses, table)
                added.health shouldBeLessThanOrEqual
                    table.selfReportedCapFraction.floorTimes(verified.health.toLong()).toInt()
                added.armor shouldBeLessThanOrEqual
                    table.selfReportedCapFraction.floorTimes(verified.armor.toLong()).toInt()
                added.attack shouldBeLessThanOrEqual
                    table.selfReportedCapFraction.floorTimes(verified.attack.toLong()).toInt()
            }
            checkAll(config, Arb.long(0L..50L)) { extra ->
                val broken = table.copy(selfReportedCapFraction = Rational.of(1 + extra))
                StatConverter
                    .derive(
                        PoolInput.Tournament(RepCounts.NONE),
                        broken,
                    ).shouldBeInstanceOf<ConversionResult.Rejected>()
            }
        }

        // Feature: kingmoth, Property 47: Stamina and energy cap
        test("Property 47: Stamina follows the formula and raises the energy cap") {
            checkAll(config, Arb.repCounts(), Arb.runTotals()) { reps, runs ->
                val derived = StatConverter.derive(PoolInput.Lifetime(reps, runs, DailyBonuses.NONE), table).ok()
                val perMeter = Rational.of(table.staminaPerKm.numerator, table.staminaPerKm.denominator * 1000)
                val expected =
                    minOf(
                        table.staminaCap.toLong(),
                        perMeter.floorTimes(runs.verifiedMeters) +
                            table.runChallengeStamina.toLong() * runs.completedRunChallenges,
                    ).toInt()
                derived.stats.stamina shouldBe expected
                derived.energyCap shouldBe
                    table.baseEnergyCap + table.energyCapPerStamina.floorTimes(expected.toLong()).toInt()
                (derived.energy <= derived.energyCap) shouldBe true
                StatConverter.derive(PoolInput.CampaignDay(reps, runs, DailyBonuses.NONE), table).ok() shouldBe derived
            }
            StatConverter
                .derive(
                    PoolInput.Lifetime(RepCounts.NONE, RunTotals.NONE, DailyBonuses.NONE),
                    table,
                ).ok()
                .stats.stamina shouldBe
                0
        }
    })
