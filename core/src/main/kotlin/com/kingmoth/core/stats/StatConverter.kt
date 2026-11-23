package com.kingmoth.core.stats

import com.kingmoth.core.config.ConversionTable
import com.kingmoth.core.config.FieldProblem
import com.kingmoth.core.model.Exercise
import com.kingmoth.core.model.Rational
import com.kingmoth.core.model.Stat

/** Verified Rep counts per Supported_Exercise. Unverified Reps never reach this type. */
public data class RepCounts(
    val byExercise: Map<Exercise, Long>,
) {
    init {
        require(byExercise.values.all { it >= 0 }) { "Rep counts must not be negative" }
    }

    /** The total Rep count across all exercises. */
    public val total: Long get() = byExercise.values.sum()

    public companion object {
        /** No Reps. */
        public val NONE: RepCounts = RepCounts(emptyMap())
    }
}

/** Verified run activity that feeds Stamina. Unverified runs never reach this type. */
public data class RunTotals(
    val verifiedMeters: Long,
    val completedRunChallenges: Int,
) {
    init {
        require(verifiedMeters >= 0 && completedRunChallenges >= 0) { "run totals must not be negative" }
    }

    public companion object {
        /** No runs. */
        public val NONE: RunTotals = RunTotals(0, 0)
    }
}

/** The daily bonuses active for the Calendar_Day a pool is derived for. */
public data class DailyBonuses(
    val rejuvenation: Boolean,
    val nutrition: Boolean,
    val dailyChallenge: Boolean,
) {
    public companion object {
        /** No bonuses. */
        public val NONE: DailyBonuses = DailyBonuses(rejuvenation = false, nutrition = false, dailyChallenge = false)
    }
}

/** The health, armor, attack power and Stamina of a Fighter. */
public data class FighterStats(
    val health: Int,
    val armor: Int,
    val attack: Int,
    val stamina: Int,
) {
    public companion object {
        /** Every Fighter starts here before any activity is applied. */
        public val ZERO: FighterStats = FighterStats(0, 0, 0, 0)
    }
}

/** The result of a derivation: stats, the Energy_Pool and the cap the pool was limited to. */
public data class Derived(
    val stats: FighterStats,
    val energy: Int,
    val energyCap: Int,
)

/**
 * The inputs of one mode's pool. Tournament and Duel inputs have no fields for runs or bonuses, so Modes 1 and 3
 * cannot receive Stamina or Self_Reported effects by construction.
 */
public sealed interface PoolInput {
    /** The Camera_Verified Reps of the pool. */
    public val reps: RepCounts

    /** Mode 1: Camera_Verified Reps inside the Logging_Window. */
    public data class Tournament(
        override val reps: RepCounts,
    ) : PoolInput

    /** Mode 3: Camera_Verified Reps during the Sprint_Timer. */
    public data class Duel(
        override val reps: RepCounts,
    ) : PoolInput

    /** Mode 2: all verified activity plus today's bonuses. */
    public data class Lifetime(
        override val reps: RepCounts,
        val runs: RunTotals,
        val bonuses: DailyBonuses,
    ) : PoolInput

    /** Mode 4: one Calendar_Day's verified activity plus that day's bonuses. */
    public data class CampaignDay(
        override val reps: RepCounts,
        val runs: RunTotals,
        val bonuses: DailyBonuses,
    ) : PoolInput
}

/** The outcome of a derivation. */
public sealed interface ConversionResult {
    /** The derivation succeeded. */
    public data class Ok(
        val derived: Derived,
    ) : ConversionResult

    /** The conversion table is invalid. The caller keeps its previous stats and shows an error. */
    public data class Rejected(
        val problems: List<FieldProblem>,
    ) : ConversionResult
}

/** Converts verified activity into Fighter_Stats and Energy_Pool. Pure and deterministic. */
public object StatConverter {
    private const val PERCENT = 100L
    private const val METERS_PER_KM = 1000L

    /** Derives the stats and Energy_Pool for [input] with [table]. */
    public fun derive(
        input: PoolInput,
        table: ConversionTable,
    ): ConversionResult {
        val problems = table.problems()
        if (problems.isNotEmpty()) return ConversionResult.Rejected(problems)
        val verified = verifiedStats(input.reps, table)
        val energy = table.energyPerRep.floorTimes(input.reps.total)
        val derived =
            when (input) {
                is PoolInput.Tournament, is PoolInput.Duel ->
                    Derived(verified, capped(energy, table.baseEnergyCap.toLong()), table.baseEnergyCap)
                is PoolInput.Lifetime -> withActivity(verified, energy, input.runs, input.bonuses, table)
                is PoolInput.CampaignDay -> withActivity(verified, energy, input.runs, input.bonuses, table)
            }
        return ConversionResult.Ok(derived)
    }

