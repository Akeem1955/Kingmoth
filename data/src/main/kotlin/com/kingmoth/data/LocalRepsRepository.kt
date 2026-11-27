package com.kingmoth.data

import com.kingmoth.core.model.Exercise
import com.kingmoth.core.stats.RepCounts
import com.kingmoth.data.local.RecordDao
import com.kingmoth.data.local.RecordKind
import com.kingmoth.protocol.KingMothJson
import com.kingmoth.protocol.RepRecordDto

/**
 * The Camera_Verified Reps saved on this device. Local mode builds its Fighter from these when no server is
 * configured; online modes always use the server's pools instead.
 */
class LocalRepsRepository(
    private val dao: RecordDao,
) {
    /** Every saved Rep, per exercise. */
    suspend fun counts(): RepCounts {
        val byName = Exercise.entries.associateBy { it.name.lowercase() }
        val counts =
            dao
                .payloads(RecordKind.REP)
                .mapNotNull { byName[KingMothJson.decodeFromString(RepRecordDto.serializer(), it).exercise] }
                .groupingBy { it }
                .eachCount()
        return RepCounts(counts.mapValues { it.value.toLong() })
    }
}
