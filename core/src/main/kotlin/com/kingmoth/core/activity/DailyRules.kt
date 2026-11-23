package com.kingmoth.core.activity

import com.kingmoth.core.combat.SplitMix64
import com.kingmoth.core.config.ChallengeRotationConfig
import com.kingmoth.core.config.ExerciseTarget
import com.kingmoth.core.config.GoalKind
import com.kingmoth.core.config.GoalsConfig
import com.kingmoth.core.config.NutrientTolerances
import com.kingmoth.core.model.Exercise
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.TemporalAdjusters
import kotlin.math.roundToInt
import kotlin.math.roundToLong

/** Calories and macronutrients for one food entry or one day. */
public data class Nutrients(
    val kcal: Int,
    val proteinG: Int,
    val carbsG: Int,
    val fatG: Int,
) {
    /** The sum of two amounts. */
    public operator fun plus(other: Nutrients): Nutrients =
        Nutrients(kcal + other.kcal, proteinG + other.proteinG, carbsG + other.carbsG, fatG + other.fatG)

    public companion object {
        /** Nothing eaten. */
        public val ZERO: Nutrients = Nutrients(0, 0, 0, 0)
    }
}

/** Nutrient values per 100 g from a data source. */
public data class NutrientsPer100g(
    val kcal: Double,
    val proteinG: Double,
    val carbsG: Double,
    val fatG: Double,
)

/** Water, food and challenge bonus decisions for one Calendar_Day. */
public object DailyBonusEvaluator {
    private const val PERCENT = 100

    /** Rejuvenation is active when the day's water total reaches the Hydration_Target. */
    public fun rejuvenation(
        entriesMl: List<Int>,
        targetMl: Int,
    ): Boolean = entriesMl.sum() >= targetMl

    /** The Nutrition_Bonus is active when every daily total is within its tolerance of its goal. */
    public fun nutrition(
        totals: Nutrients,
        goals: Nutrients,
        tolerances: NutrientTolerances,
    ): Boolean =
        within(totals.kcal, goals.kcal, tolerances.caloriesPct) &&
            within(totals.proteinG, goals.proteinG, tolerances.proteinPct) &&
            within(totals.carbsG, goals.carbsG, tolerances.carbsPct) &&
            within(totals.fatG, goals.fatG, tolerances.fatPct)

    private fun within(
        value: Int,
        goal: Int,
        pct: Int,
    ): Boolean = kotlin.math.abs(value - goal).toLong() * PERCENT <= goal.toLong() * pct
}

/** The Daily_Challenge for each Calendar_Day. */
public object ChallengeRotation {
    /**
     * The challenge for [date]: a window of `exercisesPerDay` consecutive entries in a fixed shuffled order of the
     * pool, starting at `epochDay * stride mod n`. The stride is coprime with the pool size and not 0, so
     * consecutive days start at different offsets, and because the pool is larger than the window, windows at
     * different offsets never hold the same set. The same date and configuration always give the same challenge.
     */
    public fun forDate(
        date: LocalDate,
        rules: ChallengeRotationConfig,
    ): List<ExerciseTarget> {
        val n = rules.pool.size
        val order = shuffle(rules.pool, SplitMix64(n.toLong()))
        val offset = Math.floorMod(date.toEpochDay() * stride(n), n.toLong()).toInt()
        return (0 until rules.exercisesPerDay).map { order[(offset + it) % n] }
    }

    /** The largest step below [n] that shares no factor with it, so offsets cycle through every position. */
    private fun stride(n: Int): Long = (n - 1 downTo 1).first { gcd(it, n) == 1 }.toLong()

    private tailrec fun gcd(
        a: Int,
        b: Int,
    ): Int = if (b == 0) a else gcd(b, a % b)

