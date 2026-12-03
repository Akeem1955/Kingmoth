package com.kingmoth.feature.modes

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.kingmoth.core.combat.MatchOutcome
import com.kingmoth.core.combat.Side
import com.kingmoth.core.config.GameConfig
import com.kingmoth.data.MatchEntry
import com.kingmoth.data.RankedEvent
import com.kingmoth.data.RankedMatchRepository
import com.kingmoth.pixelui.AssetLoadResult
import com.kingmoth.pixelui.AssetLoader
import com.kingmoth.pixelui.VersusArt
import com.kingmoth.protocol.InputAction
import com.kingmoth.protocol.MatchOutcomeDto
import com.kingmoth.protocol.MatchSnapshot
import com.kingmoth.protocol.ServerMsg
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Named

/** The online ranked screen's state. */
sealed interface OnlineUiState {
    /** Fetching the player's pool and the art. */
    data object Loading : OnlineUiState

    /** Online play cannot go on. [retry] offers to try again. */
    data class Unavailable(
        val message: String,
        val retry: Boolean,
    ) : OnlineUiState

    /** Choosing the Fighter, then a ranked Match or a friend Match. [code] is the friend code being typed. */
    data class Choose(
        val selection: Selection.Ready,
        val player: String,
        val code: String,
    ) : OnlineUiState

    /** In the ranked queue. [promptDue] asks whether to keep waiting. */
    data class Searching(
        val fighter: String,
        val waitedSeconds: Long,
        val promptDue: Boolean,
    ) : OnlineUiState

    /** Opening a friend room or joining one with a code, until the server answers. */
    data class Connecting(
        val fighter: String,
        val joining: Boolean,
    ) : OnlineUiState

    /** A friend room is open with [code]; waiting for the friend to join. */
    data class Hosting(
        val fighter: String,
        val code: String,
    ) : OnlineUiState

    /** Paired with an opponent; the Match art is loading. [ranked] is false for a friend Match. */
    data class Found(
        val fighter: String,
        val opponentName: String,
        val opponentRating: Int,
        val ranked: Boolean,
    ) : OnlineUiState

    /**
     * The Match is on, or over when [outcome] is set. [notice] tells the player about a dropped opponent. The
     * player is side A on screen.
     */
    data class Fighting(
        val art: VersusArt,
        val match: OnlineMatch,
        val opponentName: String,
        val opponentRating: Int,
        val ranked: Boolean,
        val outcome: MatchOutcome?,
        val newRating: Int?,
        val byForfeit: Boolean,
        val notice: String?,
    ) : OnlineUiState
}

/** What the player does on the online screen. */
sealed interface OnlineEvent {
    /** Try loading again. */
    data object Retry : OnlineEvent

    /** Pick the Fighter to queue with. */
    data class PickPlayer(
        val id: String,
    ) : OnlineEvent

    /** Join the ranked queue. */
    data object FindMatch : OnlineEvent

    /** Open a friend room and get a code to share. */
    data object CreateRoom : OnlineEvent

    /** The friend code being typed changed. */
    data class CodeChanged(
        val code: String,
    ) : OnlineEvent

    /** Join a friend's room with the typed code. */
    data object JoinRoom : OnlineEvent

    /** Leave the queue or close the friend room. */
    data object Cancel : OnlineEvent

    /** Keep waiting after the queue prompt. */
    data object KeepWaiting : OnlineEvent

    /** After a Match: back to choosing a Fighter. */
    data object Again : OnlineEvent
}

/**
 * Ranked online Matches. The server pairs players, runs the authoritative Combat_Engine with stats and energy from
 * each player's Workout_Ledger, and streams the state; this screen only queues, sends inputs and draws.
 */
