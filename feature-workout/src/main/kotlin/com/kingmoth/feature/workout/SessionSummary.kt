package com.kingmoth.feature.workout

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.kingmoth.pixelui.theme.FighterMascot
import com.kingmoth.pixelui.theme.LocalBrand
import com.kingmoth.pixelui.theme.StatPill

/** The end of a session: the verified Reps and what they built, with the theme's mascot. */
@Composable
fun SessionSummary(
    saved: WorkoutUiState.Saved,
    onDone: () -> Unit,
) {
    val brand = LocalBrand.current
    val pop = remember { Animatable(POP_FROM) }
    LaunchedEffect(Unit) { pop.animateTo(1f, tween(POP_MS)) }
    Box(Modifier.fillMaxSize().background(brand.hero), contentAlignment = Alignment.Center) {
        Column(
            Modifier.padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            FighterMascot(brand.mascot, contentDescription = null, modifier = Modifier.size(220.dp).scale(pop.value))
            Text(
                "${saved.reps}",
                style = MaterialTheme.typography.displaySmall,
                color = brand.heroText,
                modifier = Modifier.scale(pop.value),
            )
            Text(
                "${saved.reps} verified reps",
                style = MaterialTheme.typography.titleMedium,
                color = brand.heroText,
                modifier = Modifier.testTag("summary_reps"),
            )
            val gain = saved.gain
            if (gain != null && saved.reps > 0) {
                val total = gain.perRep.floorTimes(saved.reps.toLong())
                StatPill(statName(gain.stat), "+$total", statColor(gain.stat), onHero = true)
            }
            Text(
                if (saved.reps >
                    0
                ) {
                    "Saved on this phone. Your Fighter just got stronger."
                } else {
                    "No reps passed form checks this time."
                },
                style = MaterialTheme.typography.bodyMedium,
                color = brand.heroText.copy(alpha = MUTED),
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(8.dp))
            Button(onClick = onDone, modifier = Modifier.fillMaxWidth(BUTTON_WIDTH)) { Text("Done") }
        }
    }
}

private const val POP_FROM = 0.6f
private const val POP_MS = 450
private const val MUTED = 0.85f
private const val BUTTON_WIDTH = 0.6f
