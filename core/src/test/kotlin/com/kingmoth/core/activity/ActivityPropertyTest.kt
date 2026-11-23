package com.kingmoth.core.activity

import com.kingmoth.core.config.BundledConfig
import com.kingmoth.core.config.ConfigLoadResult
import com.kingmoth.core.config.GameConfig
import com.kingmoth.core.config.GoalKind
import com.kingmoth.core.model.Exercise
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.types.shouldBeInstanceOf
import io.kotest.property.Arb
import io.kotest.property.PropTestConfig
import io.kotest.property.arbitrary.arbitrary
import io.kotest.property.arbitrary.boolean
import io.kotest.property.arbitrary.double
import io.kotest.property.arbitrary.element
import io.kotest.property.arbitrary.enum
import io.kotest.property.arbitrary.int
import io.kotest.property.arbitrary.list
import io.kotest.property.arbitrary.long
import io.kotest.property.arbitrary.map
import io.kotest.property.arbitrary.set
import io.kotest.property.checkAll
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.abs

private val game: GameConfig by lazy { (BundledConfig.load() as ConfigLoadResult.Loaded).config }
private val config = PropTestConfig(iterations = 200)
private val limits get() = game.activity.run

/** A walk north in steps of a few meters per second, with optional spikes, gaps and mock fixes. */
private val runArb =
    arbitrary {
        val count = Arb.int(2..120).bind()
        var t = 0L
        var lat = 6.5
        List(count) {
            val spike = Arb.int(0..30).bind() == 0
            val gap = Arb.int(0..40).bind() == 0
            t += if (gap) Arb.long(10_001L..30_000L).bind() else Arb.long(500L..2_000L).bind()
            lat += if (spike) 0.01 else Arb.double(0.0, 0.00003, includeNaNs = false).bind()
            LocationFix(t, lat, 3.4, Arb.double(3.0, 20.0, includeNaNs = false).bind(), Arb.int(0..60).bind() == 0)
        }
    }

