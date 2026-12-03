package com.kingmoth.feature.modes

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import android.content.Intent
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kingmoth.core.combat.MatchOutcome
import com.kingmoth.core.combat.Side
import com.kingmoth.pixelui.audio.Sfx
import com.kingmoth.pixelui.audio.withSound
import com.kingmoth.pixelui.theme.FighterMascot
import com.kingmoth.pixelui.theme.LocalBrand

/** Online Matches: ranked against strangers, or against a friend with a code. [onExit] leaves the screen. */
@Composable
fun OnlineScreen(
    onExit: () -> Unit,
    viewModel: OnlineViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val onEvent = viewModel::onEvent
    when (val s = state) {
        OnlineUiState.Loading -> HeroMessage("GET READY", null, busy = true) {}
        is OnlineUiState.Unavailable ->
            HeroMessage("CAN'T PLAY ONLINE", s.message, busy = false) {
                if (s.retry) Button(onClick = { onEvent(OnlineEvent.Retry) }) { Text("Try again") }
                TextButton(onClick = onExit) { Text("Back", color = LocalBrand.current.heroText) }
            }
        is OnlineUiState.Choose ->
            FighterSelect(
                roster = s.selection.roster,
                player = s.player,
                onPickPlayer = { onEvent(OnlineEvent.PickPlayer(it)) },
                rival = Rival.Unknown,
                arena = ArenaChoice.ByMatch,
                stats = s.selection.stats,
                energy = s.selection.energy,
                caps = viewModel.config.conversion,
                action = "FIND RANKED MATCH",
                onAction = { onEvent(OnlineEvent.FindMatch) },
                onBack = onExit,
                footnote =
                    "Ranked: your rating changes with every win and loss. Friend Matches change no rating. " +
                        "Your stats always come from your own workouts.",
                extra = { FriendPanel(s.code, onEvent) },
            )
        is OnlineUiState.Searching -> Searching(s, onEvent)
        is OnlineUiState.Connecting ->
            HeroMessage(if (s.joining) "JOINING YOUR FRIEND" else "OPENING A ROOM", null, busy = true) {
                OutlinedButton(onClick = withSound(Sfx.UI_BACK) { onEvent(OnlineEvent.Cancel) }) {
                    Text("Cancel", color = LocalBrand.current.heroText)
                }
            }
        is OnlineUiState.Hosting -> Hosting(s, onEvent)
        is OnlineUiState.Found -> Found(s)
        is OnlineUiState.Fighting -> Fight(s, viewModel, onExit)
    }
}

@Composable
private fun Searching(
    s: OnlineUiState.Searching,
    onEvent: (OnlineEvent) -> Unit,
) {
    val brand = LocalBrand.current
    val radar = rememberInfiniteTransition(label = "radar")
    val ring by radar.animateFloat(0f, 1f, infiniteRepeatable(tween(RADAR_MS, easing = LinearEasing)), label = "ring")
    Box(
        Modifier
            .fillMaxSize()
            .background(brand.hero)
            .safeDrawingPadding()
            .padding(24.dp)
            .testTag("online_searching"),
    ) {
        Column(
            Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(18.dp, Alignment.CenterVertically),
        ) {
            Box(Modifier.size(RADAR_SIZE.dp), contentAlignment = Alignment.Center) {
                listOf(0f, 1f / 3, 2f / 3).forEach { offset ->
                    val t = (ring + offset) % 1f
                    Box(
                        Modifier
                            .size(RADAR_SIZE.dp)
                            .scale(t)
                            .alpha(1f - t)
                            .border(3.dp, brand.energy, CircleShape),
                    )
                }
                FighterMascot(s.fighter, contentDescription = null, modifier = Modifier.size(150.dp))
            }
            Text(
                "SEARCHING FOR A RIVAL",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Black,
                color = brand.heroText,
            )
            Text(clock(s.waitedSeconds), style = MaterialTheme.typography.displaySmall, color = brand.heroText)
            if (s.promptDue) {
                Surface(shape = MaterialTheme.shapes.large, color = Color.Black.copy(alpha = PANEL_ALPHA)) {
                    Column(Modifier.padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            "No rival yet. Keep waiting?",
                            style = MaterialTheme.typography.titleMedium,
                            color = brand.heroText,
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            modifier = Modifier.padding(top = 10.dp),
                        ) {
                            Button(onClick = { onEvent(OnlineEvent.KeepWaiting) }) { Text("Keep waiting") }
                            OutlinedButton(
                                onClick = { onEvent(OnlineEvent.Cancel) },
                            ) { Text("Stop", color = brand.heroText) }
                        }
                    }
                }
            } else {
                OutlinedButton(
                    onClick = { onEvent(OnlineEvent.Cancel) },
                    modifier = Modifier.testTag("online_cancel"),
                ) {
                    Text("Cancel", color = brand.heroText)
                }
            }
        }
    }
}

