package com.kingmoth.server.ledger

import com.kingmoth.core.activity.ChallengeRotation
import com.kingmoth.core.activity.DailyBonusEvaluator
import com.kingmoth.core.activity.Nutrients
import com.kingmoth.core.config.GameConfig
import com.kingmoth.core.config.RunChallenge
import com.kingmoth.core.model.Exercise
import com.kingmoth.core.model.ExerciseKind
import com.kingmoth.core.stats.ConversionResult
import com.kingmoth.core.stats.DailyBonuses
import com.kingmoth.core.stats.Derived
import com.kingmoth.core.stats.PoolInput
import com.kingmoth.core.stats.RepCounts
import com.kingmoth.core.stats.RunTotals
import com.kingmoth.core.stats.StatConverter
import com.kingmoth.protocol.StatsDto
import com.kingmoth.server.Database
import com.kingmoth.server.instant
import com.kingmoth.server.query
import com.kingmoth.server.queryOne
import java.sql.Connection
import java.time.Clock
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID

/** The pool scopes the server derives on request. */
enum class StatsScope(
    val wire: String,
) {
    LIFETIME("lifetime"),
    CAMPAIGN_DAY("campaign-day"),
}

/** One Calendar_Day in the player's time zone. */
private data class Day(
    val date: LocalDate,
    val start: Instant,
    val end: Instant,
)

private data class RunRow(
    val startMs: Long,
    val meters: Long,
    val seconds: Long,
)

