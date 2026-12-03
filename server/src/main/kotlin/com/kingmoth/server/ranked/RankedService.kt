package com.kingmoth.server.ranked

import com.kingmoth.core.combat.FighterInit
import com.kingmoth.core.combat.Side
import com.kingmoth.core.config.GameConfig
import com.kingmoth.core.modes.Pairing
import com.kingmoth.core.modes.QueuedPlayer
import com.kingmoth.core.stats.StatConverter
import com.kingmoth.protocol.ServerMsg
import com.kingmoth.server.ledger.StatsScope
import com.kingmoth.server.ledger.StatsService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.security.SecureRandom
import java.time.Clock
import java.util.UUID

/**
 * The ranked queue and the live ranked Matches. Each Fighter's stats and energy come from the ledger at the moment
 * the player queues; nothing a client sends can change them.
 */
class RankedService(
    private val config: GameConfig,
    private val stats: StatsService,
    private val ratings: RatingStore,
    private val scope: CoroutineScope,
    private val clock: Clock,
) {
    private val mutex = Mutex()
    private val queue = mutableListOf<QueuedPlayer>()
    private val seats = mutableMapOf<String, Seat>()
    private val matches = mutableMapOf<String, MatchHost>()
    private val matchOf = mutableMapOf<UUID, String>()
    private val rooms = mutableMapOf<String, Seat>()
    private val random = SecureRandom()

    /** Puts a player in the queue and pairs them if an opponent is waiting. */
    suspend fun enqueue(
        accountId: UUID,
        fighterId: String,
        channel: PlayerChannel,
    ) {
        val seat = seatFor(accountId, fighterId, channel) ?: return
        val rating = checkNotNull(ratings.ratingOf(accountId)) { "seatFor checked the rating" }
        pairOrWait(QueuedPlayer(accountId.toString(), rating.second, clock.millis()), seat)
    }

    /**
     * Opens a friend room for [accountId] and sends its join code. A player has at most one room: opening another
     * closes the first. The room closes when its owner cancels or disconnects.
     */
    suspend fun createRoom(
        accountId: UUID,
        fighterId: String,
        channel: PlayerChannel,
    ) {
        val seat = seatFor(accountId, fighterId, channel) ?: return
        val code =
            mutex.withLock {
                rooms.values.removeAll { it.accountId == accountId }
                generateSequence { newCode() }.first { it !in rooms }.also { rooms[it] = seat }
            }
        channel.send(ServerMsg.RoomCreated(code))
    }

    /** Joins the friend room with [code]. The Match starts at once; it changes no rating. */
    suspend fun joinRoom(
        accountId: UUID,
        code: String,
        fighterId: String,
        channel: PlayerChannel,
    ) {
        val seat = seatFor(accountId, fighterId, channel) ?: return
        val key = code.trim().uppercase()
        val (host, own) =
            mutex.withLock {
                val owner = rooms[key]
                val own = owner?.accountId == accountId
                (if (owner != null && !own) rooms.remove(key) else null) to own
            }
        when {
            host != null -> startMatch(host, seat, ranked = false)
            own -> channel.send(ServerMsg.Error("own_room", "That is your own code. Send it to a friend."))
            else -> channel.send(ServerMsg.Error("room_not_found", "No game is waiting with that code."))
        }
    }

    /** The player's seat with stats and energy from the ledger, or null after sending why they cannot play. */
    private suspend fun seatFor(
        accountId: UUID,
        fighterId: String,
        channel: PlayerChannel,
    ): Seat? {
        val pool = stats.derive(accountId, StatsScope.LIFETIME)
        val rating = ratings.ratingOf(accountId)
        val problem =
            when {
                fighterId !in config.fighters.byId -> ServerMsg.Error("unknown_fighter", "That Fighter is not in the roster.")
                pool == null || rating == null -> ServerMsg.Error("stats_unavailable", "Your stats could not be calculated.")
                !StatConverter.canEnter(pool.stats) ->
                    ServerMsg.Error("no_health", "Your Fighter has no health. Do squats or lunges to build it.")
                else -> null
            }
        if (problem != null || pool == null) {
            channel.send(problem ?: ServerMsg.Error("stats_unavailable", "Your stats could not be calculated."))
            return null
        }
        return Seat(accountId, FighterInit.fresh(pool.stats, pool.energy, fighterId), channel)
    }

    // Letters and digits that cannot be confused when read aloud or typed: no 0/O, 1/I/L.
    private fun newCode(): String = (1..CODE_LENGTH).map { CODE_ALPHABET[random.nextInt(CODE_ALPHABET.length)] }.joinToString("")

    private suspend fun pairOrWait(
        me: QueuedPlayer,
        mine: Seat,
    ) {
        val opponentSeat =
            mutex.withLock {
                val opponent = Pairing.pick(me, queue)
                if (opponent == null) {
                    queue.removeAll { it.accountId == me.accountId }
                    queue += me
                    seats[me.accountId] = mine
                    null
                } else {
                    queue.remove(opponent)
                    checkNotNull(seats.remove(opponent.accountId)) { "a queued player always has a seat" }
                }
            }
        if (opponentSeat ==
            null
        ) {
            mine.channel.send(ServerMsg.Queued(0, promptDue = false))
        } else {
            startMatch(opponentSeat, mine, ranked = true)
        }
    }

    private suspend fun startMatch(
        a: Seat,
        b: Seat,
        ranked: Boolean,
    ) {
        val matchId = UUID.randomUUID().toString()
        val rules = MatchRules(config.combat, config.fighters, config.timeouts.matchReconnectSeconds, clock)
        val host =
            MatchHost(matchId, mapOf(Side.A to a, Side.B to b), rules) { result ->
                mutex.withLock {
                    matches.remove(matchId)
                    matchOf.remove(a.accountId)
                    matchOf.remove(b.accountId)
                }
                if (ranked) record(result) else unchanged(result)
            }
        mutex.withLock {
            matches[matchId] = host
            matchOf[a.accountId] = matchId
            matchOf[b.accountId] = matchId
        }
        val (aName, aRating) = checkNotNull(ratings.ratingOf(a.accountId))
        val (bName, bRating) = checkNotNull(ratings.ratingOf(b.accountId))
        a.channel.send(ServerMsg.Matched(matchId, bName, bRating, ranked))
        b.channel.send(ServerMsg.Matched(matchId, aName, aRating, ranked))
        host.start(scope)
    }

    /** A ranked result updates both ratings and returns the new ones. */
    private suspend fun record(result: HostedResult): Pair<Int, Int> =
        when (result) {
            is HostedResult.Won -> ratings.recordResult(result.winner, result.loser, result.byForfeit)
            is HostedResult.Draw -> ratings.recordDraw(result.playerA, result.playerB)
        }

    /** A friend Match changes no rating: it returns the current ones, in the same order as [record]. */
    private suspend fun unchanged(result: HostedResult): Pair<Int, Int> {
        val (first, second) =
            when (result) {
                is HostedResult.Won -> result.winner to result.loser
                is HostedResult.Draw -> result.playerA to result.playerB
            }
        return checkNotNull(ratings.ratingOf(first)).second to checkNotNull(ratings.ratingOf(second)).second
    }

    /** Removes a waiting player from the queue and closes any friend room they opened. Their rating is untouched. */
    suspend fun cancel(accountId: UUID) {
        mutex.withLock {
            queue.removeAll { it.accountId == accountId.toString() }
            seats.remove(accountId.toString())
            rooms.values.removeAll { it.accountId == accountId }
        }
    }

    /** How long a waiting player has waited, and whether the keep-waiting prompt is due. */
    suspend fun queueStatus(accountId: UUID): ServerMsg.Queued? =
        mutex.withLock {
            queue.firstOrNull { it.accountId == accountId.toString() }?.let { me ->
                val waited = (clock.millis() - me.enqueuedAtMs) / MS
                ServerMsg.Queued(waited, waited > 0 && waited % config.timeouts.rankedPromptSeconds == 0L)
            }
        }

    /** The live Match [accountId] is in, if any. */
    suspend fun matchFor(accountId: UUID): MatchHost? = mutex.withLock { matchOf[accountId]?.let { matches[it] } }

    private companion object {
        const val MS = 1000L
        const val CODE_LENGTH = 6
        const val CODE_ALPHABET = "ABCDEFGHJKMNPQRSTUVWXYZ23456789"
    }
}
