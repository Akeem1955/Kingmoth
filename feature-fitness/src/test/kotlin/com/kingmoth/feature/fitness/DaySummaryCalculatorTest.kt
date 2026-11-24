package com.kingmoth.feature.fitness

import com.kingmoth.core.config.BundledConfig
import com.kingmoth.core.config.ConfigLoadResult
import com.kingmoth.data.local.LocalRecord
import com.kingmoth.data.local.RecordKind
import com.kingmoth.data.local.SyncState
import com.kingmoth.protocol.EntrySource
import com.kingmoth.protocol.HydrationEntryDto
import com.kingmoth.protocol.KingMothJson
import com.kingmoth.protocol.RepRecordDto
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.property.Arb
import io.kotest.property.PropTestConfig
import io.kotest.property.arbitrary.enum
import io.kotest.property.arbitrary.int
import io.kotest.property.arbitrary.list
import io.kotest.property.checkAll
import java.time.LocalDate

private val gameConfig = (BundledConfig.load() as ConfigLoadResult.Loaded).config
private val today = LocalDate.of(2026, 11, 23)

private fun rep(
    id: String,
    exercise: com.kingmoth.core.model.Exercise,
    day: LocalDate,
    state: SyncState,
) = LocalRecord(
    id,
    RecordKind.REP,
    0,
    day.toString(),
    KingMothJson.encodeToString(RepRecordDto.serializer(), RepRecordDto(id, exercise.name.lowercase(), 0)),
    state,
    0,
    null,
)

private fun water(
    id: String,
    ml: Int,
) = LocalRecord(
    id,
    RecordKind.HYDRATION,
    0,
    today.toString(),
    KingMothJson.encodeToString(HydrationEntryDto.serializer(), HydrationEntryDto(id, 0, ml, EntrySource.APP)),
    SyncState.CONFIRMED,
    0,
    null,
)

class DaySummaryCalculatorTest :
    FunSpec({
        test("today's Reps, water and pending count come from today's non-rejected records only") {
            checkAll(
                PropTestConfig(iterations = 100),
                Arb.list(Arb.enum<com.kingmoth.core.model.Exercise>(), 0..40),
                Arb.list(
                    Arb.int(
                        1..1500,
                    ),
                    0..10,
                ),
            ) { exercises, waters ->
                val reps =
                    exercises.mapIndexed { i, e ->
                        rep(
                            "r$i",
                            e,
                            today,
                            if (i % 3 ==
                                0
                            ) {
                                SyncState.PENDING
                            } else {
                                SyncState.CONFIRMED
                            },
                        )
                    }
                val rejected = rep("x", com.kingmoth.core.model.Exercise.SQUAT, today, SyncState.REJECTED)
                val yesterday =
                    rep("y", com.kingmoth.core.model.Exercise.SQUAT, today.minusDays(1), SyncState.CONFIRMED)
                val drinks = waters.mapIndexed { i, ml -> water("w$i", ml) }
                val summary = DaySummaryCalculator(gameConfig).summarize(today, reps + rejected + yesterday + drinks)
                summary.repsByExercise shouldBe exercises.groupingBy { it }.eachCount()
                summary.waterMl shouldBe waters.sum()
                summary.pendingSync shouldBe reps.count { it.syncState == SyncState.PENDING }
                summary.rejected shouldBe 1
                summary.streak shouldBe if (exercises.isEmpty()) 1 else 2
            }
        }
    })
