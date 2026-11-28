package com.kingmoth.feature.modes

import android.graphics.Bitmap
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.kingmoth.core.combat.Side
import com.kingmoth.core.config.GameConfig
import com.kingmoth.core.stats.ConversionResult
import com.kingmoth.core.stats.FighterStats
import com.kingmoth.core.stats.PoolInput
import com.kingmoth.core.stats.StatConverter
import com.kingmoth.data.LocalRepsRepository
import com.kingmoth.data.StatsRepository
import com.kingmoth.data.remote.ApiResult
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

/** A roster Fighter on the selection screen. */
data class RosterEntry(
    val id: String,
    val name: String,
    val specialName: String,
    val portrait: Bitmap,
)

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
        val arenas: List<String>,
        val player: String,
        val opponent: String,
        val arena: String,
        val stats: FighterStats,
        val energy: Int,
    ) : PracticeUiState

    /** The Match is running. [match] lives here so a rotation does not restart it. */
    data class Fighting(
        val setup: PracticeSetup,
        val art: VersusArt,
        val match: PracticeMatch,
    ) : PracticeUiState

    /** The Match is over. */
    data class Finished(
        val won: Boolean,
        val setup: PracticeSetup,
        val art: VersusArt,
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

    /** The renderer reported the winner. */
    data class Ended(
        val winner: Side,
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
        private val stats: StatsRepository,
        private val localReps: LocalRepsRepository,
        @Named("apiBaseUrl") baseUrl: String,
        private val assets: AssetLoader,
        @Named("art") private val io: CoroutineDispatcher,
    ) : ViewModel() {
        private val mutable = MutableStateFlow<PracticeUiState>(PracticeUiState.Loading)

        /** No server is configured, so the Fighter is built from this device's own workouts. */
        val localPlay: Boolean = baseUrl.isBlank()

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
                is PracticeEvent.Ended -> (s as? PracticeUiState.Fighting)?.let { finish(it, event.winner) }
                is PracticeEvent.Rematch ->
                    (s as? PracticeUiState.Finished)?.let {
                        val setup = it.setup.copy(seed = event.seed)
                        mutable.value = PracticeUiState.Fighting(setup, it.art, PracticeMatch(config, setup))
                    }
                PracticeEvent.Back -> load()
            }
        }

        private fun updateChoice(change: (PracticeUiState.Choose) -> PracticeUiState.Choose) {
            (mutable.value as? PracticeUiState.Choose)?.let { mutable.value = change(it) }
        }

        private fun finish(
            fighting: PracticeUiState.Fighting,
            winner: Side,
        ) {
            mutable.value = PracticeUiState.Finished(winner == Side.A, fighting.setup, fighting.art)
        }

        private fun load() {
            mutable.value = PracticeUiState.Loading
            viewModelScope.launch { mutable.value = if (localPlay) localPool() else serverPool() }
        }

        /** Local play: the Fighter comes from the Camera_Verified Reps saved on this device, as in Modes 1 and 3. */
        private suspend fun localPool(): PracticeUiState =
            when (val derived = StatConverter.derive(PoolInput.Duel(localReps.counts()), config.conversion)) {
                is ConversionResult.Ok -> choose(derived.derived.stats, derived.derived.energy)
                is ConversionResult.Rejected ->
                    PracticeUiState.Unavailable(
                        derived.problems.joinToString { "${it.field}: ${it.reason}" },
                        retry = false,
                    )
            }

        /** With a server: the lifetime pool the server derived from the Workout_Ledger. */
        private suspend fun serverPool(): PracticeUiState =
            when (val pool = stats.lifetime()) {
                is ApiResult.Ok -> {
                    val p = pool.value
                    choose(FighterStats(p.health, p.armor, p.attack, p.stamina), p.energy)
                }
                is ApiResult.Refused -> PracticeUiState.Unavailable(pool.error.message, retry = true)
                ApiResult.SignedOut -> PracticeUiState.Unavailable("Sign in again to practice.", retry = false)
                is ApiResult.Offline -> PracticeUiState.Unavailable("The server is unreachable.", retry = true)
            }

        private suspend fun choose(
            fighterStats: FighterStats,
            energy: Int,
        ): PracticeUiState {
            val withArt = withContext(io) { assets.withArt(config.fighters.fighters.map { it.id }) }
            val roster = config.fighters.fighters.filter { it.id in withArt }
            val arenas = withContext(io) { assets.arenaIds() }
            val blocker =
                when {
                    !StatConverter.canEnter(fighterStats) -> NO_HEALTH
                    arenas.isEmpty() -> "No Arena art is installed."
                    roster.size < 2 -> "At least two Fighters need art to practice."
                    else -> null
                }
            if (blocker != null) return PracticeUiState.Unavailable(blocker, retry = false)
            val portraits = withContext(io) { assets.loadPortraits(roster.map { it.id }) }
            return portraits.fold(
                onSuccess = { images ->
                    PracticeUiState.Choose(
                        roster = roster.map { RosterEntry(it.id, it.name, it.special.name, images.getValue(it.id)) },
                        arenas = arenas,
                        player = roster.first().id,
                        opponent = roster.last().id,
                        arena = arenas.first(),
                        stats = fighterStats,
                        energy = energy,
                    )
                },
                onFailure = { PracticeUiState.Unavailable("Fighter art failed to load: ${it.message}", retry = true) },
            )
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
                            PracticeUiState.Fighting(
                                setup,
                                loaded.art,
                                PracticeMatch(config, setup),
                            )
                        is AssetLoadResult.Failed ->
                            PracticeUiState.Unavailable(
                                "${loaded.asset} failed to load: ${loaded.reason}",
                                retry = true,
                            )
                    }
            }
        }

        private companion object {
            const val NO_HEALTH =
                "Your Fighter has no health yet. Do squats, lunges, jumping jacks or high knees to build it."
        }
    }
