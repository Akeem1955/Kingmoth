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

    /** Puts a player in the queue and pairs them if an opponent is waiting. */
    suspend fun enqueue(
        accountId: UUID,
        fighterId: String,
        channel: PlayerChannel,
    ) {
        val pool = stats.derive(accountId, StatsScope.LIFETIME)
        val rating = ratings.ratingOf(accountId)
        when {
            fighterId !in config.fighters.byId ->
                channel.send(ServerMsg.Error("unknown_fighter", "That Fighter is not in the roster."))
            pool == null || rating == null ->
                channel.send(
                    ServerMsg.Error("stats_unavailable", "Your stats could not be calculated."),
                )
            !StatConverter.canEnter(pool.stats) ->
                channel.send(
                    ServerMsg.Error("no_health", "Your Fighter has no health. Do squats or lunges to build it."),
                )
            else ->
                pairOrWait(
                    QueuedPlayer(accountId.toString(), rating.second, clock.millis()),
                    Seat(accountId, FighterInit.fresh(pool.stats, pool.energy, fighterId), channel),
                )
        }
    }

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
            startMatch(opponentSeat, mine)
        }
    }

    private suspend fun startMatch(
        a: Seat,
        b: Seat,
    ) {
        val matchId = UUID.randomUUID().toString()
        val rules = MatchRules(config.combat, config.fighters, config.timeouts.matchReconnectSeconds, clock)
        val host =
            MatchHost(matchId, mapOf(Side.A to a, Side.B to b), rules) { result ->
                mutex.withLock {
                    matches.remove(matchId)
                    matchOf.remove(result.winner)
                    matchOf.remove(result.loser)
                }
                ratings.recordResult(result.winner, result.loser, result.byForfeit)
            }
        mutex.withLock {
            matches[matchId] = host
            matchOf[a.accountId] = matchId
            matchOf[b.accountId] = matchId
        }
        val (aName, aRating) = checkNotNull(ratings.ratingOf(a.accountId))
        val (bName, bRating) = checkNotNull(ratings.ratingOf(b.accountId))
        a.channel.send(ServerMsg.Matched(matchId, bName, bRating))
        b.channel.send(ServerMsg.Matched(matchId, aName, aRating))
        host.start(scope)
    }

    /** Removes a waiting player from the queue. Their rating is untouched. */
    suspend fun cancel(accountId: UUID) {
        mutex.withLock {
            queue.removeAll { it.accountId == accountId.toString() }
            seats.remove(accountId.toString())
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
    }
}
