package com.kingmoth.feature.workout

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Accessibility
import androidx.compose.material.icons.filled.AirlineSeatReclineNormal
import androidx.compose.material.icons.filled.DirectionsRun
import androidx.compose.material.icons.filled.DirectionsWalk
import androidx.compose.material.icons.filled.EventSeat
import androidx.compose.material.icons.filled.FitnessCenter
import androidx.compose.material.icons.filled.SelfImprovement
import androidx.compose.material.icons.filled.SportsGymnastics
import androidx.compose.material.icons.filled.Terrain
import androidx.compose.material.icons.filled.Whatshot
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.kingmoth.core.config.CameraOrientation
import com.kingmoth.core.config.ExerciseConversion
import com.kingmoth.core.config.ExerciseRule
import com.kingmoth.core.model.Exercise
import com.kingmoth.core.model.Stat
import com.kingmoth.pixelui.theme.FighterMascot
import com.kingmoth.pixelui.theme.LocalBrand
import com.kingmoth.pixelui.theme.StatPill

/** Every Supported_Exercise with the stat it builds, its muscle group and how to film it, filterable by stat. */
@Composable
fun WorkoutLibrary(
    exercises: List<Pair<Exercise, ExerciseRule>>,
    gains: Map<Exercise, ExerciseConversion>,
    onSelect: (Exercise) -> Unit,
) {
    var filter by rememberSaveable { mutableStateOf<Stat?>(null) }
    val shown = exercises.filter { (e, _) -> filter == null || gains[e]?.stat == filter }
    LazyVerticalGrid(
        columns = GridCells.Fixed(2),
        modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background),
        contentPadding =
            androidx.compose.foundation.layout
                .PaddingValues(16.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) { LibraryHero() }
        item(span = { GridItemSpan(maxLineSpan) }) { StatFilter(filter) { filter = it } }
        items(shown, key = { it.first.name }) { (exercise, rule) ->
            ExerciseCard(exercise, rule, gains[exercise]) { onSelect(exercise) }
        }
    }
}

@Composable
private fun LibraryHero() {
    val brand = LocalBrand.current
    Box(Modifier.fillMaxWidth().clip(MaterialTheme.shapes.extraLarge).background(brand.hero)) {
        Row(
            Modifier.padding(start = 20.dp, top = 16.dp, bottom = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Train your Fighter", style = MaterialTheme.typography.headlineMedium, color = brand.heroText)
                Text(
                    "The camera checks your form. Every verified rep makes your Fighter stronger.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = brand.heroText.copy(alpha = HERO_MUTED),
                )
            }
            FighterMascot(brand.mascot, contentDescription = null, modifier = Modifier.size(132.dp))
        }
    }
}

@Composable
private fun StatFilter(
    selected: Stat?,
    onSelect: (Stat?) -> Unit,
) {
    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(listOf<Stat?>(null) + Stat.entries) { stat ->
            FilterChip(
                selected = selected == stat,
                onClick = { onSelect(stat) },
                label = { Text(stat?.let(::statName) ?: "All") },
            )
        }
    }
}

@Composable
private fun ExerciseCard(
    exercise: Exercise,
    rule: ExerciseRule,
    gain: ExerciseConversion?,
    onClick: () -> Unit,
) {
    val color = gain?.stat?.let { statColor(it) } ?: MaterialTheme.colorScheme.primary
    Surface(
        onClick = onClick,
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth().testTag("exercise_${exercise.name.lowercase()}"),
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Box(
                Modifier.size(44.dp).clip(CircleShape).background(color.copy(alpha = ICON_BACKGROUND)),
                contentAlignment = Alignment.Center,
            ) { Icon(icon(exercise), contentDescription = null, tint = color) }
            Spacer(Modifier.height(2.dp))
            Text(rule.displayName, style = MaterialTheme.typography.titleMedium)
            Text(
                rule.muscleGroup,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            gain?.let { StatPill(statName(it.stat), "+${it.perRep} / rep", color) }
            Text(
                if (rule.orientation == CameraOrientation.SIDE) "Phone to your side" else "Face the phone",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

/** The brand color of [stat]. */
@Composable
internal fun statColor(stat: Stat): Color {
    val brand = LocalBrand.current
    return when (stat) {
        Stat.HEALTH -> brand.health
        Stat.ATTACK -> brand.attack
        Stat.ARMOR -> brand.armor
    }
}

internal fun statName(stat: Stat): String =
    when (stat) {
        Stat.HEALTH -> "Health"
        Stat.ATTACK -> "Attack"
        Stat.ARMOR -> "Armor"
    }

private fun icon(exercise: Exercise): ImageVector =
    when (exercise) {
        Exercise.PUSHUP -> Icons.Filled.FitnessCenter
        Exercise.SQUAT -> Icons.Filled.Accessibility
        Exercise.PLANK -> Icons.Filled.SelfImprovement
        Exercise.LUNGE -> Icons.Filled.DirectionsWalk
        Exercise.JUMPING_JACK -> Icons.Filled.SportsGymnastics
        Exercise.SITUP -> Icons.Filled.AirlineSeatReclineNormal
        Exercise.BURPEE -> Icons.Filled.Whatshot
        Exercise.MOUNTAIN_CLIMBER -> Icons.Filled.Terrain
        Exercise.HIGH_KNEES -> Icons.Filled.DirectionsRun
        Exercise.WALL_SIT -> Icons.Filled.EventSeat
    }

private const val ICON_BACKGROUND = 0.16f
private const val HERO_MUTED = 0.85f
