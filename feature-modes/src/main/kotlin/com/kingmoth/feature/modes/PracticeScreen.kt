package com.kingmoth.feature.modes

import android.content.pm.ActivityInfo
import android.os.Build
import android.view.WindowManager
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kingmoth.core.combat.InputMapping
import com.kingmoth.core.config.GameConfig
import com.kingmoth.pixelui.PixelFightView
import com.kingmoth.pixelui.VersusControls
import com.kingmoth.pixelui.VersusScene
import kotlin.random.Random

/** Practice against the computer opponent. */
@Composable
fun PracticeScreen(viewModel: PracticeViewModel = hiltViewModel()) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val s = state
    if (s is PracticeUiState.Fighting) {
        // The fight ignores system insets: it is fullscreen and draws into the cutout.
        Fight(s, viewModel.config, viewModel::onEvent)
        return
    }
    Box(Modifier.fillMaxSize().safeDrawingPadding()) { Page(s, viewModel) }
}

@Composable
private fun Page(
    s: PracticeUiState,
    viewModel: PracticeViewModel,
) {
    when (s) {
        PracticeUiState.Loading -> Text("Loading…", Modifier.padding(24.dp).testTag("practice_loading"))
        is PracticeUiState.Unavailable -> Unavailable(s, viewModel::onEvent)
        is PracticeUiState.Choose -> Choose(s, viewModel.localPlay, viewModel::onEvent)
        is PracticeUiState.Fighting -> Fight(s, viewModel.config, viewModel::onEvent)
        is PracticeUiState.Finished -> Finished(s, viewModel::onEvent)
    }
}

@Composable
private fun Unavailable(
    s: PracticeUiState.Unavailable,
    onEvent: (PracticeEvent) -> Unit,
) {
    Column(Modifier.padding(24.dp).testTag("practice_unavailable"), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(s.message)
        if (s.retry) Button(onClick = { onEvent(PracticeEvent.Retry) }) { Text("Retry") }
    }
}

@Composable
private fun Choose(
    s: PracticeUiState.Choose,
    local: Boolean,
    onEvent: (PracticeEvent) -> Unit,
) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Practice vs computer", style = MaterialTheme.typography.headlineSmall)
        val st = s.stats
        Text("Your Fighter: health ${st.health}, armor ${st.armor}, attack ${st.attack}, energy ${s.energy}")
        Text("The computer fights with the same stats. Nothing is recorded.")
        if (local) Text("Local mode: your Fighter is built from the workouts saved on this phone.")
        Text("You play", style = MaterialTheme.typography.titleMedium)
        Roster(s.roster, s.player, "you") { onEvent(PracticeEvent.PickPlayer(it)) }
        Text("Computer plays", style = MaterialTheme.typography.titleMedium)
        Roster(s.roster, s.opponent, "cpu") { onEvent(PracticeEvent.PickOpponent(it)) }
        Text("Arena", style = MaterialTheme.typography.titleMedium)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(s.arenas) { arena ->
                FilterChip(
                    selected = arena == s.arena,
                    onClick = { onEvent(PracticeEvent.PickArena(arena)) },
                    label = { Text(arena.replace('_', ' ')) },
                )
            }
        }
        Button(
            onClick = { onEvent(PracticeEvent.Start(Random.nextLong())) },
            modifier = Modifier.fillMaxWidth().testTag("practice_start"),
        ) { Text("Fight") }
    }
}

@Composable
private fun Roster(
    roster: List<RosterEntry>,
    selected: String,
    tag: String,
    onPick: (String) -> Unit,
) {
    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(roster) { f ->
            Card(
                onClick = { onPick(f.id) },
                border = if (f.id == selected) BorderStroke(3.dp, MaterialTheme.colorScheme.primary) else null,
                modifier = Modifier.testTag("${tag}_${f.id}"),
            ) {
                Column(Modifier.padding(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    val image = remember(f.portrait) { f.portrait.asImageBitmap() }
                    Image(image, f.name, Modifier.size(96.dp), filterQuality = FilterQuality.None)
                    Text(f.name, style = MaterialTheme.typography.labelLarge)
                    Text(f.specialName, style = MaterialTheme.typography.labelSmall)
                }
            }
        }
    }
}

/** The Match itself, in landscape, drawn by the PixelRenderer. A new seed starts a new Match. */
@Composable
private fun Fight(
    s: PracticeUiState.Fighting,
    config: GameConfig,
    onEvent: (PracticeEvent) -> Unit,
) {
    Landscape()
    key(s.match) {
        AndroidView(
            factory = { context ->
                PixelFightView(
                    context = context,
                    scene = VersusScene(s.art, config.fighters, config.combat.jump.airTicks, config.combat.arenaWidth),
                    driver = s.match,
                    controls = VersusControls(InputMapping(config.controls)),
                    ticksPerSecond = config.combat.ticksPerSecond,
                    onMatchEnd = { onEvent(PracticeEvent.Ended(it)) },
                )
            },
            modifier = Modifier.fillMaxSize().testTag("practice_fight"),
        )
    }
}

@Composable
private fun Finished(
    s: PracticeUiState.Finished,
    onEvent: (PracticeEvent) -> Unit,
) {
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                if (s.won) "You win" else "The computer wins",
                style = MaterialTheme.typography.headlineMedium,
                modifier = Modifier.testTag("practice_result"),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Button(onClick = { onEvent(PracticeEvent.Rematch(Random.nextLong())) }) { Text("Rematch") }
                OutlinedButton(onClick = { onEvent(PracticeEvent.Back) }) { Text("Change Fighters") }
            }
        }
    }
}

/**
 * Immersive fullscreen while composed: landscape, no status or navigation bars (a swipe from the edge shows them
 * briefly), and drawing into the camera cutout. Everything is given back afterwards.
 */
@Composable
private fun Landscape() {
    val activity = LocalActivity.current ?: return
    DisposableEffect(activity) {
        val window = activity.window
        val bars = WindowCompat.getInsetsController(window, window.decorView)
        val orientation = activity.requestedOrientation
        // Drawing into the camera cutout exists from Android 9; older phones simply keep it black.
        val cutouts = Build.VERSION.SDK_INT >= Build.VERSION_CODES.P
        val cutout = if (cutouts) window.attributes.layoutInDisplayCutoutMode else null
        activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        if (cutouts) {
            window.attributes =
                window.attributes.apply {
                    layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                }
        }
        bars.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        bars.hide(WindowInsetsCompat.Type.systemBars())
        onDispose {
            bars.show(WindowInsetsCompat.Type.systemBars())
            if (cutouts &&
                cutout != null
            ) {
                window.attributes = window.attributes.apply { layoutInDisplayCutoutMode = cutout }
            }
            activity.requestedOrientation = orientation
        }
    }
}
