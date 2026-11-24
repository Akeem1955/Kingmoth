package com.kingmoth.server.ledger

import com.kingmoth.core.activity.LocationFix
import com.kingmoth.core.activity.RunPlausibility
import com.kingmoth.core.activity.RunProblem
import com.kingmoth.core.config.GameConfig
import com.kingmoth.core.model.Exercise
import com.kingmoth.core.model.ExerciseKind
import com.kingmoth.protocol.BatchResultDto
import com.kingmoth.protocol.FoodLogEntryDto
import com.kingmoth.protocol.HydrationEntryDto
import com.kingmoth.protocol.KingMothJson
import com.kingmoth.protocol.LocationFixDto
import com.kingmoth.protocol.RecordResultDto
import com.kingmoth.protocol.RecordStatus
import com.kingmoth.protocol.RepBatchDto
import com.kingmoth.protocol.RepRecordDto
import com.kingmoth.protocol.RunRecordDto
import com.kingmoth.protocol.RunResultDto
import com.kingmoth.server.Database
import com.kingmoth.server.update
import kotlinx.serialization.builtins.ListSerializer
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.util.UUID

/** The name an exercise has in config files and on the wire, for example "jumping_jack". */
fun Exercise.wireName(): String = name.lowercase()

private fun status(inserted: Boolean) = if (inserted) RecordStatus.ACCEPTED else RecordStatus.ALREADY_ACCEPTED

/**
 * The Rep part of the Workout_Ledger. Each record is accepted once per id. The server decides whether a Rep is
 * plausible; implausible Reps are stored as unverified and never count toward any pool.
 */
class RepLedger(
    private val db: Database,
    private val config: GameConfig,
    private val clock: Clock,
) {
    private val exercises: Map<String, Exercise> = Exercise.entries.associateBy { it.wireName() }

    /** Stores a batch of Rep records. */
    suspend fun submit(
        accountId: UUID,
        batch: RepBatchDto,
    ): BatchResultDto {
        val now = clock.instant()
        val problems = batch.records.associate { it.recordId to problemOf(it, now) }
        val plausible = plausibleIds(batch.records.filter { problems[it.recordId] == null })
        return db.transaction { c ->
            BatchResultDto(
                batch.records.map { record ->
                    val problem = problems[record.recordId]
                    if (problem != null) {
                        RecordResultDto(record.recordId, RecordStatus.REJECTED, problem)
                    } else {
                        val ok = record.recordId in plausible
                        val inserted =
                            c.update(
                                INSERT_REP,
                                record.recordId,
                                accountId,
                                record.exercise,
                                Instant.ofEpochMilli(record.timestampMs),
                                now,
                                record.duelId,
                                ok,
                            ) == 1
                        RecordResultDto(record.recordId, status(inserted), if (ok) null else "too fast")
                    }
                },
            )
        }
    }

    private fun problemOf(
        record: RepRecordDto,
        now: Instant,
    ): String? =
        when {
            record.recordId.isBlank() -> "record id is required"
            record.exercise !in exercises -> "unknown exercise '${record.exercise}'"
            record.timestampMs > now.plus(CLOCK_SKEW).toEpochMilli() -> "timestamp is in the future"
            else -> null
        }

    /** Reps of one exercise closer together than the Form_Rules allow cannot be real. */
    private fun plausibleIds(records: List<RepRecordDto>): Set<String> =
        records
            .groupBy { it.exercise to it.duelId }
            .flatMap { (key, reps) ->
                spaced(reps.sortedBy { it.timestampMs }, minGapMs(exercises.getValue(key.first)))
            }.toSet()

    private fun spaced(
        sorted: List<RepRecordDto>,
        gap: Long,
    ): List<String> {
        var last: Long? = null
        return sorted.mapNotNull { rep ->
            val previous = last
            if (previous == null || rep.timestampMs - previous >= gap) {
                last = rep.timestampMs
                rep.recordId
            } else {
                null
            }
        }
    }

    private fun minGapMs(exercise: Exercise): Long {
        val rule = config.formRules.ruleFor(exercise)
        return when (exercise.kind) {
            ExerciseKind.CYCLE -> checkNotNull(rule.minCycleMs) / checkNotNull(rule.repsPerCycle)
            ExerciseKind.HOLD -> checkNotNull(rule.holdRepIntervalSeconds) * MS_PER_SECOND - HOLD_TOLERANCE_MS
        }
    }

    private companion object {
        val CLOCK_SKEW: Duration = Duration.ofMinutes(5)
        const val MS_PER_SECOND = 1000L
        const val HOLD_TOLERANCE_MS = 200L
    }
}

