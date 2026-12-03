package com.kingmoth.server.ranked

import com.kingmoth.core.config.RatingConfig
import com.kingmoth.core.modes.Leaderboard
import com.kingmoth.core.modes.LeaderboardEntry
import com.kingmoth.core.modes.RatingFormula
import com.kingmoth.protocol.LeaderboardRowDto
import com.kingmoth.server.Database
import com.kingmoth.server.query
import com.kingmoth.server.queryOne
import com.kingmoth.server.update
import java.sql.Connection
import java.time.Clock
import java.time.Instant
import java.util.UUID

/**
 * Ranked_Ratings and the Leaderboard. Rating updates and the match row are written in one transaction. A drawn
 * Match has a NULL winner.
 */
class RatingStore(
    private val db: Database,
    private val config: RatingConfig,
    private val clock: Clock,
) {
    /** The username and rating of [accountId]. */
    suspend fun ratingOf(accountId: UUID): Pair<String, Int>? =
        db.transaction { c ->
            c.queryOne(
                SELECT_RATING,
                accountId,
            ) { it.getString("username") to it.getInt("rating") }
        }

    /** Records a finished ranked Match and returns the new ratings of the winner and the loser. */
    suspend fun recordResult(
        winner: UUID,
        loser: UUID,
        byForfeit: Boolean,
    ): Pair<Int, Int> =
        db.transaction { c ->
            val w = lockRating(c, winner)
            val l = lockRating(c, loser)
            val (nw, nl) = RatingFormula.update(w, l, config)
            val now = clock.instant()
            setRating(c, winner, w, nw, now)
            setRating(c, loser, l, nl, now)
            c.update(
                INSERT_MATCH,
                UUID.randomUUID(),
                winner,
                loser,
                winner,
                byForfeit,
                now,
            )
            nw to nl
        }

    /**
     * Records a drawn ranked Match between [a] and [b] with no winner and returns their ratings, which a draw
     * leaves unchanged.
     */
    suspend fun recordDraw(
        a: UUID,
        b: UUID,
    ): Pair<Int, Int> =
        db.transaction { c ->
            val ra = lockRating(c, a)
            val rb = lockRating(c, b)
            c.update(
                INSERT_MATCH,
                UUID.randomUUID(),
                a,
                b,
                null,
                false,
                clock.instant(),
            )
            ra to rb
        }

    /** The top of the Leaderboard. */
    suspend fun leaderboard(limit: Int): List<LeaderboardRowDto> =
        db.transaction { c ->
            val entries =
                c.query(
                    SELECT_LEADERBOARD,
                    limit,
                ) {
                    LeaderboardEntry(
                        it.getString("id"),
                        it.getString("username"),
                        it.getInt("rating"),
                        it.getTimestamp("reached_at").time,
                    )
                }
            Leaderboard.order(entries).mapIndexed { i, e -> LeaderboardRowDto(i + 1, e.username, e.rating) }
        }

    private fun lockRating(
        c: Connection,
        id: UUID,
    ): Int =
        checkNotNull(c.queryOne("SELECT rating FROM ratings WHERE account_id = ? FOR UPDATE", id) { it.getInt(1) }) {
            "account $id has no rating row"
        }

    /** reached_at changes only when the rating changes, so ties are broken by who got there first. */
    private fun setRating(
        c: Connection,
        id: UUID,
        old: Int,
        new: Int,
        now: Instant,
    ) {
        if (old == new) {
            c.update("UPDATE ratings SET rating = ? WHERE account_id = ?", new, id)
        } else {
            c.update("UPDATE ratings SET rating = ?, reached_at = ? WHERE account_id = ?", new, now, id)
        }
    }
}

private val SELECT_RATING =
    """
    SELECT a.username, r.rating FROM ratings r
    JOIN accounts a ON a.id = r.account_id WHERE r.account_id = ?
    """.trimIndent()

private val INSERT_MATCH =
    """
    INSERT INTO matches (id, kind, player_a, player_b, winner, by_forfeit, ended_at)
    VALUES (?, 'ranked', ?, ?, ?, ?, ?)
    """.trimIndent()

private val SELECT_LEADERBOARD =
    """
    SELECT a.id, a.username, r.rating, r.reached_at FROM ratings r
    JOIN accounts a ON a.id = r.account_id
    WHERE a.deletion_scheduled_at IS NULL
    ORDER BY r.rating DESC, r.reached_at ASC, a.id ASC LIMIT ?
    """.trimIndent()