/** Play a friend: open a room for a code, or join one by typing the friend's code. */
@Composable
private fun FriendPanel(
    code: String,
    onEvent: (OnlineEvent) -> Unit,
) {
    val brand = LocalBrand.current
    Surface(shape = MaterialTheme.shapes.large, color = Color.Black.copy(alpha = PANEL_ALPHA), modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("PLAY A FRIEND", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Black, color = brand.heroText)
            Button(
                onClick = withSound(Sfx.UI_CONFIRM) { onEvent(OnlineEvent.CreateRoom) },
                shape = MaterialTheme.shapes.large,
                modifier = Modifier.fillMaxWidth().height(52.dp).testTag("online_create_code"),
            ) { Text("CREATE A CODE", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Black) }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = code,
                    onValueChange = { onEvent(OnlineEvent.CodeChanged(it)) },
                    label = { Text("Friend's code") },
                    singleLine = true,
                    keyboardOptions =
                        KeyboardOptions(capitalization = KeyboardCapitalization.Characters, imeAction = ImeAction.Go),
                    keyboardActions = KeyboardActions(onGo = { onEvent(OnlineEvent.JoinRoom) }),
                    textStyle = MaterialTheme.typography.titleLarge.copy(letterSpacing = CODE_SPACING.sp),
                    colors =
                        OutlinedTextFieldDefaults.colors(
                            focusedTextColor = brand.heroText,
                            unfocusedTextColor = brand.heroText,
                            focusedBorderColor = brand.energy,
                            unfocusedBorderColor = brand.heroText.copy(alpha = IDLE_ALPHA),
                            focusedLabelColor = brand.energy,
                            unfocusedLabelColor = brand.heroText,
                            cursorColor = brand.energy,
                        ),
                    modifier = Modifier.weight(1f).testTag("online_code_input"),
                )
                Button(
                    onClick = withSound(Sfx.FIGHT_BUTTON) { onEvent(OnlineEvent.JoinRoom) },
                    enabled = code.length == CODE_LENGTH,
                    modifier = Modifier.height(56.dp).testTag("online_join"),
                ) { Text("JOIN", fontWeight = FontWeight.Black) }
            }
        }
    }
}

/** The room is open: the big code to share, and a share button. */
@Composable
private fun Hosting(
    s: OnlineUiState.Hosting,
    onEvent: (OnlineEvent) -> Unit,
) {
    val brand = LocalBrand.current
    val context = LocalContext.current
    val pulse = rememberInfiniteTransition(label = "hosting")
    val glow by pulse.animateFloat(GLOW_LOW, 1f, infiniteRepeatable(tween(PULSE_MS), RepeatMode.Reverse), label = "glow")
    Box(Modifier.fillMaxSize().background(brand.hero).safeDrawingPadding().padding(24.dp).testTag("online_hosting")) {
        Column(
            Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        ) {
            FighterMascot(s.fighter, contentDescription = null, modifier = Modifier.size(150.dp))
            Text("YOUR FIGHT CODE", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Black, color = brand.heroText)
            Text(
                s.code,
                style = MaterialTheme.typography.displaySmall.copy(letterSpacing = CODE_SPACING.sp),
                fontWeight = FontWeight.Black,
                color = brand.energy,
                modifier =
                    Modifier
                        .alpha(glow)
                        .background(Color.Black.copy(alpha = PANEL_ALPHA), MaterialTheme.shapes.large)
                        .padding(horizontal = 24.dp, vertical = 12.dp)
                        .testTag("online_code"),
            )
            Text(
                "Send this code to your friend. The fight starts as soon as they join.",
                style = MaterialTheme.typography.bodyLarge,
                color = brand.heroText,
                textAlign = TextAlign.Center,
            )
            Button(
                onClick =
                    withSound(Sfx.UI_CONFIRM) {
                        val text = "Fight me in KingMoth! Open Games, Online, and join with code ${s.code}"
                        val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
                        context.startActivity(Intent.createChooser(send, "Share your fight code"))
                    },
                shape = MaterialTheme.shapes.large,
                modifier = Modifier.fillMaxWidth().height(56.dp).testTag("online_share"),
            ) { Text("SHARE CODE", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Black) }
            CircularProgressIndicator(color = brand.energy)
            OutlinedButton(onClick = withSound(Sfx.UI_BACK) { onEvent(OnlineEvent.Cancel) }, modifier = Modifier.testTag("online_close_room")) {
                Text("Close room", color = brand.heroText)
            }
        }
    }
}

