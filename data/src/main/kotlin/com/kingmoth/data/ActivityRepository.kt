package com.kingmoth.data

import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import com.kingmoth.data.local.LocalRecord
import com.kingmoth.data.local.RecordDao
import com.kingmoth.data.local.RecordKind
import com.kingmoth.data.local.SyncState
import com.kingmoth.data.sync.SyncWorker
import com.kingmoth.protocol.FoodLogEntryDto
import com.kingmoth.protocol.HydrationEntryDto
import com.kingmoth.protocol.KingMothJson
import com.kingmoth.protocol.RepRecordDto
import com.kingmoth.protocol.RunRecordDto
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.KSerializer
import java.time.Instant
import java.time.LocalDate

/**
 * The only place the app saves activity. Every record goes to the device database first and is then synced to
 * the Workout_Ledger by [SyncWorker], so nothing is lost offline.
 */
class ActivityRepository(
    private val dao: RecordDao,
    private val workManager: WorkManager,
    private val zones: ZoneSource,
) {
    /** Saves verified Reps from one Workout_Session. */
    suspend fun saveReps(reps: List<RepRecordDto>) =
        save(reps.map { local(it.recordId, RecordKind.REP, it.timestampMs, RepRecordDto.serializer(), it) })

    /** Saves a finished run. The server decides whether it is verified. */
    suspend fun saveRun(run: RunRecordDto) =
        save(listOf(local(run.recordId, RecordKind.RUN, run.startMs, RunRecordDto.serializer(), run)))

    /** Saves a Hydration_Entry. */
    suspend fun saveHydration(entry: HydrationEntryDto) =
        save(
            listOf(
                local(entry.recordId, RecordKind.HYDRATION, entry.timestampMs, HydrationEntryDto.serializer(), entry),
            ),
        )

    /** Saves a Food_Log entry. */
    suspend fun saveFood(entry: FoodLogEntryDto) =
        save(listOf(local(entry.recordId, RecordKind.FOOD, entry.timestampMs, FoodLogEntryDto.serializer(), entry)))

    /** Deletes a local record. Synced deletions go through the API. */
    suspend fun delete(recordId: String) = dao.delete(recordId)

    /** Every record from [from] to [to] inclusive. */
    fun observeRange(
        from: LocalDate,
        to: LocalDate,
    ): Flow<List<LocalRecord>> = dao.observeRange(from.toString(), to.toString())

    /** How many records need a manual resubmit after five failed attempts. */
    fun observeStuck(): Flow<Int> = dao.observeStuck()

    /** Resubmits every record that ran out of automatic attempts. */
    suspend fun resubmit() {
        dao.resubmitAll()
        scheduleSync(workManager)
    }

    private suspend fun save(records: List<LocalRecord>) {
        dao.insertAll(records)
        scheduleSync(workManager)
    }

    private fun <T> local(
        recordId: String,
        kind: RecordKind,
        timestampMs: Long,
        serializer: KSerializer<T>,
        value: T,
    ): LocalRecord =
        LocalRecord(
            recordId = recordId,
            kind = kind,
            timestampMs = timestampMs,
            dayKey =
                Instant
                    .ofEpochMilli(timestampMs)
                    .atZone(zones.zone())
                    .toLocalDate()
                    .toString(),
            payload = KingMothJson.encodeToString(serializer, value),
            syncState = SyncState.PENDING,
            attempts = 0,
            reason = null,
        )

    companion object {
        private const val SYNC_WORK = "kingmoth-sync"

        /** Runs the sync worker as soon as the network is available. */
        fun scheduleSync(workManager: WorkManager) {
            val request =
                OneTimeWorkRequestBuilder<SyncWorker>()
                    .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                    .build()
            workManager.enqueueUniqueWork(SYNC_WORK, ExistingWorkPolicy.APPEND_OR_REPLACE, request)
        }
    }
}