class ActivityPropertyTest :
    FunSpec({
        // Feature: kingmoth, Property 48: Run plausibility
        test("Property 48: distance sums only plausible segments, and verification follows mock and step rules") {
            checkAll(config, runArb, Arb.long(0L..20_000L)) { fixes, steps ->
                val eval = RunPlausibility.evaluate(fixes, steps, limits)
                var expected = 0.0
                fixes.zipWithNext().forEach { (a, b) ->
                    val dt = b.timeMs - a.timeMs
                    val d = RunPlausibility.distanceMeters(a, b)
                    val ok = dt in 1..limits.maxFixGapMs && d / (dt / 1000.0) <= limits.maxRunSpeedMps
                    if (ok && b.accuracyMeters <= limits.maxFixAccuracyMeters) expected += d
                }
                eval.distanceMeters shouldBe expected.toLong()
                if (fixes.any { it.isMock }) eval.problem shouldBe RunProblem.MockLocation
                if (eval.verified) {
                    val ratio = steps.toDouble() / eval.distanceMeters
                    (ratio in limits.minStepsPerMeter..limits.maxStepsPerMeter) shouldBe true
                }
                RunPlausibility.evaluate(fixes, steps, limits) shouldBe eval
                RunPlausibility.evaluate(fixes, null, limits).verified shouldBe false
            }
        }

        // Feature: kingmoth, Property 49: Daily bonus evaluation and revocation
        test("Property 49: Rejuvenation and the Nutrition_Bonus follow their totals after any edit") {
            checkAll(
                config,
                Arb.list(Arb.int(1..1500), 0..15),
                Arb.int(946..5915),
                Arb.int(0..14),
            ) { entries, target, drop ->
                DailyBonusEvaluator.rejuvenation(entries, target) shouldBe (entries.sum() >= target)
                val edited = entries.filterIndexed { i, _ -> i != drop }
                DailyBonusEvaluator.rejuvenation(edited, target) shouldBe (edited.sum() >= target)
            }
            val t = game.nutrition.tolerances
            checkAll(config, Arb.int(1000..4000), Arb.int(-30..30)) { kcalGoal, deltaPct ->
                val goals = Nutrients(kcalGoal, 150, 250, 70)
                val totals = goals.copy(kcal = kcalGoal + kcalGoal * deltaPct / 100)
                val within = abs(totals.kcal - kcalGoal) * 100L <= kcalGoal.toLong() * t.caloriesPct
                DailyBonusEvaluator.nutrition(totals, goals, t) shouldBe within
            }
        }

        // Feature: kingmoth, Property 50: Unit conversion round trip
        test("Property 50: milliliters to fluid ounces and back stays within 1 ml") {
            checkAll(config, Arb.int(0..10_000)) { ml ->
                (abs(NutrientMath.flOzToMl(NutrientMath.mlToFlOz(ml)) - ml) <= 1) shouldBe true
            }
        }

        // Feature: kingmoth, Property 51: Daily_Challenge rotation
        test("Property 51: the same date gives the same challenge and consecutive days differ") {
            checkAll(config, Arb.long(-20_000L..60_000L)) { epochDay ->
                val day = LocalDate.ofEpochDay(epochDay)
                val today = ChallengeRotation.forDate(day, game.challenges)
                today shouldBe ChallengeRotation.forDate(day, game.challenges)
                today.size shouldBe game.challenges.exercisesPerDay
                val tomorrow = ChallengeRotation.forDate(day.plusDays(1), game.challenges)
                (today.map { it.exercise }.toSet() != tomorrow.map { it.exercise }.toSet()) shouldBe true
            }
        }

        // Feature: kingmoth, Property 52: Daily_Challenge completion
        test("Property 52: complete exactly when every target is met by that day's records") {
            checkAll(
                config,
                Arb.long(0L..40_000L),
                Arb.map(Arb.enum<Exercise>(), Arb.long(0L..100L)),
                Arb.map(
                    Arb.enum<Exercise>(),
                    Arb.long(
                        0L..120L,
                    ),
                ),
            ) { day, reps, holds ->
                val challenge = ChallengeRotation.forDate(LocalDate.ofEpochDay(day), game.challenges)
                val expected =
                    challenge.all { target ->
                        target.reps?.let { (reps[target.exercise] ?: 0) >= it }
                            ?: ((holds[target.exercise] ?: 0) >= checkNotNull(target.holdSeconds))
                    }
                ChallengeRotation.completed(challenge, reps, holds) shouldBe expected
            }
        }

        // Feature: kingmoth, Property 53: Streak
        test("Property 53: the streak is the run of qualifying days ending today or yesterday") {
            checkAll(config, Arb.set(Arb.int(0..40), 0..40), Arb.int(0..40)) { offsets, todayOffset ->
                val base = LocalDate.of(2026, 1, 1)
                val days = offsets.map { base.plusDays(it.toLong()) }.toSet()
                val today = base.plusDays(todayOffset.toLong())
                var expected = 0
                var d = if (today in days) today else today.minusDays(1)
                while (d in days) {
                    expected++
                    d = d.minusDays(1)
                }
                StreakCalculator.streak(days, today) shouldBe expected
                if (today !in days && today.minusDays(1) !in days) StreakCalculator.streak(days, today) shouldBe 0
            }
        }

        // Feature: kingmoth, Property 54: Goal validation
        test("Property 54: a goal is accepted exactly inside its configured range") {
            checkAll(config, Arb.enum<GoalKind>(), Arb.long(-100L..200_000L)) { kind, value ->
                val range = game.goals.ranges.getValue(kind)
                GoalValidator.valid(kind, value, game.goals) shouldBe (value in range.min..range.max)
            }
        }

        // Feature: kingmoth, Property 55: History aggregation
        test("Property 55: buckets sum the records whose local date falls in them, each record exactly once") {
            val zones = listOf("UTC", "Africa/Lagos", "America/Los_Angeles", "Asia/Tokyo").map { ZoneId.of(it) }
            checkAll(
                config,
                Arb.list(
                    arbitrary {
                        DatedValue(
                            Instant.ofEpochSecond(Arb.long(1_700_000_000L..1_800_000_000L).bind()),
                            Arb
                                .long(
                                    0L..10_000L,
                                ).bind(),
                        )
                    },
                    0..60,
                ),
                Arb.element(zones),
                Arb.enum<HistoryAggregator.Bucket>(),
            ) { values, zone, bucket ->
                val buckets = HistoryAggregator.aggregate(values, zone, bucket)
                buckets.values.sum() shouldBe values.sumOf { it.amount }
                buckets.forEach { (start, sum) ->
                    sum shouldBe
                        values
                            .filter {
                                HistoryAggregator.start(
                                    it.at.atZone(zone).toLocalDate(),
                                    bucket,
                                ) == start
                            }.sumOf { it.amount }
                }
            }
        }

        // Feature: kingmoth, Property 56: Nutrient scaling
        test("Property 56: nutrients scale linearly with grams, rounded, never negative") {
            checkAll(
                config,
                Arb.double(0.0, 900.0, includeNaNs = false),
                Arb.int(0..2000),
                Arb.boolean(),
            ) { kcal, grams, _ ->
                val scaled = NutrientMath.scale(NutrientsPer100g(kcal, kcal / 10, kcal / 5, kcal / 20), grams)
                (abs(scaled.kcal - kcal * grams / 100.0) <= 0.5 + 1e-9) shouldBe true
                (scaled.kcal >= 0) shouldBe true
            }
            NutrientMath.scale(NutrientsPer100g(-5.0, 1.0, 1.0, 1.0), 100).kcal shouldBe 0
            RunPlausibility.evaluate(emptyList(), 10, limits).problem.shouldBeInstanceOf<RunProblem.NoDistance>()
        }
    })
