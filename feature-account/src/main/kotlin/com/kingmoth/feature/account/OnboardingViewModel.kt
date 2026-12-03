package com.kingmoth.feature.account

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.kingmoth.core.config.FighterDef
import com.kingmoth.core.config.GameConfig
import com.kingmoth.core.config.GoalKind
import com.kingmoth.data.SettingsStore
import com.kingmoth.pixelui.AssetLoader
import com.kingmoth.pixelui.specialDescription
import com.kingmoth.pixelui.theme.themedFighters
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Named

/** The steps of first-run setup, in order. */
enum class OnboardingStep {
    WELCOME,
    FIGHTER,
    GOALS,
    CAMERA,
}

/** A Fighter the player can choose during setup. */
data class OnboardingFighter(
    val id: String,
    val name: String,
    val specialName: String,
    val specialText: String,
)

/** The setup screen state. Goals are whole numbers inside their `goals.json` ranges. */
data class OnboardingUiState(
    val step: OnboardingStep,
    val fighters: List<OnboardingFighter>,
    val fighter: String?,
    val repsGoal: Int,
    val repsRange: IntRange,
    val waterGoalMl: Int,
    val waterRange: IntRange,
    val finishing: Boolean,
)

/** What the player does during setup. */
sealed interface OnboardingEvent {
    /** Go to the next step. */
    data object Next : OnboardingEvent

    /** Go back one step. */
    data object Back : OnboardingEvent

    /** Choose the Fighter whose theme the app wears. */
    data class PickFighter(
        val id: String,
    ) : OnboardingEvent

    /** The daily Rep goal changed. */
    data class RepsGoal(
        val reps: Int,
    ) : OnboardingEvent

    /** The daily water goal changed. */
    data class WaterGoal(
        val ml: Int,
    ) : OnboardingEvent

    /** Save everything and open the app. */
    data object Finish : OnboardingEvent
}

/**
 * First-run setup: a welcome, the Fighter whose theme the app wears, the daily Rep and water goals, and the camera.
 * Choosing a Fighter saves it at once, so the whole app changes to that theme while the player is still choosing.
 */
@HiltViewModel
class OnboardingViewModel
    @Inject
    constructor(
        config: GameConfig,
        private val settings: SettingsStore,
        private val assets: AssetLoader,
        @Named("art") private val io: CoroutineDispatcher,
    ) : ViewModel() {
        private val roster = config.fighters.fighters
        private val reps = config.goals.ranges.getValue(GoalKind.REPS)
        private val water = config.goals.ranges.getValue(GoalKind.HYDRATION_ML)
        private val mutable =
            MutableStateFlow(
                OnboardingUiState(
                    step = OnboardingStep.WELCOME,
                    fighters = emptyList(),
                    fighter = null,
                    repsGoal = reps.suggested.toInt(),
                    repsRange = reps.min.toInt()..reps.max.toInt(),
                    waterGoalMl = water.suggested.toInt(),
                    waterRange = water.min.toInt()..water.max.toInt(),
                    finishing = false,
                ),
            )

        /** The current state. */
        val state: StateFlow<OnboardingUiState> = mutable.asStateFlow()

        init {
            viewModelScope.launch {
                // Only Fighters with finished art and a theme are offered: nothing is shown in place of missing art.
                val withArt = withContext(io) { assets.withArt(roster.map { it.id }) }.toSet()
                val offered = roster.filter { it.id in withArt && it.id in themedFighters }.map(::entry)
                val chosen = settings.themeFighter.first()?.takeIf { id -> offered.any { it.id == id } }
                mutable.update { it.copy(fighters = offered, fighter = chosen) }
            }
        }

        /** Handles one event. */
        fun onEvent(event: OnboardingEvent) {
            when (event) {
                OnboardingEvent.Next -> mutable.update { it.copy(step = next(it)) }
                OnboardingEvent.Back -> mutable.update { it.copy(step = previous(it.step)) }
                is OnboardingEvent.PickFighter -> pick(event.id)
                is OnboardingEvent.RepsGoal -> mutable.update { it.copy(repsGoal = event.reps.coerceIn(it.repsRange)) }
                is OnboardingEvent.WaterGoal ->
                    mutable.update {
                        it.copy(
                            waterGoalMl = event.ml.coerceIn(it.waterRange),
                        )
                    }
                OnboardingEvent.Finish -> finish()
            }
        }

        private fun pick(id: String) {
            if (mutable.value.fighters.none { it.id == id }) return
            mutable.update { it.copy(fighter = id) }
            viewModelScope.launch { settings.setThemeFighter(id) }
        }

        private fun finish() {
            val s = mutable.value
            if (s.finishing) return
            mutable.update { it.copy(finishing = true) }
            viewModelScope.launch {
                settings.setRepsTarget(s.repsGoal)
                settings.setHydrationTarget(s.waterGoalMl)
                settings.completeOnboarding()
            }
        }

        private fun next(s: OnboardingUiState): OnboardingStep =
            when (s.step) {
                OnboardingStep.WELCOME -> OnboardingStep.FIGHTER
                // A Fighter must be chosen: it is the app's theme.
                OnboardingStep.FIGHTER -> if (s.fighter != null) OnboardingStep.GOALS else OnboardingStep.FIGHTER
                OnboardingStep.GOALS -> OnboardingStep.CAMERA
                OnboardingStep.CAMERA -> OnboardingStep.CAMERA
            }

        private fun previous(step: OnboardingStep): OnboardingStep =
            OnboardingStep.entries.getOrElse(step.ordinal - 1) { OnboardingStep.WELCOME }

        private fun entry(f: FighterDef) =
            OnboardingFighter(f.id, f.name, f.special.name, specialDescription(f.special.effect))
    }
