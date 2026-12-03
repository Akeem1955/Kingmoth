package com.kingmoth.server.ranked

import com.kingmoth.core.combat.Action
import com.kingmoth.core.combat.AttackKind
import com.kingmoth.core.combat.CombatEngine
import com.kingmoth.core.combat.Dir
import com.kingmoth.core.combat.FighterInit
import com.kingmoth.core.combat.FighterState
import com.kingmoth.core.combat.MatchOutcome
import com.kingmoth.core.combat.MatchPhase
import com.kingmoth.core.combat.MatchState
import com.kingmoth.core.combat.Side
import com.kingmoth.core.config.CombatTable
import com.kingmoth.core.config.FightersConfig
import com.kingmoth.protocol.FighterSnapshot
import com.kingmoth.protocol.InputAction
import com.kingmoth.protocol.MatchOutcomeDto
import com.kingmoth.protocol.MatchSnapshot
import com.kingmoth.protocol.RoundWinnerDto
import com.kingmoth.protocol.ServerMsg
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.ClosedSendChannelException
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.slf4j.LoggerFactory
import java.io.IOException
import java.time.Clock
import java.util.UUID

/** Sends server messages to one connected player. */
fun interface PlayerChannel {
    /** Sends [msg]. Throws when the connection is closed. */
    suspend fun send(msg: ServerMsg)
}

/** One player in a Match: who they are, what they start with, and how to reach them. */
data class Seat(
    val accountId: UUID,
    val start: FighterInit,
    val channel: PlayerChannel,
)

/** How a hosted Match ended. Remaining energy is each Fighter's remaining Energy_Pool, not its round energy. */
sealed interface HostedResult {
    /** [winner] won, in the engine or because [loser] did not reconnect in time ([byForfeit]). */
    data class Won(
        val winner: UUID,
        val loser: UUID,
        val byForfeit: Boolean,
        val remainingEnergyWinner: Int,
        val remainingEnergyLoser: Int,
    ) : HostedResult

    /** Neither player won: a stuck sudden death that health and the last hit could not decide. */
    data class Draw(
        val playerA: UUID,
        val playerB: UUID,
        val remainingEnergyA: Int,
        val remainingEnergyB: Int,
    ) : HostedResult
}

/** The fixed rules a Match runs with. */
data class MatchRules(
    val table: CombatTable,
    val fighters: FightersConfig,
    val reconnectSeconds: Long,
    val clock: Clock,
)

/**
 * The authoritative Combat_Engine for one online Match. Clients only send inputs; this class validates them,
 * steps the engine at the table's tick rate, and sends both players the resulting state.
 *
 * [onEnd] records the result and returns the players' ratings after it: the winner's and the loser's for
 * [HostedResult.Won], player A's and player B's for [HostedResult.Draw].
 */
