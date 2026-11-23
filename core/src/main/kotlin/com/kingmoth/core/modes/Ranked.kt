package com.kingmoth.core.modes

import com.kingmoth.core.config.RatingConfig
import kotlin.math.pow
import kotlin.math.roundToLong

/** The Elo rating update for ranked Matches. */
public object RatingFormula {
    private const val BASE = 10.0

    /** The new ratings of a winner and a loser. Both stay whole numbers of at least 0. */
    public fun update(
        winner: Int,
        loser: Int,
        config: RatingConfig,
    ): Pair<Int, Int> {
        require(winner >= 0 && loser >= 0) { "ratings are never negative" }
        val expectedWinner = expected(winner, loser, config.scale)
        val expectedLoser = 1.0 - expectedWinner
        val newWinner = (winner + config.kFactor * (1.0 - expectedWinner)).roundHalfUp()
        val newLoser = (loser + config.kFactor * (0.0 - expectedLoser)).roundHalfUp()
        return newWinner.coerceAtLeast(winner) to newLoser.coerceIn(0, loser)
    }

    /** The expected score of a player rated [a] against [b]. */
    public fun expected(
        a: Int,
        b: Int,
        scale: Int,
    ): Double = 1.0 / (1.0 + BASE.pow((b - a).toDouble() / scale))

    private fun Double.roundHalfUp(): Int = (this + HALF).let { kotlin.math.floor(it) }.roundToLong().toInt()

    private const val HALF = 0.5
}

/** A player waiting in the ranked queue. */
public data class QueuedPlayer(
    val accountId: String,
    val rating: Int,
    val enqueuedAtMs: Long,
)

/** Ranked pairing and queue rules. */
public object Pairing {
    /**
     * The opponent for [requester]: the smallest absolute rating difference, then the longest wait, then the
     * account id so the choice is always deterministic.
     */
    public fun pick(
        requester: QueuedPlayer,
        queue: List<QueuedPlayer>,
    ): QueuedPlayer? =
        queue
            .filter { it.accountId != requester.accountId }
            .minWithOrNull(
                compareBy<QueuedPlayer> { kotlin.math.abs(it.rating - requester.rating) }
                    .thenBy { it.enqueuedAtMs }
                    .thenBy { it.accountId },
            )

    /** The queue after [accountId] cancels. Everyone else keeps their place. */
    public fun cancel(
        queue: List<QueuedPlayer>,
        accountId: String,
    ): List<QueuedPlayer> = queue.filter { it.accountId != accountId }

    /** Whether the no-opponent prompt is due: after every full [promptSeconds] of waiting. */
    public fun promptDue(
        enqueuedAtMs: Long,
        nowMs: Long,
        promptSeconds: Long,
        promptsShown: Int,
    ): Boolean = nowMs - enqueuedAtMs >= (promptsShown + 1) * promptSeconds * MS

    private const val MS = 1000L
}

/** One Leaderboard row. */
public data class LeaderboardEntry(
    val accountId: String,
    val username: String,
    val rating: Int,
    val reachedAtMs: Long,
)

/** Leaderboard ordering: highest rating first, and the earlier time reached breaks ties. */
public object Leaderboard {
    /** Sorts [entries] for display. */
    public fun order(entries: List<LeaderboardEntry>): List<LeaderboardEntry> =
        entries.sortedWith(
            compareByDescending<LeaderboardEntry> { it.rating }.thenBy { it.reachedAtMs }.thenBy { it.accountId },
        )
}