@Composable
private fun Found(s: OnlineUiState.Found) {
    val brand = LocalBrand.current
    val pop = rememberInfiniteTransition(label = "found")
    val grow by pop.animateFloat(
        1f,
        VS_PULSE,
        infiniteRepeatable(tween(PULSE_MS), RepeatMode.Reverse),
        label = "found_vs",
    )
    Box(
        Modifier
            .fillMaxSize()
            .background(brand.hero)
            .safeDrawingPadding()
            .padding(24.dp)
            .testTag("online_found"),
    ) {
        Column(
            Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        ) {
            Text(
                if (s.ranked) "RIVAL FOUND!" else "YOUR FRIEND IS HERE!",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Black,
                color = brand.energy,
            )
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    FighterMascot(s.fighter, contentDescription = null, modifier = Modifier.size(140.dp))
                    Text(
                        "YOU",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Black,
                        color = brand.heroText,
                    )
                }
                Text(
                    "VS",
                    style = MaterialTheme.typography.displaySmall,
                    fontWeight = FontWeight.Black,
                    color = brand.heroText,
                    modifier = Modifier.scale(grow),
                )
                Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                    // The rival's Fighter is revealed by the first Match snapshot, when the Arena opens.
                    Box(Modifier.size(140.dp), contentAlignment = Alignment.Center) {
                        Text("?", style = MaterialTheme.typography.displaySmall, color = brand.heroText)
                    }
                    Text(
                        s.opponentName.uppercase(),
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Black,
                        color = brand.heroText,
                        textAlign = TextAlign.Center,
                    )
                    Text(
                        "Rating ${s.opponentRating}",
                        style = MaterialTheme.typography.labelLarge,
                        color = brand.energy,
                    )
                }
            }
            Text("Entering the Arena…", style = MaterialTheme.typography.titleMedium, color = brand.heroText)
        }
    }
}

@Composable
private fun Fight(
    s: OnlineUiState.Fighting,
    viewModel: OnlineViewModel,
    onExit: () -> Unit,
) {
    Landscape()
    Box(Modifier.fillMaxSize()) {
        // The server's MatchEnded message already set the outcome, so the renderer's end report needs no action.
        FightSurface(s.art, s.match, viewModel.config, onMatchEnd = {})
        s.notice?.let {
            Box(Modifier.fillMaxSize().safeDrawingPadding().padding(16.dp), contentAlignment = Alignment.TopCenter) {
                Text(
                    it,
                    color = Color.White,
                    style = MaterialTheme.typography.titleMedium,
                    modifier =
                        Modifier
                            .background(
                                Color.Black.copy(alpha = PANEL_ALPHA),
                                RoundedCornerShape(12.dp),
                            ).padding(12.dp),
                )
            }
        }
        s.outcome?.let { outcome ->
            ResultOverlay(
                title = resultTitle(outcome),
                detail =
                    buildString {
                        append("vs ${s.opponentName}")
                        if (s.ranked) s.newRating?.let { append("  •  Rating $it") } else append("  •  Friend Match")
                        if (s.byForfeit) append("  •  by forfeit")
                    },
                primary = "Play again",
                onPrimary = { viewModel.onEvent(OnlineEvent.Again) },
                secondary = "Leave",
                onSecondary = onExit,
            )
        }
    }
}

/** The result line. The player is side A on screen. */
private fun resultTitle(outcome: MatchOutcome): String =
    when (outcome) {
        is MatchOutcome.Won ->
            when (outcome.side) {
                Side.A -> "YOU WIN!"
                Side.B -> "YOU LOSE"
            }
        MatchOutcome.Draw -> "DRAW"
    }

private fun clock(seconds: Long): String = "%d:%02d".format(seconds / SECONDS_PER_MINUTE, seconds % SECONDS_PER_MINUTE)

private const val RADAR_MS = 1800
private const val RADAR_SIZE = 240
private const val PULSE_MS = 650
private const val VS_PULSE = 1.15f
private const val PANEL_ALPHA = 0.35f
private const val SECONDS_PER_MINUTE = 60
private const val IDLE_ALPHA = 0.5f
private const val GLOW_LOW = 0.6f
private const val CODE_SPACING = 6
