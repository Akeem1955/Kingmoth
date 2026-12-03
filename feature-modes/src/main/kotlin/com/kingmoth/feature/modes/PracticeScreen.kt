package com.kingmoth.feature.modes

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kingmoth.core.combat.MatchOutcome
import com.kingmoth.core.combat.Side
import com.kingmoth.core.config.GameConfig
import com.kingmoth.pixelui.theme.LocalBrand
import kotlin.random.Random

/** Practice against the computer opponent. [onExit] leaves the screen. */
@Composable
fun PracticeScreen(
    onExit: () -> Unit,
    viewModel: PracticeViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val onEvent = viewModel::onEvent
    when (val s = state) {
        PracticeUiState.Loading -> HeroMessage("GET READY", null, busy = true) {}
        is PracticeUiState.Unavailable ->
            HeroMessage("PRACTICE CAN'T START", s.message, busy = false) {
                if (s.retry) Button(onClick = { onEvent(PracticeEvent.Retry) }) { Text("Retry") }
                TextButton(onClick = onExit) { Text("Back", color = LocalBrand.current.heroText) }
            }
        is PracticeUiState.Choose ->
            FighterSelect(
                roster = s.roster,
                player = s.player,
                onPickPlayer = { onEvent(PracticeEvent.PickPlayer(it)) },
                rival = Rival.Computer(s.opponent) { onEvent(PracticeEvent.PickOpponent(it)) },
                arena = ArenaChoice.Pick(s.arenas, s.arena) { onEvent(PracticeEvent.PickArena(it)) },
                stats = s.stats,
                energy = s.energy,
                caps = viewModel.config.conversion,
                action = "FIGHT!",
                onAction = { onEvent(PracticeEvent.Start(Random.nextLong())) },
                onBack = onExit,
                footnote =
                    buildString {
                        append("The computer fights with your stats. Nothing is recorded.")
                        if (viewModel.localPlay) {
                            append(
                                " Local mode: your Fighter is built from the workouts on this phone.",
                            )
                        }
                    },
            )
        is PracticeUiState.Fighting -> Fight(s, viewModel.config, onEvent)
    }
}

/** The Match itself, in landscape, drawn by the PixelRenderer. A new Match starts a new surface. */
@Composable
private fun Fight(
    s: PracticeUiState.Fighting,
    config: GameConfig,
    onEvent: (PracticeEvent) -> Unit,
) {
    Landscape()
    Box(Modifier.fillMaxSize()) {
        // One surface for every Match: a rematch restarts it instead of recreating it.
        FightSurface(s.art, s.match, config) { onEvent(PracticeEvent.Ended(it)) }
        s.outcome?.let { outcome ->
            ResultOverlay(
                title = resultText(outcome),
                detail = null,
                primary = "Rematch",
                onPrimary = { onEvent(PracticeEvent.Rematch(Random.nextLong())) },
                secondary = "Change Fighters",
                onSecondary = { onEvent(PracticeEvent.Back) },
            )
        }
    }
}

/** The result line. The player is side A and the computer side B. */
private fun resultText(outcome: MatchOutcome): String =
    when (outcome) {
        is MatchOutcome.Won ->
            when (outcome.side) {
                Side.A -> "YOU WIN!"
                Side.B -> "THE COMPUTER WINS"
            }
        MatchOutcome.Draw -> "DRAW"
    }
