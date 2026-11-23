package com.kingmoth.core.modes

import com.kingmoth.core.stats.Derived

/** A Tournament's Logging_Window, created only through [create]. */
@ConsistentCopyVisibility
public data class LoggingWindow private constructor(
    val startMs: Long,
    val endMs: Long,
) {
    public companion object {
        /** A window, or [WindowResult.Invalid] when [endMs] is not later than [startMs]. */
        public fun create(
            startMs: Long,
            endMs: Long,
        ): WindowResult =
            if (endMs >
                startMs
            ) {
                WindowResult.Valid(LoggingWindow(startMs, endMs))
            } else {
                WindowResult.Invalid
            }
    }
}

/** The result of creating a [LoggingWindow]. */
public sealed interface WindowResult {
    /** The window is valid. */
    public data class Valid(
        val window: LoggingWindow,
    ) : WindowResult

    /** The end time is not later than the start time, so no Tournament is created. */
    public data object Invalid : WindowResult
}

/** An enrolled player with the locked Tournament pool. Health and energy carry from Match to Match. */
public data class BracketEntry(
    val accountId: String,
    val derived: Derived,
    val health: Int,
    val energy: Int,
    val eliminated: Boolean,
)

/** The result of locking a Tournament. */
public sealed interface BracketBuild {
    /** A bracket of at least two players. */
    public data class Built(
        val entries: List<BracketEntry>,
    ) : BracketBuild

    /** Fewer than two players earned any energy. The Tournament is cancelled. */
    public data object Cancelled : BracketBuild
}

/** How a scheduled bracket Match was resolved. */
public sealed interface MatchResolution {
    /** The Match was played. */
    public data class Played(
        val winnerId: String,
        val winnerHealth: Int,
        val winnerEnergy: Int,
    ) : MatchResolution

    /** One player did not join in time and the other wins with their values unchanged. */
    public data class NoShow(
        val winnerId: String,
    ) : MatchResolution

    /** Neither player joined in time. Both are eliminated. */
    public data object BothNoShow : MatchResolution
}

/** Survival_Bracket rules. */
public object Bracket {
    /** Builds a bracket from players whose locked Energy_Pool is above 0, seeded by energy then account id. */
    public fun build(pools: Map<String, Derived>): BracketBuild {
        val eligible =
            pools
                .filter { it.value.energy > 0 }
                .map { (id, d) -> BracketEntry(id, d, d.stats.health, d.energy, eliminated = false) }
                .sortedWith(compareByDescending<BracketEntry> { it.energy }.thenBy { it.accountId })
        return if (eligible.size < 2) BracketBuild.Cancelled else BracketBuild.Built(eligible)
    }

    /** The pairs for the next round among players still in. An odd player out gets a bye. */
    public fun pairings(entries: List<BracketEntry>): List<Pair<String, String?>> =
        entries
            .filter { !it.eliminated }
            .map { it.accountId }
            .chunked(2)
            .map { it[0] to it.getOrNull(1) }

    /** Applies one Match resolution between [first] and [second]. */
    public fun resolve(
        entries: List<BracketEntry>,
        first: String,
        second: String,
        resolution: MatchResolution,
    ): List<BracketEntry> =
        entries.map { entry ->
            if (entry.accountId != first && entry.accountId != second) return@map entry
            when (resolution) {
                is MatchResolution.Played ->
                    if (entry.accountId == resolution.winnerId) {
                        entry.copy(health = resolution.winnerHealth, energy = resolution.winnerEnergy)
                    } else {
                        entry.copy(eliminated = true)
                    }
                is MatchResolution.NoShow ->
                    if (entry.accountId ==
                        resolution.winnerId
                    ) {
                        entry
                    } else {
                        entry.copy(eliminated = true)
                    }
                MatchResolution.BothNoShow -> entry.copy(eliminated = true)
            }
        }

    /** The no-show outcome from join times. Null join time means the player never joined. */
    public fun noShow(
        firstId: String,
        firstJoinedAfterMs: Long?,
        secondId: String,
        secondJoinedAfterMs: Long?,
        joinLimitMs: Long,
    ): MatchResolution? {
        val firstIn = firstJoinedAfterMs != null && firstJoinedAfterMs <= joinLimitMs
        val secondIn = secondJoinedAfterMs != null && secondJoinedAfterMs <= joinLimitMs
        return when {
            firstIn && secondIn -> null
            firstIn -> MatchResolution.NoShow(firstId)
            secondIn -> MatchResolution.NoShow(secondId)
            else -> MatchResolution.BothNoShow
        }
    }

    /** The Tournament winner once exactly one player remains. */
    public fun winner(entries: List<BracketEntry>): String? =
        entries.filter { !it.eliminated }.singleOrNull()?.accountId
}
