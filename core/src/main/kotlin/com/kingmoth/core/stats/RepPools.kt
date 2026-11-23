package com.kingmoth.core.stats

import com.kingmoth.core.model.Exercise

/** Which pool a Rep record belongs to. Duel Reps are kept apart from the Tournament and lifetime pools. */
public sealed interface RepScope {
    /** A normal Rep, counted in the lifetime pool and, when inside a Logging_Window, a Tournament pool. */
    public data object Lifetime : RepScope

    /** A Rep verified during the Sprint_Timer of one Duel. */
    public data class Duel(
        val duelId: String,
    ) : RepScope
}

/**
 * A Rep record as stored in the Workout_Ledger. [timestampMs] is when the Rep was counted on the device, and
 * [acceptedAtMs] is when the ledger accepted it.
 */
public data class RepRecord(
    val recordId: String,
    val exercise: Exercise,
    val timestampMs: Long,
    val acceptedAtMs: Long,
    val verified: Boolean,
    val scope: RepScope,
)

/** A closed time interval in epoch milliseconds. Both ends are included. */
public data class TimeWindow(
    val startMs: Long,
    val endMs: Long,
) {
    init {
        require(endMs > startMs) { "the window end must be later than its start" }
    }

    /** Whether [timeMs] is inside the window. */
    public operator fun contains(timeMs: Long): Boolean = timeMs in startMs..endMs
}

/** Selects the Rep records each mode's pool counts. Pure functions over ledger records. */
public object RepPools {
    /** Only verified records. Every pool goes through this filter first. */
    public fun verifiedOnly(records: List<RepRecord>): List<RepRecord> = records.filter { it.verified }

    /** Counts Reps per exercise. */
    public fun count(records: List<RepRecord>): RepCounts =
        RepCounts(records.groupingBy { it.exercise }.eachCount().mapValues { it.value.toLong() })

    /** The lifetime pool: every verified non-Duel Rep. */
    public fun lifetime(records: List<RepRecord>): RepCounts =
        count(verifiedOnly(records).filter { it.scope == RepScope.Lifetime })

    /**
     * The Tournament pool: verified non-Duel Reps counted inside [window]. When [lockedAtMs] is set, records the
     * ledger accepted after the lock are ignored, so a locked pool never changes.
     */
    public fun tournament(
        records: List<RepRecord>,
        window: TimeWindow,
        lockedAtMs: Long?,
    ): RepCounts =
        count(
            verifiedOnly(records).filter { record ->
                record.scope == RepScope.Lifetime &&
                    record.timestampMs in window &&
                    (lockedAtMs == null || record.acceptedAtMs <= lockedAtMs)
            },
        )

    /** The Duel pool: verified Reps tagged with [duelId] and counted no later than [sprintEndMs]. */
    public fun duel(
        records: List<RepRecord>,
        duelId: String,
        sprintEndMs: Long,
    ): RepCounts =
        count(
            verifiedOnly(records).filter { record ->
                record.scope == RepScope.Duel(duelId) && record.timestampMs <= sprintEndMs
            },
        )

    /** One Calendar_Day's verified non-Duel Reps, where [day] covers that day in the player's time zone. */
    public fun day(
        records: List<RepRecord>,
        day: TimeWindow,
    ): RepCounts = count(verifiedOnly(records).filter { it.scope == RepScope.Lifetime && it.timestampMs in day })
}
