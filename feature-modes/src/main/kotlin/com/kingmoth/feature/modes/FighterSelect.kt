package com.kingmoth.feature.modes

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.kingmoth.core.config.ConversionTable
import com.kingmoth.core.stats.FighterStats
import com.kingmoth.pixelui.audio.LocalGameAudio
import com.kingmoth.pixelui.audio.Sfx
import com.kingmoth.pixelui.audio.withSound
import com.kingmoth.pixelui.theme.FighterMascot
import com.kingmoth.pixelui.theme.LocalBrand

/** The opponent side of the selection stage. */
sealed interface Rival {
    /** The player picks the computer's Fighter. */
    data class Computer(
        val fighter: String,
        val onPick: (String) -> Unit,
    ) : Rival

    /** An online opponent, unknown until matchmaking pairs the players. */
    data object Unknown : Rival
}

/** The Arena row: chosen by the player, or by the Match itself online. */
sealed interface ArenaChoice {
    /** The player picks the Arena. */
    data class Pick(
        val arenas: List<ArenaEntry>,
        val chosen: String,
        val onPick: (String) -> Unit,
    ) : ArenaChoice

    /** The Match picks the Arena, so no row is shown. */
    data object ByMatch : ArenaChoice
}

/**
 * The arcade-style Fighter selection screen shared by Practice and Online: the two Fighters face off on a stage, the
 * player's stats show as bars against the conversion table caps, then the roster, the Arena and the start button.
 */
@Composable
fun FighterSelect(
    roster: List<RosterEntry>,
    player: String,
    onPickPlayer: (String) -> Unit,
    rival: Rival,
    arena: ArenaChoice,
    stats: FighterStats,
    energy: Int,
    caps: ConversionTable,
    action: String,
    onAction: () -> Unit,
    onBack: () -> Unit,
    footnote: String?,
    extra: (@Composable () -> Unit)? = null,
) {
    val brand = LocalBrand.current
    val me = roster.first { it.id == player }
    Box(Modifier.fillMaxSize().background(brand.hero).testTag("fighter_select")) {
        Column(
            Modifier
                .fillMaxSize()
                .safeDrawingPadding()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = withSound(Sfx.UI_BACK, onBack), modifier = Modifier.testTag("select_back")) {
                    Text("Back", color = brand.heroText)
                }
                Text(
                    "CHOOSE YOUR FIGHTER",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Black,
                    color = brand.heroText,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f),
                )
                Spacer(Modifier.width(64.dp))
            }
            Stage(me, rival, roster)
            StatBoard(stats, energy, caps)
            RosterRow("YOU", roster, player, onPickPlayer, "you")
            if (rival is Rival.Computer) RosterRow("COMPUTER", roster, rival.fighter, rival.onPick, "cpu")
            if (arena is ArenaChoice.Pick) ArenaRow(arena)
            StartButton(action, onAction)
            extra?.invoke()
            footnote?.let {
                Text(
                    it,
                    style = MaterialTheme.typography.bodySmall,
                    color = brand.heroText,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

@Composable
private fun Stage(
    me: RosterEntry,
    rival: Rival,
    roster: List<RosterEntry>,
) {
    val brand = LocalBrand.current
    Surface(
        shape = MaterialTheme.shapes.large,
        color = Color.Black.copy(alpha = PANEL_ALPHA),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Contender(me, "P1", mirrored = false, Modifier.weight(1f))
            VsBadge()
            when (rival) {
                is Rival.Computer ->
                    Contender(roster.first { it.id == rival.fighter }, "CPU", mirrored = true, Modifier.weight(1f))
                Rival.Unknown ->
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(
                            Modifier
                                .size(
                                    STAGE_FIGHTER.dp,
                                ).clip(CircleShape)
                                .background(Color.Black.copy(alpha = PANEL_ALPHA)),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text("?", style = MaterialTheme.typography.displaySmall, color = brand.heroText)
                        }
                        Badge("RIVAL")
                        Text("Anyone online", style = MaterialTheme.typography.labelLarge, color = brand.heroText)
                    }
            }
        }
    }
}

