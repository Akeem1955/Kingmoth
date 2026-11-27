package com.kingmoth.data.local

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import kotlinx.coroutines.flow.Flow

/** The kinds of record the device keeps until the Workout_Ledger confirms them. */
enum class RecordKind {
    REP,
    RUN,
    HYDRATION,
    FOOD,
}

/** Where a local record stands with the Workout_Ledger. */
enum class SyncState {
    PENDING,
    CONFIRMED,
    REJECTED,
    NEEDS_MANUAL_RESUBMIT,
}

/**
 * One activity record kept on the device. [payload] is the exact protocol DTO as JSON, stored without modification
 * so a retry sends what was recorded. [dayKey] is the Calendar_Day in the player's time zone, for the dashboard.
 */
@Entity(tableName = "records", indices = [Index("kind", "dayKey"), Index("syncState")])
data class LocalRecord(
    @PrimaryKey val recordId: String,
    val kind: RecordKind,
    val timestampMs: Long,
    val dayKey: String,
    val payload: String,
    val syncState: SyncState,
    val attempts: Int,
    val reason: String?,
)

/** Reads and writes local records. */
@Dao
interface RecordDao {
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAll(records: List<LocalRecord>)

    @Query("SELECT * FROM records WHERE dayKey = :dayKey ORDER BY timestampMs")
    fun observeDay(dayKey: String): Flow<List<LocalRecord>>

    @Query("SELECT * FROM records WHERE dayKey >= :fromKey AND dayKey <= :toKey ORDER BY timestampMs")
    fun observeRange(
        fromKey: String,
        toKey: String,
    ): Flow<List<LocalRecord>>

    @Query("SELECT payload FROM records WHERE kind = :kind")
    suspend fun payloads(kind: RecordKind): List<String>

    @Query("SELECT * FROM records WHERE syncState = 'PENDING' ORDER BY timestampMs LIMIT :limit")
    suspend fun pending(limit: Int): List<LocalRecord>

    @Query("SELECT COUNT(*) FROM records WHERE syncState = 'NEEDS_MANUAL_RESUBMIT'")
    fun observeStuck(): Flow<Int>

    @Query("UPDATE records SET syncState = :state, reason = :reason WHERE recordId = :recordId")
    suspend fun setState(
        recordId: String,
        state: SyncState,
        reason: String?,
    )

    @Query(
        """
        UPDATE records SET attempts = attempts + 1,
        syncState = CASE WHEN attempts + 1 >= :max THEN 'NEEDS_MANUAL_RESUBMIT' ELSE 'PENDING' END
        WHERE recordId IN (:ids)
        """,
    )
    suspend fun failedAttempt(
        ids: List<String>,
        max: Int,
    )

    @Query("UPDATE records SET syncState = 'PENDING', attempts = 0 WHERE syncState = 'NEEDS_MANUAL_RESUBMIT'")
    suspend fun resubmitAll()

    @Query("DELETE FROM records WHERE recordId = :recordId")
    suspend fun delete(recordId: String)
}

/** The app's local database. */
@Database(entities = [LocalRecord::class], version = 1, exportSchema = true)
abstract class KingMothDatabase : RoomDatabase() {
    /** Activity records. */
    abstract fun records(): RecordDao
}
