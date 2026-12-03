package com.kingmoth.feature.modes

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.kingmoth.pixelui.audio.Sfx
import com.kingmoth.pixelui.audio.withSound
import com.kingmoth.pixelui.theme.FighterMascot
import com.kingmoth.pixelui.theme.LocalBrand

/**
 * The Games_Section. It lists only the game modes that are built; [onOnline] is null when there is no server, so
 * the online mode is not offered.
 */
@Composable
fun GamesScreen(
    onPractice: () -> Unit,
    onOnline: (() -> Unit)?,
) {
    val brand = LocalBrand.current
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text("ARENA", style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Black)
        Text(
            "Your workouts are your power. Pick a fight.",
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        ModeCard(
            title = "PRACTICE",
            subtitle = "Fight the computer with your own stats. Nothing is recorded.",
            tag = "LOCAL",
            gradient = Brush.linearGradient(listOf(brand.armor, brand.attack)),
            mirrored = false,
            onClick = onPractice,
            testTag = "games_practice",
        )
        onOnline?.let {
            ModeCard(
                title = "ONLINE",
                subtitle = "Climb the ranks against real players, or share a code and fight a friend.",
                tag = "LIVE",
                gradient = Brush.linearGradient(listOf(brand.health, brand.energy)),
                mirrored = true,
                onClick = it,
                testTag = "games_online",
            )
        }
    }
}

@Composable
private fun ModeCard(
    title: String,
    subtitle: String,
    tag: String,
    gradient: Brush,
    mirrored: Boolean,
    onClick: () -> Unit,
    testTag: String,
) {
    val brand = LocalBrand.current
    Surface(
        onClick = withSound(Sfx.UI_CONFIRM, onClick),
        shape = MaterialTheme.shapes.large,
        color = Color.Transparent,
        modifier = Modifier.fillMaxWidth().height(CARD_HEIGHT.dp).testTag(testTag),
    ) {
        Box(Modifier.fillMaxSize().background(gradient)) {
            Row(Modifier.fillMaxSize().padding(18.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        tag,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Black,
                        color = Color.Black,
                        modifier =
                            Modifier
                                .clip(
                                    CircleShape,
                                ).background(Color.White)
                                .padding(horizontal = 10.dp, vertical = 2.dp),
                    )
                    Text(
                        title,
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Black,
                        color = Color.White,
                    )
                    Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = Color.White)
                }
                FighterMascot(
                    brand.mascot,
                    contentDescription = null,
                    modifier = Modifier.size(MASCOT.dp).graphicsLayer { scaleX = if (mirrored) -1f else 1f },
                )
            }
        }
    }
}

private const val CARD_HEIGHT = 170
private const val MASCOT = 130
