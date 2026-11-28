package com.kingmoth.feature.fitness

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.kingmoth.core.config.GameConfig
import com.kingmoth.core.stats.ConversionResult
import com.kingmoth.core.stats.Derived
import com.kingmoth.core.stats.PoolInput
import com.kingmoth.core.stats.StatConverter
import com.kingmoth.data.ActivityRepository
import com.kingmoth.data.Goals
import com.kingmoth.data.SettingsStore
import com.kingmoth.data.ZoneSource
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.LocalTime
import javax.inject.Inject

/** The dashboard state. There is no default summary: until data loads the screen says so. */
sealed interface DashboardUiState {
    /** Loading local records. */
    data object Loading : DashboardUiState

    /**
     * Today's summary and the player's goals. [fighter] previews the Fighter the workouts on this phone have built;
     * online modes use the server's pools instead. [hour] picks the greeting.
     */
    data class Ready(
        val summary: DaySummary,
        val goals: Goals,
        val defaultWaterTargetMl: Int,
        val stuckRecords: Int,
        val fighter: Derived?,
        val hour: Int,
    ) : DashboardUiState

    /** The data could not be loaded. No numbers are shown. */
    data class Failed(
        val message: String,
    ) : DashboardUiState
}

/** The Fitness_Dashboard, the first screen of the app. */
@HiltViewModel
class DashboardViewModel
    @Inject
    constructor(
        private val activity: ActivityRepository,
        settings: SettingsStore,
        private val config: GameConfig,
        private val zone: ZoneSource,
    ) : ViewModel() {
        private val calculator = DaySummaryCalculator(config)
        private val today = LocalDate.now(zone.zone())

        /** The current state. */
        val state: StateFlow<DashboardUiState> =
            combine(
                activity.observeRange(today.minusDays(STREAK_WINDOW_DAYS), today),
                settings.goals,
                activity.observeStuck(),
            ) { records, goals, stuck ->
                val derived = StatConverter.derive(PoolInput.Duel(calculator.allReps(records)), config.conversion)
                DashboardUiState.Ready(
                    calculator.summarize(today, records),
                    goals,
                    config.activity.hydration.defaultTargetMl,
                    stuck,
                    (derived as? ConversionResult.Ok)?.derived,
                    LocalTime.now(zone.zone()).hour,
                )
                    as DashboardUiState
            }.catch { e -> emit(DashboardUiState.Failed(e.message ?: "Your activity could not be loaded.")) }
                .stateIn(viewModelScope, SharingStarted.WhileSubscribed(STOP_TIMEOUT_MS), DashboardUiState.Loading)

        /** Retries every record that ran out of automatic sync attempts. */
        fun resubmit() {
            viewModelScope.launch { activity.resubmit() }
        }

        private companion object {
            const val STREAK_WINDOW_DAYS = 400L
            const val STOP_TIMEOUT_MS = 5_000L
        }
    }

/** The Fitness_Dashboard screen. */
@Composable
fun DashboardScreen(viewModel: DashboardViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    DashboardContent(state, viewModel::resubmit)
}