@HiltViewModel
class OnlineViewModel
    @Inject
    constructor(
        val config: GameConfig,
        private val selection: SelectionLoader,
        private val ranked: RankedMatchRepository,
        private val assets: AssetLoader,
        @Named("art") private val io: CoroutineDispatcher,
    ) : ViewModel() {
        private val mutable = MutableStateFlow<OnlineUiState>(OnlineUiState.Loading)
        private var session: Job? = null
        private var matchId: String? = null
        private var pendingSnapshot: MatchSnapshot? = null
        private var loadingArt = false
        private var arenas: List<String> = emptyList()

        /** The current state. */
        val state: StateFlow<OnlineUiState> = mutable.asStateFlow()

        init {
            load()
        }

        /** Handles one event. */
        fun onEvent(event: OnlineEvent) {
            when (event) {
                OnlineEvent.Retry, OnlineEvent.Again -> load()
                is OnlineEvent.PickPlayer ->
                    mutable.update { s -> if (s is OnlineUiState.Choose) s.copy(player = event.id) else s }
                OnlineEvent.FindMatch -> (mutable.value as? OnlineUiState.Choose)?.let { enter(it.player, MatchEntry.Ranked) }
                OnlineEvent.CreateRoom -> (mutable.value as? OnlineUiState.Choose)?.let { enter(it.player, MatchEntry.CreateRoom) }
                is OnlineEvent.CodeChanged ->
                    mutable.update { s -> if (s is OnlineUiState.Choose) s.copy(code = cleanCode(event.code)) else s }
                OnlineEvent.JoinRoom ->
                    (mutable.value as? OnlineUiState.Choose)?.takeIf { it.code.length == CODE_LENGTH }?.let {
                        enter(it.player, MatchEntry.JoinRoom(it.code))
                    }
                OnlineEvent.Cancel -> load()
                OnlineEvent.KeepWaiting ->
                    mutable.update { s -> if (s is OnlineUiState.Searching) s.copy(promptDue = false) else s }
            }
        }

        private fun load() {
            stopSession()
            mutable.value = OnlineUiState.Loading
            viewModelScope.launch {
                mutable.value =
                    when (val loaded = selection.load()) {
                        is Selection.Blocked -> OnlineUiState.Unavailable(loaded.message, loaded.retry)
                        is Selection.Ready -> {
                            arenas = loaded.arenas.map { it.id }
                            OnlineUiState.Choose(loaded, loaded.roster.first().id, code = "")
                        }
                    }
            }
        }

        private fun enter(
            fighter: String,
            entry: MatchEntry,
        ) {
            stopSession()
            val inputs = Channel<InputAction>(Channel.UNLIMITED)
            mutable.value =
                when (entry) {
                    MatchEntry.Ranked -> OnlineUiState.Searching(fighter, waitedSeconds = 0, promptDue = false)
                    MatchEntry.CreateRoom -> OnlineUiState.Connecting(fighter, joining = false)
                    is MatchEntry.JoinRoom -> OnlineUiState.Connecting(fighter, joining = true)
                }
            session =
                viewModelScope.launch {
                    ranked.session(entry, fighter, inputs.receiveAsFlow()).collect { handle(it, fighter, inputs) }
                }
        }

        /** Keeps only letters and digits, uppercased, up to the code length. */
        private fun cleanCode(text: String): String =
            text.filter { it.isLetterOrDigit() }.uppercase().take(CODE_LENGTH)

        private fun handle(
            event: RankedEvent,
            fighter: String,
            inputs: Channel<InputAction>,
        ) {
            when (event) {
                is RankedEvent.Message -> message(event.msg, fighter, inputs)
                RankedEvent.Closed -> if (!ended()) fail("The connection to the server closed.")
                RankedEvent.SignedOut ->
                    mutable.value =
                        OnlineUiState.Unavailable("Sign in again to play online.", retry = false)
                is RankedEvent.Failed -> fail("The server is unreachable: ${event.cause}")
            }
        }

        private fun message(
            msg: ServerMsg,
            fighter: String,
            inputs: Channel<InputAction>,
        ) {
            when (msg) {
                is ServerMsg.Queued ->
                    mutable.update { s ->
                        if (s is OnlineUiState.Searching) {
                            s.copy(
                                waitedSeconds = msg.waitedSeconds,
                                promptDue = msg.promptDue,
                            )
                        } else {
                            s
                        }
                    }
                is ServerMsg.RoomCreated -> mutable.value = OnlineUiState.Hosting(fighter, msg.code)
                is ServerMsg.Matched -> {
                    matchId = msg.matchId
                    mutable.value = OnlineUiState.Found(fighter, msg.opponentUsername, msg.opponentRating, msg.ranked)
                }
                is ServerMsg.Snapshot -> snapshot(msg.state, inputs)
                // A rejected input is one the server had no room for in that tick; the next tick's inputs follow.
                is ServerMsg.InputRejected -> Unit
                is ServerMsg.OpponentDisconnected ->
                    mutable.update { s ->
                        if (s is OnlineUiState.Fighting) {
                            s.copy(notice = "Your opponent dropped. They have ${msg.secondsToReconnect} s to return.")
                        } else {
                            s
                        }
                    }
                is ServerMsg.MatchEnded -> ended(msg)
                is ServerMsg.Error -> fail(msg.message)
            }
        }

        private fun snapshot(
            snapshot: MatchSnapshot,
            inputs: Channel<InputAction>,
        ) {
            when (val s = mutable.value) {
                is OnlineUiState.Fighting -> {
                    s.match.update(snapshot)
                    if (s.notice != null && snapshot.tick > 0) mutable.value = s.copy(notice = null)
                }
                is OnlineUiState.Found -> {
                    pendingSnapshot = snapshot
                    if (!loadingArt) loadArt(s, snapshot, inputs)
                }
                is OnlineUiState.Loading, is OnlineUiState.Unavailable, is OnlineUiState.Choose,
                is OnlineUiState.Searching, is OnlineUiState.Connecting, is OnlineUiState.Hosting,
                -> Unit
            }
        }

        /** Loads the Arena and both Fighters once the first snapshot names the opponent's Fighter. */
        private fun loadArt(
            found: OnlineUiState.Found,
            first: MatchSnapshot,
            inputs: Channel<InputAction>,
        ) {
            loadingArt = true
            // Both players derive the same Arena from the Match id, since the protocol does not carry one.
            val arena =
                arenas[
                    Math.floorMod(
                        checkNotNull(matchId) { "a snapshot follows Matched" }.hashCode(),
                        arenas.size,
                    ),
                ]
            viewModelScope.launch {
                val loaded =
                    withContext(io) { assets.loadVersus(arena, setOf(first.you.fighterId, first.opponent.fighterId)) }
                loadingArt = false
                mutable.value =
                    when (loaded) {
                        is AssetLoadResult.Loaded -> {
                            val match = OnlineMatch(config, pendingSnapshot ?: first, inputs)
                            OnlineUiState.Fighting(
                                loaded.art,
                                match,
                                found.opponentName,
                                found.opponentRating,
                                ranked = found.ranked,
                                outcome = null,
                                newRating = null,
                                byForfeit = false,
                                notice = null,
                            )
                        }
                        is AssetLoadResult.Failed ->
                            OnlineUiState.Unavailable("${loaded.asset} failed to load: ${loaded.reason}", retry = true)
                    }
            }
        }

        private fun ended(msg: ServerMsg.MatchEnded) {
            val outcome =
                when (msg.outcome) {
                    MatchOutcomeDto.WON -> MatchOutcome.Won(Side.A)
                    MatchOutcomeDto.LOST -> MatchOutcome.Won(Side.B)
                    MatchOutcomeDto.DRAW -> MatchOutcome.Draw
                }
            when (val s = mutable.value) {
                is OnlineUiState.Fighting -> {
                    s.match.end(outcome)
                    mutable.value =
                        s.copy(outcome = outcome, newRating = msg.newRating, byForfeit = msg.byForfeit, notice = null)
                }
                is OnlineUiState.Loading, is OnlineUiState.Unavailable, is OnlineUiState.Choose,
                is OnlineUiState.Searching, is OnlineUiState.Found, is OnlineUiState.Connecting,
                is OnlineUiState.Hosting,
                -> fail("The Match ended before it could be shown. Your rating is now ${msg.newRating}.")
            }
            stopSession()
        }

        private fun ended(): Boolean = (mutable.value as? OnlineUiState.Fighting)?.outcome != null

        private fun fail(message: String) {
            stopSession()
            mutable.value = OnlineUiState.Unavailable(message, retry = true)
        }

        private fun stopSession() {
            session?.cancel()
            session = null
            matchId = null
            pendingSnapshot = null
            loadingArt = false
        }
    }

/** How many characters a friend code has; the server issues codes of this length. */
internal const val CODE_LENGTH = 6
