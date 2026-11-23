package com.kingmoth.core.modes

import com.kingmoth.core.config.TimeoutsConfig

/** Why a Sprint_Timer value was refused. */
public sealed interface SprintTimerError {
    /** The value is outside 1 minute to 24 hours. */
    public data class OutOfRange(
        val minSeconds: Long,
        val maxSeconds: Long,
    ) : SprintTimerError

    /** The value is not a whole number of minutes. */
    public data object NotWholeMinutes : SprintTimerError
}

/** How a Duel ended. */
public sealed interface DuelOutcome {
    /** Neither player verified a Rep. */
    public data object Draw : DuelOutcome

    /** A player did not reconnect in time and the other wins without a fight. */
    public data class Forfeit(
        val winnerId: String,
    ) : DuelOutcome

    /** Both players are present and have Reps, so the fight decides. */
    public data object Fight : DuelOutcome
}

/**
 * One Duel player at the end of the Sprint_Timer. [presentAtMs] is when they were last connected or reconnected,
 * or null when they have not reconnected.
 */
public data class DuelPlayer(
    val accountId: String,
    val reps: Int,
    val presentAtMs: Long?,
)

/** Mode 3 rules. */
public object DuelRules {
    private const val SECONDS_PER_MINUTE = 60L
    private const val MS = 1000L

    /** Validates a Sprint_Timer in seconds. */
    public fun validateSprint(
        seconds: Long,
        timeouts: TimeoutsConfig,
    ): SprintTimerError? =
        when {
            seconds !in timeouts.sprintMinSeconds..timeouts.sprintMaxSeconds ->
                SprintTimerError.OutOfRange(timeouts.sprintMinSeconds, timeouts.sprintMaxSeconds)
            seconds % SECONDS_PER_MINUTE != 0L -> SprintTimerError.NotWholeMinutes
            else -> null
        }

    /** Whether an invitation delivered at [deliveredAtMs] can still be accepted at [nowMs]. */
    public fun invitationValid(
        deliveredAtMs: Long,
        nowMs: Long,
        timeouts: TimeoutsConfig,
    ): Boolean = nowMs >= deliveredAtMs && nowMs - deliveredAtMs <= timeouts.duelInviteSeconds * MS

    /**
     * The outcome once the Sprint_Timer ended at [sprintEndMs]. A player counts as present if they are connected
     * or reconnected within the reconnect window; `null` means they have not reconnected.
     */
    public fun outcome(
        a: DuelPlayer,
        b: DuelPlayer,
        sprintEndMs: Long,
        timeouts: TimeoutsConfig,
    ): DuelOutcome {
        val deadline = sprintEndMs + timeouts.duelReconnectSeconds * MS
        val presentA = a.presentAtMs != null && a.presentAtMs <= deadline
        val presentB = b.presentAtMs != null && b.presentAtMs <= deadline
        return when {
            a.reps == 0 && b.reps == 0 -> DuelOutcome.Draw
            presentA && !presentB -> DuelOutcome.Forfeit(a.accountId)
            presentB && !presentA -> DuelOutcome.Forfeit(b.accountId)
            !presentA -> DuelOutcome.Draw
            else -> DuelOutcome.Fight
        }
    }
}

/** Online Match reconnect rule. */
public object Reconnect {
    private const val MS = 1000L

    /** Whether a player who dropped at [droppedAtMs] may resume at [nowMs]. */
    public fun allowed(
        droppedAtMs: Long,
        nowMs: Long,
        timeouts: TimeoutsConfig,
    ): Boolean = nowMs >= droppedAtMs && nowMs - droppedAtMs <= timeouts.matchReconnectSeconds * MS
}
