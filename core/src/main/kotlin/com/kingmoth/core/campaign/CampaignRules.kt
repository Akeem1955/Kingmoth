package com.kingmoth.core.campaign

import com.kingmoth.core.config.StageUnlockRule
import java.time.LocalDate

/** Where a Stage stands in the player's Campaign. */
public enum class StageStatus {
    LOCKED,
    UNLOCKED,
    COMPLETED,

    /** A synced completion the server rejected. The Stage must be played again. */
    REVOKED,
}

/** The player's Campaign progress, in Stage order. */
public data class CampaignProgress(
    val statuses: List<Pair<String, StageStatus>>,
    val lastUnlockDay: LocalDate?,
) {
    /** The status of [stageId]. */
    public fun statusOf(stageId: String): StageStatus = statuses.first { it.first == stageId }.second

    public companion object {
        /** A new Campaign: the first Stage is unlocked, every other one is locked. */
        public fun start(stageOrder: List<String>): CampaignProgress {
            require(stageOrder.isNotEmpty()) { "a Campaign needs at least one Stage" }
            val statuses =
                stageOrder.mapIndexed { i, id ->
                    id to
                        if (i == 0) StageStatus.UNLOCKED else StageStatus.LOCKED
                }
            return CampaignProgress(statuses, null)
        }
    }
}

/** One Calendar_Day's verified activity, as far as Stage unlocking is concerned. */
public data class DayActivity(
    val cameraVerifiedReps: Long,
    val verifiedRunMeters: Long,
)

/** How a played Stage ended. */
public enum class StageOutcome {
    COMPLETED,
    FAILED,
    ENERGY_EXHAUSTED,
}

/** The server's decision about one synced Stage result. */
public sealed interface SyncVerdict {
    /** The result stands. */
    public data object Accepted : SyncVerdict

    /** The result is revoked, with the reason shown to the player. */
    public data class Revoked(
        val reason: String,
    ) : SyncVerdict
}

/** Campaign rules shared by the client and the server. Pure: dates are passed in. */
public object CampaignRules {
    /** Whether [day]'s activity meets the unlock requirement: enough verified Reps or enough verified run distance. */
    public fun qualifies(
        day: DayActivity,
        rule: StageUnlockRule,
    ): Boolean =
        day.cameraVerifiedReps >= rule.minCameraVerifiedReps || day.verifiedRunMeters >= rule.minVerifiedRunMeters

    /**
     * Unlocks the next Stage for [day] if the highest unlocked Stage is completed, the day qualifies, and no Stage
     * was already unlocked on that day. Otherwise returns [progress] unchanged.
     */
    public fun unlockFor(
        progress: CampaignProgress,
        day: LocalDate,
        activity: DayActivity,
        rule: StageUnlockRule,
    ): CampaignProgress {
        val statuses = progress.statuses
        val frontier = statuses.indexOfLast { it.second != StageStatus.LOCKED }
        val next = frontier + 1
        val allowed =
            progress.lastUnlockDay != day &&
                statuses[frontier].second == StageStatus.COMPLETED &&
                next < statuses.size &&
                qualifies(activity, rule)
        if (!allowed) return progress
        val updated = statuses.mapIndexed { i, entry -> if (i == next) entry.first to StageStatus.UNLOCKED else entry }
        return CampaignProgress(updated, day)
    }

    /** Records a played Stage. Only a completion changes the status. */
    public fun record(
        progress: CampaignProgress,
        stageId: String,
        outcome: StageOutcome,
    ): CampaignProgress {
        if (outcome != StageOutcome.COMPLETED) return progress
        val updated = progress.statuses.map { if (it.first == stageId) it.first to StageStatus.COMPLETED else it }
        return progress.copy(statuses = updated)
    }

    /**
     * Applies a revocation: the Stage becomes playable again and every later Stage that was unlocked because of it
     * is locked again.
     */
    public fun revoke(
        progress: CampaignProgress,
        stageId: String,
    ): CampaignProgress {
        val index = progress.statuses.indexOfFirst { it.first == stageId }
        require(index >= 0) { "unknown Stage $stageId" }
        val updated =
            progress.statuses.mapIndexed { i, entry ->
                when {
                    i == index -> entry.first to StageStatus.REVOKED
                    i > index -> entry.first to StageStatus.LOCKED
                    else -> entry
                }
            }
        return progress.copy(statuses = updated)
    }

    /** The day's energy left after the Stages already played: the pool minus everything spent, never below 0. */
    public fun remainingEnergy(
        dayPoolEnergy: Int,
        spentToday: List<Int>,
    ): Int = (dayPoolEnergy - spentToday.sum()).coerceAtLeast(0)

    /**
     * The server's verdict on a synced result. It stands only when every record it used was accepted and the
     * server's replay from the seed and input log reached the same outcome with the server-derived pool.
     */
    public fun verdict(
        rejectedRecordIds: Set<String>,
        usedRecordIds: Set<String>,
        claimed: StageOutcome,
        replayed: StageOutcome,
    ): SyncVerdict {
        val rejected = usedRecordIds.intersect(rejectedRecordIds)
        return when {
            rejected.isNotEmpty() -> SyncVerdict.Revoked("relied on ${rejected.size} rejected activity record(s)")
            claimed != replayed ->
                SyncVerdict.Revoked(
                    "the replay ended as ${replayed.name.lowercase()}, not ${claimed.name.lowercase()}",
                )
            else -> SyncVerdict.Accepted
        }
    }
}