@Composable
private fun Contender(
    entry: RosterEntry,
    badge: String,
    mirrored: Boolean,
    modifier: Modifier,
) {
    val brand = LocalBrand.current
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        FighterMascot(
            entry.id,
            contentDescription = entry.name,
            modifier = Modifier.size(STAGE_FIGHTER.dp).graphicsLayer { scaleX = if (mirrored) -1f else 1f },
        )
        Badge(badge)
        Text(
            entry.name.uppercase(),
            style = MaterialTheme.typography.titleSmall,
            color = brand.heroText,
            textAlign = TextAlign.Center,
        )
        Text(
            entry.specialName,
            style = MaterialTheme.typography.labelMedium,
            color = brand.energy,
            textAlign = TextAlign.Center,
        )
        Text(
            entry.specialText,
            style = MaterialTheme.typography.bodySmall,
            color = brand.heroText,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun Badge(text: String) {
    val brand = LocalBrand.current
    Text(
        text,
        style = MaterialTheme.typography.labelSmall,
        fontWeight = FontWeight.Black,
        color = Color.Black,
        modifier =
            Modifier
                .padding(
                    vertical = 4.dp,
                ).clip(CircleShape)
                .background(brand.energy)
                .padding(horizontal = 10.dp, vertical = 2.dp),
    )
}

@Composable
private fun VsBadge() {
    val brand = LocalBrand.current
    val pulse = rememberInfiniteTransition(label = "vs")
    val grow by pulse.animateFloat(
        1f,
        VS_PULSE,
        infiniteRepeatable(tween(PULSE_MS), RepeatMode.Reverse),
        label = "vs_scale",
    )
    Box(
        Modifier
            .scale(grow)
            .size(56.dp)
            .clip(CircleShape)
            .background(Brush.linearGradient(listOf(brand.attack, brand.health)))
            .border(2.dp, brand.heroText, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Text("VS", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Black, color = Color.White)
    }
}

@Composable
private fun StatBoard(
    stats: FighterStats,
    energy: Int,
    caps: ConversionTable,
) {
    val brand = LocalBrand.current
    Surface(
        shape = MaterialTheme.shapes.large,
        color = Color.Black.copy(alpha = PANEL_ALPHA),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("YOUR POWER", style = MaterialTheme.typography.labelLarge, color = brand.heroText)
            StatBar("HEALTH", stats.health, caps.healthCap, brand.health)
            StatBar("ARMOR", stats.armor, caps.armorCap, brand.armor)
            StatBar("ATTACK", stats.attack, caps.attackCap, brand.attack)
            // The pool can grow past the base cap with Stamina, so the bar is full at whichever is larger.
            StatBar("ENERGY", energy, maxOf(energy, caps.baseEnergyCap), brand.energy)
        }
    }
}

@Composable
private fun StatBar(
    name: String,
    value: Int,
    cap: Int,
    color: Color,
) {
    val brand = LocalBrand.current
    val fill by animateFloatAsState(if (cap > 0) value.toFloat() / cap else 0f, tween(BAR_MS), label = name)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            name,
            style = MaterialTheme.typography.labelMedium,
            color = brand.heroText,
            modifier = Modifier.width(64.dp),
        )
        Box(
            Modifier
                .weight(1f)
                .height(12.dp)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = TRACK_ALPHA)),
        ) {
            Box(
                Modifier
                    .fillMaxWidth(fill.coerceIn(0f, 1f))
                    .height(12.dp)
                    .clip(CircleShape)
                    .background(color),
            )
        }
        Text(
            "$value",
            style = MaterialTheme.typography.labelLarge,
            color = brand.heroText,
            textAlign = TextAlign.End,
            modifier = Modifier.width(52.dp),
        )
    }
}