/** Derives Fighter_Stats and Energy_Pool from the ledger. Client-sent stats are never read. */
class StatsService(
    private val db: Database,
    private val config: GameConfig,
    private val clock: Clock,
) {
    private val exercises = Exercise.entries.associateBy { it.wireName() }

    /** The derived pool for [scope] right now, or null when the conversion table is invalid. */
    suspend fun derive(
        accountId: UUID,
        scope: StatsScope,
    ): Derived? =
        db.transaction { c ->
            val day = today(c, accountId)
            val bonuses = bonuses(c, accountId, day)
            val input =
                when (scope) {
                    StatsScope.LIFETIME ->
                        PoolInput.Lifetime(
                            reps(c, accountId, null),
                            runs(c, accountId, null),
                            bonuses,
                        )
                    StatsScope.CAMPAIGN_DAY ->
                        PoolInput.CampaignDay(
                            reps(c, accountId, day),
                            runs(c, accountId, day),
                            bonuses,
                        )
                }
            ok(StatConverter.derive(input, config.conversion))
        }

    /** The wire form of a derived pool. */
    fun toDto(
        scope: StatsScope,
        d: Derived,
    ): StatsDto =
        StatsDto(scope.wire, d.stats.health, d.stats.armor, d.stats.attack, d.stats.stamina, d.energy, d.energyCap)

    private fun ok(result: ConversionResult): Derived? =
        when (result) {
            is ConversionResult.Ok -> result.derived
            is ConversionResult.Rejected -> null
        }

    private fun today(
        c: Connection,
        accountId: UUID,
    ): Day {
        val zone =
            checkNotNull(
                c.queryOne("SELECT time_zone FROM accounts WHERE id = ?", accountId) { ZoneId.of(it.getString(1)) },
            ) {
                "account $accountId has no profile row"
            }
        val date = LocalDate.now(clock.withZone(zone))
        return Day(date, date.atStartOfDay(zone).toInstant(), date.plusDays(1).atStartOfDay(zone).toInstant())
    }

    private fun reps(
        c: Connection,
        accountId: UUID,
        day: Day?,
    ): RepCounts {
        val base = "SELECT exercise, COUNT(*) FROM rep_records WHERE account_id = ? AND verified AND duel_id IS NULL"
        val rows =
            if (day == null) {
                c.query("$base GROUP BY exercise", accountId) { it.getString(1) to it.getLong(2) }
            } else {
                c.query("$base AND ts >= ? AND ts < ? GROUP BY exercise", accountId, day.start, day.end) {
                    it.getString(1) to
                        it.getLong(2)
                }
            }
        return RepCounts(rows.mapNotNull { (name, count) -> exercises[name]?.let { it to count } }.toMap())
    }

    private fun runs(
        c: Connection,
        accountId: UUID,
        day: Day?,
    ): RunTotals {
        val base = "SELECT start_ts, end_ts, distance_m FROM run_records WHERE account_id = ? AND verified"
        val map = { rs: java.sql.ResultSet ->
            val start = rs.instant(1).toEpochMilli()
            RunRow(start, rs.getLong("distance_m"), (rs.getTimestamp("end_ts").time - start) / MS)
        }
        val rows =
            if (day == null) {
                c.query(base, accountId, row = map)
            } else {
                c.query("$base AND start_ts >= ? AND start_ts < ?", accountId, day.start, day.end, row = map)
            }
        val completed = config.runChallenges.challenges.count { completedChallenge(it, rows) }
        return RunTotals(rows.sumOf { it.meters }, completed)
    }

    private fun completedChallenge(
        challenge: RunChallenge,
        runs: List<RunRow>,
    ): Boolean =
        if (challenge.singleRun) {
            runs.any { it.meters >= challenge.meters && it.seconds <= challenge.withinSeconds }
        } else {
            runs.any { first ->
                val end = first.startMs + challenge.withinSeconds * MS
                runs.filter { it.startMs in first.startMs..end }.sumOf { it.meters } >= challenge.meters
            }
        }

    private fun bonuses(
        c: Connection,
        accountId: UUID,
        day: Day,
    ): DailyBonuses {
        val (targetMl, nutrientGoals) = goals(c, accountId)
        val water =
            checkNotNull(
                c.queryOne(
                    "SELECT COALESCE(SUM(ml), 0) FROM hydration_entries WHERE account_id = ? AND ts >= ? AND ts < ?",
                    accountId,
                    day.start,
                    day.end,
                ) { it.getInt(1) },
            ) { "SUM always returns a row" }
        val food = foodTotals(c, accountId, day)
        val nutrition =
            nutrientGoals != null && DailyBonusEvaluator.nutrition(food, nutrientGoals, config.nutrition.tolerances)
        val reps = reps(c, accountId, day)
        val holds =
            reps.byExercise
                .filterKeys { it.kind == ExerciseKind.HOLD }
                .mapValues { (exercise, count) ->
                    count *
                        checkNotNull(config.formRules.ruleFor(exercise).holdRepIntervalSeconds)
                }
        val challenge = ChallengeRotation.forDate(day.date, config.challenges)
        return DailyBonuses(
            rejuvenation = DailyBonusEvaluator.rejuvenation(listOf(water), targetMl),
            nutrition = nutrition,
            dailyChallenge = ChallengeRotation.completed(challenge, reps.byExercise, holds),
        )
    }

    /** The player's water target and nutrient goals. Without a saved target the configured default applies. */
    private fun goals(
        c: Connection,
        accountId: UUID,
    ): Pair<Int, Nutrients?> =
        c.queryOne(
            "SELECT hydration_ml, kcal, protein_g, carbs_g, fat_g FROM goals WHERE account_id = ?",
            accountId,
        ) { rs ->
            val kcal = rs.getObject(2) as? Int
            rs.getInt("hydration_ml") to
                kcal?.let { Nutrients(it, rs.getInt("protein_g"), rs.getInt("carbs_g"), rs.getInt("fat_g")) }
        } ?: (config.activity.hydration.defaultTargetMl to null)

    private fun foodTotals(
        c: Connection,
        accountId: UUID,
        day: Day,
    ): Nutrients =
        checkNotNull(
            c.queryOne(FOOD_TOTALS, accountId, day.start, day.end) {
                Nutrients(it.getInt("kcal"), it.getInt("protein_g"), it.getInt("carbs_g"), it.getInt("fat_g"))
            },
        ) { "SUM always returns a row" }

    private companion object {
        const val MS = 1000L
    }
}

private val FOOD_TOTALS =
    """
    SELECT COALESCE(SUM(kcal), 0) AS kcal, COALESCE(SUM(protein_g), 0) AS protein_g,
           COALESCE(SUM(carbs_g), 0) AS carbs_g, COALESCE(SUM(fat_g), 0) AS fat_g
    FROM food_log_entries WHERE account_id = ? AND ts >= ? AND ts < ?
    """.trimIndent()
