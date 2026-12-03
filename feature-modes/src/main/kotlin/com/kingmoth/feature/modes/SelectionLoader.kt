package com.kingmoth.feature.modes

import android.graphics.Bitmap
import com.kingmoth.core.config.GameConfig
import com.kingmoth.core.stats.ConversionResult
import com.kingmoth.core.stats.FighterStats
import com.kingmoth.core.stats.PoolInput
import com.kingmoth.core.stats.StatConverter
import com.kingmoth.data.LocalRepsRepository
import com.kingmoth.data.StatsRepository
import com.kingmoth.data.remote.ApiResult
import com.kingmoth.pixelui.AssetLoader
import com.kingmoth.pixelui.specialDescription
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Named

/** A roster Fighter on a selection screen. */
data class RosterEntry(
    val id: String,
    val name: String,
    val specialName: String,
    val specialText: String,
    val portrait: Bitmap,
)

/** An Arena on a selection screen, with a small preview of its art. */
data class ArenaEntry(
    val id: String,
    val name: String,
    val preview: Bitmap,
)

/** What a selection screen can offer, or why it cannot. */
sealed interface Selection {
    /** Everything needed to choose: Fighters with art, Arenas, and the player's own stats and energy. */
    data class Ready(
        val roster: List<RosterEntry>,
        val arenas: List<ArenaEntry>,
        val stats: FighterStats,
        val energy: Int,
    ) : Selection

    /** Nothing can be chosen. [retry] is false when only working out or installing art can fix it. */
    data class Blocked(
        val message: String,
        val retry: Boolean,
    ) : Selection
}

/**
 * Loads what the Fighter selection screens show: the player's pool (from this phone's workouts in local mode,
 * otherwise from the server's Workout_Ledger), the roster Fighters whose art is installed and the Arenas.
 */
class SelectionLoader
    @Inject
    constructor(
        private val config: GameConfig,
        private val stats: StatsRepository,
        private val localReps: LocalRepsRepository,
        @Named("apiBaseUrl") baseUrl: String,
        private val assets: AssetLoader,
        @Named("art") private val io: CoroutineDispatcher,
    ) {
        /** No server is configured, so the Fighter is built from this device's own workouts. */
        val localPlay: Boolean = baseUrl.isBlank()

        /** Loads the selection. */
        suspend fun load(): Selection = if (localPlay) localPool() else serverPool()

        /** Local play: the Fighter comes from the Camera_Verified Reps saved on this device, as in Modes 1 and 3. */
        private suspend fun localPool(): Selection =
            when (val derived = StatConverter.derive(PoolInput.Duel(localReps.counts()), config.conversion)) {
                is ConversionResult.Ok -> withArt(derived.derived.stats, derived.derived.energy)
                is ConversionResult.Rejected ->
                    Selection.Blocked(derived.problems.joinToString { "${it.field}: ${it.reason}" }, retry = false)
            }

        /** With a server: the lifetime pool the server derived from the Workout_Ledger. */
        private suspend fun serverPool(): Selection =
            when (val pool = stats.lifetime()) {
                is ApiResult.Ok -> {
                    val p = pool.value
                    withArt(FighterStats(p.health, p.armor, p.attack, p.stamina), p.energy)
                }
                is ApiResult.Refused -> Selection.Blocked(pool.error.message, retry = true)
                ApiResult.SignedOut -> Selection.Blocked("Sign in again to fight.", retry = false)
                is ApiResult.Offline -> Selection.Blocked("The server is unreachable.", retry = true)
            }

        private suspend fun withArt(
            fighterStats: FighterStats,
            energy: Int,
        ): Selection {
            val shipped = withContext(io) { assets.withArt(config.fighters.fighters.map { it.id }) }.toSet()
            val roster = config.fighters.fighters.filter { it.id in shipped }
            val arenaIds = withContext(io) { assets.arenaIds() }
            val blocker =
                when {
                    !StatConverter.canEnter(fighterStats) -> NO_HEALTH
                    arenaIds.isEmpty() -> "No Arena art is installed."
                    roster.size < 2 -> "At least two Fighters need art to fight."
                    else -> null
                }
            if (blocker != null) return Selection.Blocked(blocker, retry = false)
            val images =
                withContext(io) {
                    assets.loadPortraits(roster.map { it.id }).mapCatching { portraits ->
                        portraits to assets.loadArenaPreviews(arenaIds).getOrThrow()
                    }
                }
            return images.fold(
                onSuccess = { (portraits, previews) ->
                    Selection.Ready(
                        roster =
                            roster.map {
                                RosterEntry(
                                    it.id,
                                    it.name,
                                    it.special.name,
                                    specialDescription(it.special.effect),
                                    portraits.getValue(it.id),
                                )
                            },
                        arenas = arenaIds.map { ArenaEntry(it, arenaName(it), previews.getValue(it)) },
                        stats = fighterStats,
                        energy = energy,
                    )
                },
                onFailure = { Selection.Blocked("Fight art failed to load: ${it.message}", retry = true) },
            )
        }

        private companion object {
            const val NO_HEALTH =
                "Your Fighter has no health yet. Do squats, lunges, jumping jacks or high knees to build it."
        }
    }

/** An Arena id as a title, such as "Moonlit Shrine" for `moonlit_shrine`. */
internal fun arenaName(id: String): String =
    id.split('_').joinToString(" ") { word -> word.replaceFirstChar { it.uppercase() } }
