package com.kingmoth.core.config

import com.kingmoth.core.model.Exercise
import com.kingmoth.core.model.Rational
import com.kingmoth.core.model.Stat
import kotlinx.serialization.Serializable

/** Which stat one Supported_Exercise builds, and how much per Rep. */
@Serializable
public data class ExerciseConversion(
    val stat: Stat,
    val perRep: Rational,
)

/** A fixed bonus to Fighter_Stats, such as the Daily_Challenge Challenge_Bonus. */
@Serializable
public data class StatBonus(
    val health: Int,
    val armor: Int,
    val attack: Int,
    val stamina: Int,
)

/**
 * The conversion table (`conversion.json`): how verified activity and daily bonuses become Fighter_Stats and
 * Energy_Pool. Every value here is game balance and is tuned in the file, never in code.
 */
@Serializable
public data class ConversionTable(
    val version: Int,
    val exercises: Map<Exercise, ExerciseConversion>,
    val energyPerRep: Rational,
    val staminaPerKm: Rational,
    val runChallengeStamina: Int,
    val energyCapPerStamina: Rational,
    val rejuvenationHealthPct: Int,
    val nutritionAttackPct: Int,
    val nutritionArmorPct: Int,
    val selfReportedCapFraction: Rational,
    val dailyChallengeBonus: StatBonus,
    val healthCap: Int,
    val armorCap: Int,
    val attackCap: Int,
    val staminaCap: Int,
    val baseEnergyCap: Int,
) {
    /** Returns every rule this table breaks. An empty list means the table is valid. */
    public fun problems(): List<FieldProblem> {
        val p = Problems()
        Exercise.entries.forEach { exercise ->
            val entry = exercises[exercise]
            val field = "exercises.${exercise.name.lowercase()}"
            if (entry == null) {
                p.add(field, "is missing")
            } else {
                p.check(!entry.perRep.isNegative, "$field.perRep") { "must not be negative" }
            }
        }
        listOf(
            "energyPerRep" to energyPerRep,
            "staminaPerKm" to staminaPerKm,
            "energyCapPerStamina" to energyCapPerStamina,
            "selfReportedCapFraction" to selfReportedCapFraction,
        ).forEach { (field, value) -> p.check(!value.isNegative, field) { "must not be negative" } }
        p.check(selfReportedCapFraction < Rational.ONE, "selfReportedCapFraction") {
            "must be below 1 so Self_Reported effects stay below verified activity"
        }
        listOf(
            "runChallengeStamina" to runChallengeStamina,
            "rejuvenationHealthPct" to rejuvenationHealthPct,
            "nutritionAttackPct" to nutritionAttackPct,
            "nutritionArmorPct" to nutritionArmorPct,
            "dailyChallengeBonus.health" to dailyChallengeBonus.health,
            "dailyChallengeBonus.armor" to dailyChallengeBonus.armor,
            "dailyChallengeBonus.attack" to dailyChallengeBonus.attack,
            "dailyChallengeBonus.stamina" to dailyChallengeBonus.stamina,
            "healthCap" to healthCap,
            "armorCap" to armorCap,
            "attackCap" to attackCap,
            "staminaCap" to staminaCap,
            "baseEnergyCap" to baseEnergyCap,
        ).forEach { (field, value) -> p.nonNegative(value.toLong(), field) }
        return p.all
    }
}
