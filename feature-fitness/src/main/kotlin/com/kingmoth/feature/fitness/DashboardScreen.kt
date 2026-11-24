package com.kingmoth.feature.fitness

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.kingmoth.core.activity.NutrientMath
import com.kingmoth.core.config.GameConfig
import com.kingmoth.data.ActivityRepository
import com.kingmoth.data.Goals
import com.kingmoth.data.SettingsStore
import com.kingmoth.data.WaterUnit
import com.kingmoth.data.ZoneSource
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.time.LocalDate
import javax.inject.Inject

/** The dashboard state. There is no default summary: until data loads the screen says so. */
sealed interface DashboardUiState {
    /** Loading local records. */
    data object Loading : DashboardUiState

    /** Today's summary and the player's goals. */
    data class Ready(
        val summary: DaySummary,
        val goals: Goals,
        val defaultWaterTargetMl: Int,
        val stuckRecords: Int,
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
        zone: ZoneSource,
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
                DashboardUiState.Ready(
                    calculator.summarize(today, records),
                    goals,
                    config.activity.hydration.defaultTargetMl,
                    stuck,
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

/** The stateless dashboard. */
@Composable
fun DashboardContent(
    state: DashboardUiState,
    onResubmit: () -> Unit,
) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Today", style = MaterialTheme.typography.headlineMedium)
        when (state) {
            DashboardUiState.Loading -> Text("Loading your activity…", modifier = Modifier.testTag("loading"))
            is DashboardUiState.Failed ->
                Text(
                    state.message,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.testTag("failed"),
                )
            is DashboardUiState.Ready -> ReadyDashboard(state, onResubmit)
        }
    }
}

@Composable
private fun ReadyDashboard(
    state: DashboardUiState.Ready,
    onResubmit: () -> Unit,
) {
    val s = state.summary
    val target = state.goals.hydrationTargetMl ?: state.defaultWaterTargetMl
    Section(
        "Streak",
    ) { Text("${s.streak} day${if (s.streak == 1) "" else "s"}", modifier = Modifier.testTag("streak")) }
    Section("Workouts") {
        if (s.repsByExercise.isEmpty()) {
            Text("No verified reps yet today.")
        } else {
            s.repsByExercise.forEach { (exercise, reps) ->
                Text("${exercise.name.lowercase().replace('_', ' ')}: $reps")
            }
        }
    }
    Section("Daily challenge") {
        s.challenge.forEach { t ->
            val goal = t.reps?.let { "$it reps" } ?: "${t.holdSeconds} s hold"
            Text("${t.exercise.name.lowercase().replace('_', ' ')}: $goal")
        }
        Text(if (s.challengeDone) "Complete" else "Not complete yet", modifier = Modifier.testTag("challenge"))
    }
    Section("Run") { Text("%.2f km".format(s.runMeters / METERS_PER_KM)) }
    Section("Water") {
        Text(
            water(s.waterMl, state.goals.unit) + " of " + water(target, state.goals.unit),
            modifier = Modifier.testTag("water"),
        )
        LinearProgressIndicator(progress = {
            (s.waterMl.toFloat() / target).coerceIn(0f, 1f)
        }, modifier = Modifier.fillMaxWidth())
    }
    Section("Food") {
        val n = s.nutrients
        Text("${n.kcal} kcal · protein ${n.proteinG} g · carbs ${n.carbsG} g · fat ${n.fatG} g")
        if (state.goals.kcal == null) Text("Set your nutrient goals to earn the nutrition bonus.")
    }
    if (s.pendingSync > 0) Text("${s.pendingSync} record(s) waiting to sync", modifier = Modifier.testTag("pending"))
    if (s.rejected >
        0
    ) {
        Text("${s.rejected} record(s) were rejected by the server", color = MaterialTheme.colorScheme.error)
    }
    if (state.stuckRecords > 0) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("${state.stuckRecords} record(s) could not be sent.")
            Button(onClick = onResubmit) { Text("Resubmit") }
        }
    }
}

@Composable
private fun Section(
    title: String,
    content: @Composable () -> Unit,
) {
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            content()
        }
    }
}

private fun water(
    ml: Int,
    unit: WaterUnit,
): String =
    when (unit) {
        WaterUnit.FL_OZ -> "%.0f fl oz".format(NutrientMath.mlToFlOz(ml))
        WaterUnit.ML -> "$ml ml"
    }

private const val METERS_PER_KM = 1000.0