@Composable
private fun RosterRow(
    label: String,
    roster: List<RosterEntry>,
    selected: String,
    onPick: (String) -> Unit,
    tag: String,
) {
    val brand = LocalBrand.current
    val audio = LocalGameAudio.current
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(label, style = MaterialTheme.typography.labelLarge, color = brand.heroText)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            items(roster, key = { it.id }) { f ->
                val chosen = f.id == selected
                val grow by animateFloatAsState(if (chosen) CHOSEN_SCALE else 1f, label = "portrait")
                val image = remember(f.portrait) { f.portrait.asImageBitmap() }
                Column(
                    Modifier
                        .scale(grow)
                        .clickable {
                            audio.play(Sfx.UI_SELECT)
                            onPick(f.id)
                        }.testTag("${tag}_${f.id}"),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Image(
                        image,
                        contentDescription = f.name,
                        filterQuality = FilterQuality.Medium,
                        modifier =
                            Modifier
                                .size(76.dp)
                                .clip(MaterialTheme.shapes.medium)
                                .border(
                                    BorderStroke(
                                        if (chosen) 3.dp else 1.dp,
                                        if (chosen) brand.energy else brand.heroText.copy(alpha = IDLE_ALPHA),
                                    ),
                                    MaterialTheme.shapes.medium,
                                ),
                    )
                    Text(f.name, style = MaterialTheme.typography.labelSmall, color = brand.heroText)
                }
            }
        }
    }
}

@Composable
private fun ArenaRow(choice: ArenaChoice.Pick) {
    val brand = LocalBrand.current
    val audio = LocalGameAudio.current
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("ARENA", style = MaterialTheme.typography.labelLarge, color = brand.heroText)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            items(choice.arenas, key = { it.id }) { a ->
                val chosen = a.id == choice.chosen
                val image = remember(a.preview) { a.preview.asImageBitmap() }
                Column(
                    Modifier
                        .clickable {
                            audio.play(Sfx.UI_SELECT)
                            choice.onPick(a.id)
                        }.testTag("arena_${a.id}"),
                ) {
                    Image(
                        image,
                        contentDescription = a.name,
                        contentScale = ContentScale.Crop,
                        modifier =
                            Modifier
                                .size(width = 150.dp, height = 68.dp)
                                .clip(MaterialTheme.shapes.small)
                                .border(
                                    BorderStroke(
                                        if (chosen) 3.dp else 1.dp,
                                        if (chosen) brand.energy else brand.heroText.copy(alpha = IDLE_ALPHA),
                                    ),
                                    MaterialTheme.shapes.small,
                                ),
                    )
                    Text(a.name, style = MaterialTheme.typography.labelSmall, color = brand.heroText)
                }
            }
        }
    }
}

@Composable
private fun StartButton(
    text: String,
    onClick: () -> Unit,
) {
    val pulse = rememberInfiniteTransition(label = "start")
    val grow by pulse.animateFloat(
        1f,
        START_PULSE,
        infiniteRepeatable(tween(PULSE_MS), RepeatMode.Reverse),
        label = "start_scale",
    )
    Button(
        onClick = withSound(Sfx.FIGHT_BUTTON, onClick),
        shape = MaterialTheme.shapes.large,
        modifier =
            Modifier
                .fillMaxWidth()
                .height(64.dp)
                .scale(grow)
                .testTag("select_start"),
    ) {
        Text(text, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Black)
    }
}

private const val STAGE_FIGHTER = 130
private const val PANEL_ALPHA = 0.28f
private const val TRACK_ALPHA = 0.18f
private const val IDLE_ALPHA = 0.35f
private const val CHOSEN_SCALE = 1.1f
private const val VS_PULSE = 1.12f
private const val START_PULSE = 1.04f
private const val PULSE_MS = 650
private const val BAR_MS = 600
