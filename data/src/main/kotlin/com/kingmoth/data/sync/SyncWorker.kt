package com.kingmoth.data.sync

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.kingmoth.core.config.GameConfig
import com.kingmoth.data.local.LocalRecord
import com.kingmoth.data.local.RecordDao
import com.kingmoth.data.local.RecordKind
import com.kingmoth.data.local.SyncState
import com.kingmoth.data.remote.ApiResult
import com.kingmoth.data.remote.LedgerApi
import com.kingmoth.protocol.BatchResultDto
import com.kingmoth.protocol.FoodLogEntryDto
import com.kingmoth.protocol.HydrationEntryDto
import com.kingmoth.protocol.KingMothJson
import com.kingmoth.protocol.RecordStatus
import com.kingmoth.protocol.RepBatchDto
import com.kingmoth.protocol.RepRecordDto
import com.kingmoth.protocol.RunRecordDto
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import java.util.UUID

/**
 * Sends pending records to the Workout_Ledger. Records are never modified; each failure counts one attempt, and
 * after the configured maximum a record waits for the player's manual resubmit.
 */
@HiltWorker
class SyncWorker
    @AssistedInject
    constructor(
        @Assisted context: Context,
        @Assisted params: WorkerParameters,
        private val dao: RecordDao,
        private val api: LedgerApi,
        private val config: GameConfig,
    ) : CoroutineWorker(context, params) {
        override suspend fun doWork(): Result {
            val pending = dao.pending(BATCH)
            var retry = false
            pending.groupBy { it.kind }.forEach { (kind, records) ->
                retry = retry or !send(kind, records)
            }
            return if (retry) Result.retry() else Result.success()
        }

        /** Sends one kind of record. Returns false when the server could not be reached. */
        private suspend fun send(
            kind: RecordKind,
            records: List<LocalRecord>,
        ): Boolean =
            when (kind) {
                RecordKind.REP ->
                    apply(
                        records,
                        api.submitReps(
                            RepBatchDto(
                                UUID.randomUUID().toString(),
                                records.map {
                                    decode(RepRecordDto.serializer(), it)
                                },
                            ),
                        ),
                    )
                RecordKind.HYDRATION ->
                    apply(
                        records,
                        api.submitHydration(records.map { decode(HydrationEntryDto.serializer(), it) }),
                    )
                RecordKind.FOOD ->
                    apply(
                        records,
                        api.submitFood(records.map { decode(FoodLogEntryDto.serializer(), it) }),
                    )
                RecordKind.RUN -> records.all { sendRun(it) }
            }

        private suspend fun sendRun(record: LocalRecord): Boolean =
            when (val result = api.submitRun(decode(RunRecordDto.serializer(), record))) {
                is ApiResult.Ok -> {
                    val reason = result.value.reason
                    dao.setState(record.recordId, SyncState.CONFIRMED, reason)
                    true
                }
                is ApiResult.Refused -> {
                    dao.setState(record.recordId, SyncState.REJECTED, result.error.message)
                    true
                }
                ApiResult.SignedOut, is ApiResult.Offline -> {
                    dao.failedAttempt(listOf(record.recordId), config.timeouts.maxSubmitAttempts)
                    false
                }
            }

        private suspend fun apply(
            records: List<LocalRecord>,
            result: ApiResult<BatchResultDto>,
        ): Boolean =
            when (result) {
                is ApiResult.Ok -> {
                    result.value.results.forEach { r ->
                        val state = if (r.status == RecordStatus.REJECTED) SyncState.REJECTED else SyncState.CONFIRMED
                        dao.setState(r.recordId, state, r.reason)
                    }
                    true
                }
                is ApiResult.Refused -> {
                    records.forEach { dao.setState(it.recordId, SyncState.REJECTED, result.error.message) }
                    true
                }
                ApiResult.SignedOut, is ApiResult.Offline -> {
                    dao.failedAttempt(records.map { it.recordId }, config.timeouts.maxSubmitAttempts)
                    false
                }
            }

        private fun <T> decode(
            serializer: kotlinx.serialization.KSerializer<T>,
            record: LocalRecord,
        ): T = KingMothJson.decodeFromString(serializer, record.payload)

        private companion object {
            const val BATCH = 200
        }
    }
