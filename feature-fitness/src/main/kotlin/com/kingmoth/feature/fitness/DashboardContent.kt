package com.kingmoth.feature.fitness

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.kingmoth.core.stats.Derived
import com.kingmoth.pixelui.theme.FighterMascot
import com.kingmoth.pixelui.theme.LocalBrand
import com.kingmoth.pixelui.theme.PremiumCard
import com.kingmoth.pixelui.theme.ProgressRing
import com.kingmoth.pixelui.theme.SectionLabel
import com.kingmoth.pixelui.theme.SlimBar
import com.kingmoth.pixelui.theme.StatPill
import java.time.format.DateTimeFormatter

/** The stateless dashboard. */
@Composable
fun DashboardContent(
    state: DashboardUiState,
    onResubmit: () -> Unit,
) {
    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        when (state) {
            DashboardUiState.Loading ->
                Text("Loading your activity…", Modifier.padding(8.dp).testTag("loading"))
            is DashboardUiState.Failed ->
                Text(
                    state.message,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.padding(8.dp).testTag("failed"),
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
    Hero(state)
    Rings(state)
    state.fighter?.let { FighterCard(it) }
    ChallengeCard(state.summary)
    WorkoutsCard(state.summary)
    FoodCard(state)
    SyncNotes(state, onResubmit)
    Spacer(Modifier.height(8.dp))
}

/** The greeting, the date, the streak and the theme's mascot, on the brand gradient. */
@Composable
private fun Hero(state: DashboardUiState.Ready) {
    val brand = LocalBrand.current
    val s = state.summary
    Box(
        Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.extraLarge)
            .background(brand.hero),
    ) {
        Row(
            Modifier.padding(start = 20.dp, top = 20.dp, bottom = 20.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    s.date.format(DateTimeFormatter.ofPattern("EEEE, d MMMM")).uppercase(),
                    style = MaterialTheme.typography.labelSmall,
                    color = brand.heroText.copy(alpha = MUTED),
                )
                Text(greeting(state.hour), style = MaterialTheme.typography.headlineMedium, color = brand.heroText)
                Spacer(Modifier.height(6.dp))
                StatPill(
                    "Streak",
                    "${s.streak} day${if (s.streak == 1) "" else "s"}",
                    brand.energy,
                    Modifier.testTag("streak"),
                    onHero = true,
                )
            }
            FighterMascot(brand.mascot, contentDescription = null, modifier = Modifier.size(150.dp))
        }
    }
}

/** Today's reps, water and run as three rings. */
@Composable
private fun Rings(state: DashboardUiState.Ready) {
    val brand = LocalBrand.current
    val s = state.summary
    val target = state.goals.hydrationTargetMl ?: state.defaultWaterTargetMl
    val reps = s.repsByExercise.values.sum()
    val challengeReps = s.challenge.sumOf { it.reps ?: 0 }.coerceAtLeast(1)
    PremiumCard(Modifier.fillMaxWidth()) {
        Row(
            Modifier.fillMaxWidth().padding(vertical = 18.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
        ) {
            ProgressRing(reps.toFloat() / challengeReps, brand.attack, "$reps", "Reps")
            ProgressRing(
                s.waterMl.toFloat() / target,
                brand.armor,
                water(s.waterMl, state.goals.unit),
                water(s.waterMl, state.goals.unit) + " of " + water(target, state.goals.unit),
                Modifier.testTag("water"),
            )
            ProgressRing(
                (s.runMeters / RUN_RING_METERS).toFloat(),
                brand.health,
                "%.1f".format(
                    s.runMeters / METERS_PER_KM,
                ),
                "km run",
            )
        }
    }
}

/** The Fighter these workouts have built, stat by stat. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FighterCard(fighter: Derived) {
    val brand = LocalBrand.current
    SectionLabel("Your Fighter")
    PremiumCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Built from your verified reps", style = MaterialTheme.typography.titleMedium)
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                StatPill("Health", "${fighter.stats.health}", brand.health)
                StatPill("Attack", "${fighter.stats.attack}", brand.attack)
                StatPill("Armor", "${fighter.stats.armor}", brand.armor)
                StatPill("Energy", "${fighter.energy}", brand.energy)
            }
            if (fighter.stats.health == 0) {
                Text(
                    "Squats, lunges, jumping jacks and high knees give your Fighter health, so it can enter a fight.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

/** Today's Daily_Challenge, one bar per step. */
@Composable
private fun ChallengeCard(s: DaySummary) {
    val brand = LocalBrand.current
    val colors = MaterialTheme.colorScheme
    SectionLabel("Daily challenge")
    PremiumCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            s.challenge.forEach { t ->
                val done = s.repsByExercise[t.exercise] ?: 0
                val goal = t.reps
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(Modifier.fillMaxWidth()) {
                        Text(
                            name(t.exercise.name),
                            style = MaterialTheme.typography.titleSmall,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            if (goal != null) "$done / $goal reps" else "${t.holdSeconds} s hold",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    SlimBar(
                        if (goal != null) {
                            done.toFloat() / goal
                        } else if (done > 0) {
                            1f
                        } else {
                            0f
                        },
                        brand.attack,
                    )
                }
            }
            Text(
                if (s.challengeDone) "Complete. Your bonus is earned." else "Not complete yet",
                style = MaterialTheme.typography.labelLarge,
                color = if (s.challengeDone) colors.primary else colors.onSurfaceVariant,
                modifier = Modifier.testTag("challenge"),
            )
        }
    }
}

/** What was trained today. */
@Composable
private fun WorkoutsCard(s: DaySummary) {
    SectionLabel("Today's workouts")
    PremiumCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (s.repsByExercise.isEmpty()) {
                Text("No verified reps yet today.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                s.repsByExercise.forEach { (exercise, reps) ->
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "${name(exercise.name)}: $reps",
                            style = MaterialTheme.typography.bodyLarge,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FoodCard(state: DashboardUiState.Ready) {
    val n = state.summary.nutrients
    SectionLabel("Food")
    PremiumCard(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("${n.kcal} kcal", style = MaterialTheme.typography.headlineSmall)
            Text(
                "Protein ${n.proteinG} g  ·  Carbs ${n.carbsG} g  ·  Fat ${n.fatG} g",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (state.goals.kcal == null) {
                Text("Set your nutrient goals to earn the nutrition bonus.", style = MaterialTheme.typography.bodySmall)
            }
        }
    }
}

@Composable
private fun SyncNotes(
    state: DashboardUiState.Ready,
    onResubmit: () -> Unit,
) {
    val s = state.summary
    if (s.pendingSync > 0) {
        Text(
            "${s.pendingSync} record(s) waiting to sync",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 4.dp).testTag("pending"),
        )
    }
    if (s.rejected > 0) {
        Text("${s.rejected} record(s) were rejected by the server", color = MaterialTheme.colorScheme.error)
    }
    if (state.stuckRecords > 0) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("${state.stuckRecords} record(s) could not be sent.", modifier = Modifier.weight(1f))
            FilledTonalButton(onClick = onResubmit) { Text("Resubmit") }
        }
    }
}

private const val METERS_PER_KM = 1000.0

// The run ring fills at 5 km, a common daily distance; it is a display scale, not a goal.
private const val RUN_RING_METERS = 5000.0
private const val MUTED = 0.8f
