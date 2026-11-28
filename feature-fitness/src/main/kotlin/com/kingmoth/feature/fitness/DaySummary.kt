package com.kingmoth.feature.fitness

import com.kingmoth.core.activity.ChallengeRotation
import com.kingmoth.core.activity.LocationFix
import com.kingmoth.core.activity.Nutrients
import com.kingmoth.core.activity.RunPlausibility
import com.kingmoth.core.activity.StreakCalculator
import com.kingmoth.core.config.ExerciseTarget
import com.kingmoth.core.config.GameConfig
import com.kingmoth.core.model.Exercise
import com.kingmoth.core.stats.RepCounts
import com.kingmoth.data.local.LocalRecord
import com.kingmoth.data.local.RecordKind
import com.kingmoth.data.local.SyncState
import com.kingmoth.protocol.FoodLogEntryDto
import com.kingmoth.protocol.HydrationEntryDto
import com.kingmoth.protocol.KingMothJson
import com.kingmoth.protocol.RepRecordDto
import com.kingmoth.protocol.RunRecordDto
import java.time.LocalDate

/** One Calendar_Day of activity as the dashboard shows it. */
data class DaySummary(
    val date: LocalDate,
    val repsByExercise: Map<Exercise, Int>,
    val runMeters: Long,
    val waterMl: Int,
    val nutrients: Nutrients,
    val challenge: List<ExerciseTarget>,
    val challengeDone: Boolean,
    val streak: Int,
    val pendingSync: Int,
    val rejected: Int,
)

/** Builds [DaySummary] values from local records. Pure, so the dashboard math is testable without a device. */
class DaySummaryCalculator(
    private val config: GameConfig,
) {
    private val exercises = Exercise.entries.associateBy { it.name.lowercase() }

    /** The summary for [today] from every record from the last streak window up to today. */
    fun summarize(
        today: LocalDate,
        records: List<LocalRecord>,
    ): DaySummary {
        val byDay = records.filter { it.syncState != SyncState.REJECTED }.groupBy { LocalDate.parse(it.dayKey) }
        val todays = byDay[today].orEmpty()
        val reps = repCounts(todays)
        val holdSeconds =
            reps
                .filterKeys { it.kind == com.kingmoth.core.model.ExerciseKind.HOLD }
                .mapValues { (e, n) -> n.toLong() * checkNotNull(config.formRules.ruleFor(e).holdRepIntervalSeconds) }
        val challenge = ChallengeRotation.forDate(today, config.challenges)
        val qualifying = byDay.filterValues { day -> day.any { it.kind == RecordKind.REP } || runMeters(day) > 0 }.keys
        return DaySummary(
            date = today,
            repsByExercise = reps,
            runMeters = runMeters(todays),
            waterMl =
                todays.filter { it.kind == RecordKind.HYDRATION }.sumOf {
                    decode(
                        HydrationEntryDto.serializer(),
                        it,
                    ).ml
                },
            nutrients =
                todays
                    .filter { it.kind == RecordKind.FOOD }
                    .map {
                        food(
                            it,
                        )
                    }.fold(Nutrients.ZERO, Nutrients::plus),
            challenge = challenge,
            challengeDone = ChallengeRotation.completed(challenge, reps.mapValues { it.value.toLong() }, holdSeconds),
            streak = StreakCalculator.streak(qualifying, today),
            pendingSync =
                todays.count {
                    it.syncState == SyncState.PENDING ||
                        it.syncState == SyncState.NEEDS_MANUAL_RESUBMIT
                },
            rejected = records.count { it.syncState == SyncState.REJECTED && it.dayKey == today.toString() },
        )
    }

    /** Every verified Rep in [records] that the server has not rejected, per exercise, for the Fighter preview. */
    fun allReps(records: List<LocalRecord>): RepCounts =
        RepCounts(repCounts(records.filter { it.syncState != SyncState.REJECTED }).mapValues { it.value.toLong() })

    private fun repCounts(day: List<LocalRecord>): Map<Exercise, Int> =
        day
            .filter { it.kind == RecordKind.REP }
            .mapNotNull { exercises[decode(RepRecordDto.serializer(), it).exercise] }
            .groupingBy { it }
            .eachCount()

    /** Run distance from the plausibility check the server also runs; only plausible runs count. */
    private fun runMeters(day: List<LocalRecord>): Long =
        day.filter { it.kind == RecordKind.RUN }.sumOf { record ->
            val run = decode(RunRecordDto.serializer(), record)
            val fixes =
                run.fixes.map {
                    LocationFix(
                        it.timeMs,
                        it.latitude,
                        it.longitude,
                        it.accuracyMeters,
                        it.isMock,
                    )
                }
            val eval = RunPlausibility.evaluate(fixes, run.steps, config.activity.run)
            if (eval.verified) eval.distanceMeters else 0L
        }

    private fun food(record: LocalRecord): Nutrients {
        val f = decode(FoodLogEntryDto.serializer(), record)
        return Nutrients(f.kcal, f.proteinG, f.carbsG, f.fatG)
    }

    private fun <T> decode(
        serializer: kotlinx.serialization.KSerializer<T>,
        record: LocalRecord,
    ): T = KingMothJson.decodeFromString(serializer, record.payload)
}