class MatchHost(
    val matchId: String,
    seats: Map<Side, Seat>,
    private val rules: MatchRules,
    private val onEnd: suspend (HostedResult) -> Pair<Int, Int>,
) {
    private val players: Map<Side, UUID> = seats.mapValues { it.value.accountId }
    private val engine = CombatEngine(rules.table, rules.fighters)
    private val mutex = Mutex()
    private var state: MatchState = engine.newMatch(seats.getValue(Side.A).start, seats.getValue(Side.B).start)
    private val pending = mutableMapOf<Side, MutableList<Action>>(Side.A to mutableListOf(), Side.B to mutableListOf())
    private val channels = seats.mapValues { it.value.channel }.toMutableMap()
    private val droppedAt = mutableMapOf<Side, Long>()
    private var finished = false

    /** The side [accountId] plays. */
    fun sideOf(accountId: UUID): Side? = players.entries.firstOrNull { it.value == accountId }?.key

    /** Reconnects a player's channel. Returns false when the Match is already over. */
    suspend fun attach(
        side: Side,
        channel: PlayerChannel,
    ): Boolean =
        mutex.withLock {
            if (!finished) {
                channels[side] = channel
                droppedAt.remove(side)
            }
            !finished
        }

    /** Marks a player as disconnected. The Match state is kept for the reconnect window. */
    suspend fun detach(side: Side) {
        val notify =
            mutex.withLock {
                val wasConnected = channels.remove(side) != null
                if (!finished && wasConnected) droppedAt[side] = rules.clock.millis()
                wasConnected && !finished
            }
        if (notify) deliver(side.opponent, ServerMsg.OpponentDisconnected(rules.reconnectSeconds))
    }

    /** Queues one input for the next tick, or rejects it. */
    suspend fun input(
        side: Side,
        seq: Long,
        action: InputAction,
    ) {
        val rejection =
            mutex.withLock {
                val queue = pending.getValue(side)
                when {
                    finished -> "the Match is over"
                    queue.size >= MAX_INPUTS_PER_TICK -> "too many inputs in one tick"
                    else -> null.also { queue += toAction(action) }
                }
            }
        if (rejection != null) deliver(side, ServerMsg.InputRejected(seq, rejection))
    }

    /** Starts the tick loop in [scope]. */
    fun start(scope: CoroutineScope) {
        val tickMs = MS_PER_SECOND / rules.table.ticksPerSecond
        scope.launch {
            while (isActive && !finished) {
                tick()
                delay(tickMs)
            }
        }
    }

    private suspend fun tick() {
        val (stepped, forfeiter) =
            mutex.withLock {
                val gone =
                    droppedAt.entries
                        .firstOrNull {
                            rules.clock.millis() - it.value >
                                rules.reconnectSeconds * MS_PER_SECOND
                        }?.key
                if (gone == null) {
                    state = engine.step(state, pending.mapValues { it.value.toList() })
                    pending.values.forEach { it.clear() }
                }
                state to gone
            }
        when {
            // A forfeit always has a winner: the player who stayed.
            forfeiter != null -> end(MatchOutcome.Won(forfeiter.opponent), byForfeit = true)
            else -> {
                Side.entries.forEach { side -> deliver(side, ServerMsg.Snapshot(view(stepped, side, rules.table))) }
                stepped.result?.takeIf { stepped.phase == MatchPhase.MATCH_END }?.let {
                    end(it.outcome, byForfeit = false)
                }
            }
        }
    }

    private suspend fun end(
        outcome: MatchOutcome,
        byForfeit: Boolean,
    ) {
        val already = mutex.withLock { finished.also { finished = true } }
        if (already) return
        when (outcome) {
            is MatchOutcome.Won -> endWon(outcome.side, byForfeit)
            MatchOutcome.Draw -> {
                check(!byForfeit) { "a forfeit always has a winner" }
                endDraw()
            }
        }
    }

    private suspend fun endWon(
        winnerSide: Side,
        byForfeit: Boolean,
    ) {
        val result =
            HostedResult.Won(
                winner = players.getValue(winnerSide),
                loser = players.getValue(winnerSide.opponent),
                byForfeit = byForfeit,
                remainingEnergyWinner = state.fighter(winnerSide).remainingPool,
                remainingEnergyLoser = state.fighter(winnerSide.opponent).remainingPool,
            )
        val (winnerRating, loserRating) = onEnd(result)
        deliver(
            winnerSide,
            ServerMsg.MatchEnded(MatchOutcomeDto.WON, winnerRating, result.remainingEnergyWinner, byForfeit),
        )
        deliver(
            winnerSide.opponent,
            ServerMsg.MatchEnded(MatchOutcomeDto.LOST, loserRating, result.remainingEnergyLoser, byForfeit),
        )
    }

    private suspend fun endDraw() {
        val result =
            HostedResult.Draw(
                playerA = players.getValue(Side.A),
                playerB = players.getValue(Side.B),
                remainingEnergyA = state.a.remainingPool,
                remainingEnergyB = state.b.remainingPool,
            )
        val (ratingA, ratingB) = onEnd(result)
        deliver(Side.A, ServerMsg.MatchEnded(MatchOutcomeDto.DRAW, ratingA, result.remainingEnergyA, byForfeit = false))
        deliver(Side.B, ServerMsg.MatchEnded(MatchOutcomeDto.DRAW, ratingB, result.remainingEnergyB, byForfeit = false))
    }

    /** Sends to [side] if connected. A closed connection counts as a disconnect and starts the reconnect window. */
    private suspend fun deliver(
        side: Side,
        msg: ServerMsg,
    ) {
        val channel = mutex.withLock { channels[side] } ?: return
        val failure =
            try {
                channel.send(msg)
                null
            } catch (e: ClosedSendChannelException) {
                e
            } catch (e: IOException) {
                e
            }
        if (failure != null) {
            log.info("Player on side {} of Match {} is unreachable", side, matchId, failure)
            detach(side)
        }
    }

    private companion object {
        val log = LoggerFactory.getLogger(MatchHost::class.java)
        const val MS_PER_SECOND = 1000L

        /** A move, a dash, a jump or crouch, and an attack is the most a player can do in one tick. */
        const val MAX_INPUTS_PER_TICK = 4
    }
}

