package com.kingmoth.pixelui.theme

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

/** A rounded card on the theme's raised surface with a hairline outline. */
@Composable
fun PremiumCard(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Surface(
        modifier = modifier,
        shape = MaterialTheme.shapes.large,
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        content = content,
    )
}

/** A small uppercase label above a section. */
@Composable
fun SectionLabel(
    text: String,
    modifier: Modifier = Modifier,
) {
    Text(
        text.uppercase(),
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier.padding(start = 4.dp, top = 8.dp),
    )
}

/** A progress ring with [label] in the middle. [progress] is 0 to 1 and animates when it changes. */
@Composable
fun ProgressRing(
    progress: Float,
    color: Color,
    label: String,
    caption: String,
    modifier: Modifier = Modifier,
) {
    val size = RING_SIZE
    val shown by animateFloatAsState(progress.coerceIn(0f, 1f), tween(RING_ANIMATION_MS), label = "ring")
    val track = MaterialTheme.colorScheme.outlineVariant
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(size), contentAlignment = Alignment.Center) {
            Canvas(Modifier.size(size)) {
                val stroke = Stroke(width = this.size.minDimension * RING_STROKE, cap = StrokeCap.Round)
                drawArc(track, 0f, FULL_TURN, false, style = stroke)
                drawArc(color, RING_START, FULL_TURN * shown, false, style = stroke)
            }
            Text(label, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
        }
        Spacer(Modifier.height(6.dp))
        Text(caption, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** A stat pill: a colored dot, the stat name and its value. */
@Composable
fun StatPill(
    name: String,
    value: String,
    color: Color,
    modifier: Modifier = Modifier,
    onHero: Boolean = false,
) {
    val background = if (onHero) Color.White.copy(alpha = HERO_PILL_ALPHA) else color.copy(alpha = PILL_ALPHA)
    val text = if (onHero) LocalBrand.current.heroText else MaterialTheme.colorScheme.onSurface
    Row(
        modifier.clip(CircleShape).background(background).padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(color))
        Spacer(Modifier.width(6.dp))
        Text(name, style = MaterialTheme.typography.labelMedium, color = text.copy(alpha = MUTED_ALPHA))
        Spacer(Modifier.width(6.dp))
        Text(value, style = MaterialTheme.typography.labelLarge, color = text)
    }
}

/** A thin rounded progress bar. */
@Composable
fun SlimBar(
    progress: Float,
    color: Color,
    modifier: Modifier = Modifier,
) {
    val shown by animateFloatAsState(progress.coerceIn(0f, 1f), tween(RING_ANIMATION_MS), label = "bar")
    Box(
        modifier
            .fillMaxWidth()
            .height(8.dp)
            .clip(CircleShape)
            .background(MaterialTheme.colorScheme.outlineVariant),
    ) {
        Box(
            Modifier
                .fillMaxWidth(shown)
                .height(8.dp)
                .clip(CircleShape)
                .background(color),
        )
    }
}

private val RING_SIZE = 96.dp
private const val RING_STROKE = 0.1f
private const val RING_START = -90f
private const val FULL_TURN = 360f
private const val RING_ANIMATION_MS = 700
private const val PILL_ALPHA = 0.14f
private const val HERO_PILL_ALPHA = 0.16f
private const val MUTED_ALPHA = 0.75f