/** Runs, water and food in the Workout_Ledger. Run verification is always computed here, never taken from a client. */
class ActivityLedger(
    private val db: Database,
    private val config: GameConfig,
    private val clock: Clock,
) {
    /** Stores one run after re-running plausibility on the server. */
    suspend fun submitRun(
        accountId: UUID,
        run: RunRecordDto,
    ): RunResultDto {
        val fixes = run.fixes.map { LocationFix(it.timeMs, it.latitude, it.longitude, it.accuracyMeters, it.isMock) }
        val eval = RunPlausibility.evaluate(fixes, run.steps, config.activity.run)
        val reason = eval.problem?.let(::describe)
        val route = KingMothJson.encodeToString(ListSerializer(LocationFixDto.serializer()), run.fixes)
        val inserted =
            db.transaction { c ->
                c.update(
                    INSERT_RUN,
                    run.recordId,
                    accountId,
                    Instant.ofEpochMilli(run.startMs),
                    Instant.ofEpochMilli(run.endMs),
                    run.steps,
                    route,
                    eval.distanceMeters,
                    eval.verified,
                    reason,
                    clock.instant(),
                ) == 1
            }
        return RunResultDto(run.recordId, status(inserted), eval.distanceMeters, eval.verified, reason)
    }

    /** Stores Hydration_Entries. */
    suspend fun submitHydration(
        accountId: UUID,
        entries: List<HydrationEntryDto>,
    ): BatchResultDto {
        val max = config.activity.hydration.maxSingleEntryMl
        return db.transaction { c ->
            BatchResultDto(
                entries.map { e ->
                    if (e.ml !in 1..max) {
                        RecordResultDto(e.recordId, RecordStatus.REJECTED, "amount must be between 1 and $max ml")
                    } else {
                        val inserted =
                            c.update(
                                "INSERT INTO hydration_entries (record_id, account_id, ts, ml, source, external_id) " +
                                    "VALUES (?, ?, ?, ?, ?, ?) ON CONFLICT DO NOTHING",
                                e.recordId,
                                accountId,
                                Instant.ofEpochMilli(e.timestampMs),
                                e.ml,
                                e.source.name,
                                e.externalId,
                            ) == 1
                        RecordResultDto(e.recordId, status(inserted))
                    }
                },
            )
        }
    }

    /** Stores Food_Log entries. */
    suspend fun submitFood(
        accountId: UUID,
        entries: List<FoodLogEntryDto>,
    ): BatchResultDto =
        db.transaction { c ->
            BatchResultDto(
                entries.map { e ->
                    val bad = listOf(e.grams, e.kcal, e.proteinG, e.carbsG, e.fatG).any { it < 0 } || e.name.isBlank()
                    if (bad) {
                        RecordResultDto(
                            e.recordId,
                            RecordStatus.REJECTED,
                            "name is required and amounts cannot be negative",
                        )
                    } else {
                        val inserted =
                            c.update(
                                INSERT_FOOD,
                                e.recordId,
                                accountId,
                                Instant.ofEpochMilli(e.timestampMs),
                                e.meal.name,
                                e.name,
                                e.grams,
                                e.kcal,
                                e.proteinG,
                                e.carbsG,
                                e.fatG,
                                e.source.name,
                            ) == 1
                        RecordResultDto(e.recordId, status(inserted))
                    }
                },
            )
        }

    /** Deletes one of the player's records. Deleting a run deletes its route with it. */
    suspend fun delete(
        kind: RecordKind,
        accountId: UUID,
        recordId: String,
    ): Boolean =
        db.transaction { c ->
            c.update("DELETE FROM ${kind.table} WHERE record_id = ? AND account_id = ?", recordId, accountId) ==
                1
        }

    private fun describe(problem: RunProblem): String =
        when (problem) {
            RunProblem.MockLocation -> "mock locations are not accepted"
            is RunProblem.StepMismatch -> "step count does not match the distance"
            RunProblem.NoStepData -> "no step data"
            RunProblem.NoDistance -> "no distance recorded"
        }
}

/** Deletable record kinds. The table name is fixed here and never comes from a request. */
enum class RecordKind(
    val table: String,
) {
    RUN("run_records"),
    HYDRATION("hydration_entries"),
    FOOD("food_log_entries"),
}

private val INSERT_REP =
    """
    INSERT INTO rep_records (record_id, account_id, exercise, ts, accepted_at, duel_id, verified)
    VALUES (?, ?, ?, ?, ?, ?, ?) ON CONFLICT (record_id) DO NOTHING
    """.trimIndent()

private val INSERT_RUN =
    """
    INSERT INTO run_records
        (record_id, account_id, start_ts, end_ts, steps, route, distance_m, verified, reason, accepted_at)
    VALUES (?, ?, ?, ?, ?, ?::jsonb, ?, ?, ?, ?) ON CONFLICT (record_id) DO NOTHING
    """.trimIndent()

private val INSERT_FOOD =
    """
    INSERT INTO food_log_entries
        (record_id, account_id, ts, meal, name, grams, kcal, protein_g, carbs_g, fat_g, source)
    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?) ON CONFLICT (record_id) DO NOTHING
    """.trimIndent()