private fun view(
    s: MatchState,
    side: Side,
    table: CombatTable,
): MatchSnapshot =
    MatchSnapshot(
        tick = s.tick,
        round = s.round,
        roundsToWin = s.roundsToWin,
        secondsLeft = s.roundTicksLeft?.let { (it + table.ticksPerSecond - 1) / table.ticksPerSecond },
        you = snapshot(s.fighter(side), table),
        opponent = snapshot(s.fighter(side.opponent), table),
        yourRoundWins = if (side == Side.A) s.roundWinsA else s.roundWinsB,
        opponentRoundWins = if (side == Side.A) s.roundWinsB else s.roundWinsA,
        roundOver = s.phase == MatchPhase.ROUND_BREAK,
        roundWinner = s.roundWinner?.let { if (it == side) RoundWinnerDto.YOU else RoundWinnerDto.OPPONENT },
    )

private fun snapshot(
    f: FighterState,
    table: CombatTable,
): FighterSnapshot =
    FighterSnapshot(
        x = f.x,
        facingRight = f.facing == Dir.RIGHT,
        health = f.health,
        maxHealth = f.maxHealth,
        energy = f.energy,
        startEnergy = f.startEnergy,
        attacking =
            f.action
                ?.kind
                ?.name
                ?.lowercase(),
        blocking = f.blocking,
        insufficientEnergy = f.indicatorTicks > 0,
        fighterId = checkNotNull(f.fighterId) { "an online Fighter always has a roster id" },
        attackTicks = f.action?.elapsed,
        height = f.height(table),
        crouching = f.crouching,
        airTick = f.airTick,
        dashing = f.dash != null,
        projectileX = f.projectile?.x,
        projectileTravelled = f.projectile?.travelled ?: 0,
    )

private fun toAction(action: InputAction): Action =
    when (action) {
        InputAction.MOVE_LEFT -> Action.Move(Dir.LEFT)
        InputAction.MOVE_RIGHT -> Action.Move(Dir.RIGHT)
        InputAction.PUNCH -> Action.Attack(AttackKind.PUNCH)
        InputAction.KICK -> Action.Attack(AttackKind.KICK)
        InputAction.COMBO -> Action.Attack(AttackKind.COMBO)
        InputAction.BLOCK_START -> Action.BlockStart
        InputAction.BLOCK_END -> Action.BlockEnd
        InputAction.JUMP -> Action.Jump
        InputAction.CROUCH_START -> Action.CrouchStart
        InputAction.CROUCH_END -> Action.CrouchEnd
        InputAction.DASH_LEFT -> Action.Dash(Dir.LEFT)
        InputAction.DASH_RIGHT -> Action.Dash(Dir.RIGHT)
    }