    private fun <T> shuffle(
        items: List<T>,
        rng: SplitMix64,
    ): List<T> {
        val result = items.toMutableList()
        var r = rng
        for (i in result.indices.reversed()) {
            val (j, next) = r.nextInt(i + 1)
            r = next
            val tmp = result[i]
            result[i] = result[j]
            result[j] = tmp
        }
        return result
    }

    /** Whether one day's Camera_Verified Reps and Hold_Time meet every target of [challenge]. */
    public fun completed(
        challenge: List<ExerciseTarget>,
        repsByExercise: Map<Exercise, Long>,
        holdSecondsByExercise: Map<Exercise, Long>,
    ): Boolean =
        challenge.all { target ->
            val reps = target.reps
            val hold = target.holdSeconds
            when {
                reps != null -> (repsByExercise[target.exercise] ?: 0) >= reps
                hold != null -> (holdSecondsByExercise[target.exercise] ?: 0) >= hold
                else -> false
            }
        }
}

/** The Streak of consecutive days with Qualifying_Activity. */
public object StreakCalculator {
    /** The run of qualifying days ending today, or yesterday when today has no activity yet; 0 otherwise. */
    public fun streak(
        qualifyingDays: Set<LocalDate>,
        today: LocalDate,
    ): Int {
        val end = if (today in qualifyingDays) today else today.minusDays(1)
        var day = end
        var count = 0
        while (day in qualifyingDays) {
            count++
            day = day.minusDays(1)
        }
        return count
    }
}

/** Goal range checks. */
public object GoalValidator {
    /** Whether [value] is allowed for [kind]. */
    public fun valid(
        kind: GoalKind,
        value: Long,
        goals: GoalsConfig,
    ): Boolean {
        val range = goals.ranges.getValue(kind)
        return value in range.min..range.max
    }
}

/** A dated amount for history charts, for example run meters or kilocalories. */
public data class DatedValue(
    val at: Instant,
    val amount: Long,
)

/** History bucketing by Calendar_Day, ISO week and calendar month in the player's time zone. */
public object HistoryAggregator {
    /** The bucket kinds the charts support. */
    public enum class Bucket {
        DAY,
        WEEK,
        MONTH,
    }

    /** Sums values into buckets keyed by the first day of each bucket. */
    public fun aggregate(
        values: List<DatedValue>,
        zone: ZoneId,
        bucket: Bucket,
    ): Map<LocalDate, Long> =
        values
            .groupBy { start(it.at.atZone(zone).toLocalDate(), bucket) }
            .mapValues { (_, items) -> items.sumOf { it.amount } }

    /** The first day of the bucket that contains [date]. Weeks run Monday to Sunday. */
    public fun start(
        date: LocalDate,
        bucket: Bucket,
    ): LocalDate =
        when (bucket) {
            Bucket.DAY -> date
            Bucket.WEEK -> date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
            Bucket.MONTH -> date.withDayOfMonth(1)
        }
}

/** Nutrient scaling and unit conversion. */
public object NutrientMath {
    private const val GRAMS_PER_100 = 100.0

    /** Milliliters in one US fluid ounce. */
    public const val ML_PER_US_FL_OZ: Double = 29.5735295625

    /** Nutrients for [grams] of a food, from its per-100 g values, rounded to whole units and never negative. */
    public fun scale(
        per100g: NutrientsPer100g,
        grams: Int,
    ): Nutrients {
        require(grams >= 0) { "an eaten amount is never negative" }

        fun part(value: Double) = (value.coerceAtLeast(0.0) * grams / GRAMS_PER_100).roundToInt()
        return Nutrients(part(per100g.kcal), part(per100g.proteinG), part(per100g.carbsG), part(per100g.fatG))
    }

    /** Fluid ounces for display. */
    public fun mlToFlOz(ml: Int): Double = ml / ML_PER_US_FL_OZ

    /** Milliliters for storage, rounded to the nearest milliliter. */
    public fun flOzToMl(flOz: Double): Int = (flOz * ML_PER_US_FL_OZ).roundToLong().toInt()
}
