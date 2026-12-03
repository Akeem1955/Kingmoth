package com.kingmoth.feature.modes

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.kingmoth.core.combat.MatchOutcome
import com.kingmoth.core.config.GameConfig
import com.kingmoth.core.stats.FighterStats
import com.kingmoth.pixelui.AssetLoadResult
import com.kingmoth.pixelui.AssetLoader
import com.kingmoth.pixelui.VersusArt
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Named

/** The practice screen's state. */
sealed interface PracticeUiState {
    /** Fetching the player's stats and the art. */
    data object Loading : PracticeUiState

    /** Practice cannot start. [retry] is false when only working out can fix it. */
    data class Unavailable(
        val message: String,
        val retry: Boolean,
    ) : PracticeUiState

    /** Choosing both Fighters and the Arena. */
    data class Choose(
        val roster: List<RosterEntry>,
        val arenas: List<ArenaEntry>,
        val player: String,
        val opponent: String,
        val arena: String,
        val stats: FighterStats,
        val energy: Int,
    ) : PracticeUiState

    /**
     * The Match is running, or is over when [outcome] is set. [match] lives here so a rotation does not restart
     * it, and the ended Match stays on screen under the result. The player is side A, the computer side B.
     */
    data class Fighting(
        val setup: PracticeSetup,
        val art: VersusArt,
        val match: PracticeMatch,
        val outcome: MatchOutcome?,
    ) : PracticeUiState
}

/** What the player does on the practice screen. */
sealed interface PracticeEvent {
    /** Try loading again. */
    data object Retry : PracticeEvent

    /** Pick the player's Fighter. */
    data class PickPlayer(
        val id: String,
    ) : PracticeEvent

    /** Pick the computer's Fighter. */
    data class PickOpponent(
        val id: String,
    ) : PracticeEvent

    /** Pick the Arena. */
    data class PickArena(
        val id: String,
    ) : PracticeEvent

    /** Start the Match. [seed] drives the computer opponent. */
    data class Start(
        val seed: Long,
    ) : PracticeEvent

    /** The renderer reported how the Match ended. */
    data class Ended(
        val outcome: MatchOutcome,
    ) : PracticeEvent

    /** Fight again with the same choices. */
    data class Rematch(
        val seed: Long,
    ) : PracticeEvent

    /** Back to the selection screen. */
    data object Back : PracticeEvent
}

/**
 * A practice Match against the computer opponent. The player's Fighter_Stats and energy come from the server's
 * lifetime pool; the opponent mirrors them, and practice records nothing.
 */
@HiltViewModel
class PracticeViewModel
    @Inject
    constructor(
        val config: GameConfig,
        private val selection: SelectionLoader,
        private val assets: AssetLoader,
        @Named("art") private val io: CoroutineDispatcher,
    ) : ViewModel() {
        private val mutable = MutableStateFlow<PracticeUiState>(PracticeUiState.Loading)

        /** No server is configured, so the Fighter is built from this device's own workouts. */
        val localPlay: Boolean = selection.localPlay

        /** The current state. */
        val state: StateFlow<PracticeUiState> = mutable.asStateFlow()

        init {
            load()
        }

        /** Handles one event. */
        fun onEvent(event: PracticeEvent) {
            val s = mutable.value
            when (event) {
                PracticeEvent.Retry -> load()
                is PracticeEvent.PickPlayer -> updateChoice { it.copy(player = event.id) }
                is PracticeEvent.PickOpponent -> updateChoice { it.copy(opponent = event.id) }
                is PracticeEvent.PickArena -> updateChoice { it.copy(arena = event.id) }
                is PracticeEvent.Start -> (s as? PracticeUiState.Choose)?.let { start(it, event.seed) }
                is PracticeEvent.Ended -> (s as? PracticeUiState.Fighting)?.let { finish(it, event.outcome) }
                is PracticeEvent.Rematch ->
                    (s as? PracticeUiState.Fighting)?.takeIf { it.outcome != null }?.let {
                        val setup = it.setup.copy(seed = event.seed)
                        mutable.value = PracticeUiState.Fighting(setup, it.art, PracticeMatch(config, setup), null)
                    }
                PracticeEvent.Back -> load()
            }
        }

        private fun updateChoice(change: (PracticeUiState.Choose) -> PracticeUiState.Choose) {
            (mutable.value as? PracticeUiState.Choose)?.let { mutable.value = change(it) }
        }

        private fun finish(
            fighting: PracticeUiState.Fighting,
            outcome: MatchOutcome,
        ) {
            if (fighting.outcome == null) mutable.value = fighting.copy(outcome = outcome)
        }

        private fun load() {
            mutable.value = PracticeUiState.Loading
            viewModelScope.launch {
                mutable.value =
                    when (val loaded = selection.load()) {
                        is Selection.Blocked -> PracticeUiState.Unavailable(loaded.message, loaded.retry)
                        is Selection.Ready ->
                            PracticeUiState.Choose(
                                roster = loaded.roster,
                                arenas = loaded.arenas,
                                player = loaded.roster.first().id,
                                opponent = loaded.roster.last().id,
                                arena = loaded.arenas.first().id,
                                stats = loaded.stats,
                                energy = loaded.energy,
                            )
                    }
            }
        }

        private fun start(
            choose: PracticeUiState.Choose,
            seed: Long,
        ) {
            val setup = PracticeSetup(choose.player, choose.opponent, choose.arena, choose.stats, choose.energy, seed)
            mutable.value = PracticeUiState.Loading
            viewModelScope.launch {
                val loaded =
                    withContext(
                        io,
                    ) { assets.loadVersus(setup.arena, setOf(setup.playerFighter, setup.opponentFighter)) }
                mutable.value =
                    when (loaded) {
                        is AssetLoadResult.Loaded ->
                            PracticeUiState.Fighting(setup, loaded.art, PracticeMatch(config, setup), null)
                        is AssetLoadResult.Failed ->
                            PracticeUiState.Unavailable(
                                "${loaded.asset} failed to load: ${loaded.reason}",
                                retry = true,
                            )
                    }
            }
        }
    }
