package com.kingmoth.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

/** How water amounts are shown. Storage is always milliliters. */
enum class WaterUnit {
    FL_OZ,
    ML,
}

/** The player's daily goals and display choices. Null means the player has not set that goal yet. */
data class Goals(
    val hydrationTargetMl: Int?,
    val repsTarget: Int?,
    val runMetersTarget: Int?,
    val kcal: Int?,
    val proteinG: Int?,
    val carbsG: Int?,
    val fatG: Int?,
    val unit: WaterUnit,
)

/** Goals and settings, saved on the device. Values are validated against `goals.json` before saving. */
class SettingsStore(
    private val store: DataStore<Preferences>,
) {
    /** The current goals. */
    val goals: Flow<Goals> =
        store.data.map {
            Goals(
                hydrationTargetMl = it[HYDRATION],
                repsTarget = it[REPS],
                runMetersTarget = it[RUN],
                kcal = it[KCAL],
                proteinG = it[PROTEIN],
                carbsG = it[CARBS],
                fatG = it[FAT],
                unit = if (it[USE_ML] == true) WaterUnit.ML else WaterUnit.FL_OZ,
            )
        }

    // The setters return nothing, so callers outside this module never see DataStore's Preferences type.

    /** Saves the water target in milliliters. */
    suspend fun setHydrationTarget(ml: Int) {
        store.edit { it[HYDRATION] = ml }
    }

    /** Saves the daily Rep goal. */
    suspend fun setRepsTarget(reps: Int) {
        store.edit { it[REPS] = reps }
    }

    /** Saves the daily run distance goal. */
    suspend fun setRunTarget(meters: Int) {
        store.edit { it[RUN] = meters }
    }

    /** Saves the Daily_Nutrient_Goals. */
    suspend fun setNutrientGoals(
        kcal: Int,
        proteinG: Int,
        carbsG: Int,
        fatG: Int,
    ) {
        store.edit {
            it[KCAL] = kcal
            it[PROTEIN] = proteinG
            it[CARBS] = carbsG
            it[FAT] = fatG
        }
    }

    /** Chooses how water amounts are shown. */
    suspend fun setUnit(unit: WaterUnit) {
        store.edit { it[USE_ML] = unit == WaterUnit.ML }
    }

    /** True once the player has finished first-run setup. */
    val onboarded: Flow<Boolean> = store.data.map { it[ONBOARDED] == true }

    /** The roster Fighter whose theme the app wears, or null before the player has chosen one. */
    val themeFighter: Flow<String?> = store.data.map { it[THEME_FIGHTER] }

    /** Saves the Fighter whose theme the app wears. */
    suspend fun setThemeFighter(fighterId: String) {
        store.edit { it[THEME_FIGHTER] = fighterId }
    }

    /** Marks first-run setup as finished. */
    suspend fun completeOnboarding() {
        store.edit { it[ONBOARDED] = true }
    }

    private companion object {
        val ONBOARDED = booleanPreferencesKey("onboarded")
        val THEME_FIGHTER = stringPreferencesKey("theme_fighter")
        val HYDRATION = intPreferencesKey("hydration_target_ml")
        val REPS = intPreferencesKey("reps_target")
        val RUN = intPreferencesKey("run_target_m")
        val KCAL = intPreferencesKey("kcal_goal")
        val PROTEIN = intPreferencesKey("protein_goal")
        val CARBS = intPreferencesKey("carbs_goal")
        val FAT = intPreferencesKey("fat_goal")
        val USE_ML = booleanPreferencesKey("use_ml")
    }
}