    /** Whether a Fighter with [stats] may enter a Match or Stage. A Fighter with no health may not. */
    public fun canEnter(stats: FighterStats): Boolean = stats.health > 0

    /**
     * The Caterpillar_Model size for [energy], linear from [minSize] at 0 to [maxSize] at [cap]. Energy outside
     * 0..cap is clamped.
     */
    public fun caterpillarScale(
        energy: Int,
        cap: Int,
        minSize: Double,
        maxSize: Double,
    ): Double {
        require(cap > 0) { "cap must be positive" }
        require(maxSize >= minSize) { "maxSize must be at least minSize" }
        val fraction = energy.coerceIn(0, cap).toDouble() / cap
        return minSize + (maxSize - minSize) * fraction
    }

    private fun verifiedStats(
        reps: RepCounts,
        table: ConversionTable,
    ): FighterStats {
        val totals = mutableMapOf(Stat.HEALTH to 0L, Stat.ARMOR to 0L, Stat.ATTACK to 0L)
        reps.byExercise.forEach { (exercise, count) ->
            val conversion = table.exercises.getValue(exercise)
            totals[conversion.stat] = totals.getValue(conversion.stat) + conversion.perRep.floorTimes(count)
        }
        return FighterStats(
            health = capped(totals.getValue(Stat.HEALTH), table.healthCap.toLong()),
            armor = capped(totals.getValue(Stat.ARMOR), table.armorCap.toLong()),
            attack = capped(totals.getValue(Stat.ATTACK), table.attackCap.toLong()),
            stamina = 0,
        )
    }

    private fun withActivity(
        verified: FighterStats,
        energy: Long,
        runs: RunTotals,
        bonuses: DailyBonuses,
        table: ConversionTable,
    ): Derived {
        val challenge = table.dailyChallengeBonus.takeIf { bonuses.dailyChallenge }
        val stamina = capped(staminaFrom(runs, table) + (challenge?.stamina ?: 0), table.staminaCap.toLong())
        val energyCap = table.baseEnergyCap + table.energyCapPerStamina.floorTimes(stamina.toLong()).toInt()
        val selfReported = selfReportedAdditions(verified, bonuses, table)
        val stats =
            FighterStats(
                health = capped(verified.health + selfReported.health + (challenge?.health ?: 0), table.healthCap),
                armor = capped(verified.armor + selfReported.armor + (challenge?.armor ?: 0), table.armorCap),
                attack = capped(verified.attack + selfReported.attack + (challenge?.attack ?: 0), table.attackCap),
                stamina = stamina,
            )
        return Derived(stats, capped(energy, energyCap.toLong()), energyCap)
    }

    /** Stamina from verified distance and completed Run_Challenges, before the cap. */
    internal fun staminaFrom(
        runs: RunTotals,
        table: ConversionTable,
    ): Long {
        val perMeter = Rational.of(table.staminaPerKm.numerator, table.staminaPerKm.denominator * METERS_PER_KM)
        val fromChallenges = table.runChallengeStamina.toLong() * runs.completedRunChallenges
        return perMeter.floorTimes(runs.verifiedMeters) + fromChallenges
    }

    /**
     * Rejuvenation and Nutrition_Bonus additions, each stat limited to `floor(verified * selfReportedCapFraction)`
     * so Self_Reported data can never outweigh verified activity.
     */
    internal fun selfReportedAdditions(
        verified: FighterStats,
        bonuses: DailyBonuses,
        table: ConversionTable,
    ): FighterStats {
        val rejuvenation = if (bonuses.rejuvenation) percentOf(verified.health, table.rejuvenationHealthPct) else 0
        val nutritionAttack = if (bonuses.nutrition) percentOf(verified.attack, table.nutritionAttackPct) else 0
        val nutritionArmor = if (bonuses.nutrition) percentOf(verified.armor, table.nutritionArmorPct) else 0

        fun limit(
            addition: Int,
            base: Int,
        ): Int = minOf(addition.toLong(), table.selfReportedCapFraction.floorTimes(base.toLong())).toInt()
        return FighterStats(
            health = limit(rejuvenation, verified.health),
            armor = limit(nutritionArmor, verified.armor),
            attack = limit(nutritionAttack, verified.attack),
            stamina = 0,
        )
    }

    private fun percentOf(
        value: Int,
        pct: Int,
    ): Int = Math.floorDiv(value.toLong() * pct, PERCENT).toInt()

    private fun capped(
        value: Long,
        cap: Long,
    ): Int = value.coerceIn(0, cap).toInt()

    private fun capped(
        value: Int,
        cap: Int,
    ): Int = value.coerceIn(0, cap)
}
