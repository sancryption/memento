package com.memento.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface ObservedMediaDao {
    @Query("SELECT * FROM observed_media ORDER BY dateAddedEpochMs DESC")
    fun observeAll(): Flow<List<ObservedMediaEntity>>

    @Query("""SELECT * FROM observed_media WHERE scopeAccount = :account AND scopeOrigin = :origin
        AND scopeDevice = :device AND isNewlyDetected = 1""")
    fun captureCandidates(account: String, origin: String, device: String): Flow<List<ObservedMediaEntity>>

    @Query("""SELECT * FROM observed_media WHERE scopeAccount = :account AND scopeOrigin = :origin
        AND scopeDevice = :device AND isNewlyDetected = 1""")
    suspend fun captureSnapshot(account: String, origin: String, device: String): List<ObservedMediaEntity>

    @Query("SELECT * FROM observed_media WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): ObservedMediaEntity?

    @Query("SELECT * FROM observed_media WHERE identityToken = :token LIMIT 1")
    suspend fun getByIdentityToken(token: String): ObservedMediaEntity?

    @Query("""SELECT * FROM observed_media WHERE scopeAccount = :account AND scopeOrigin = :origin
        AND scopeDevice = :device AND identityToken IN (:tokens)""")
    suspend fun getByTokens(account: String, origin: String, device: String, tokens: List<String>): List<ObservedMediaEntity>

    @Query("""SELECT * FROM observed_media WHERE volumeName = :volume""")
    suspend fun getVolume(volume: String): List<ObservedMediaEntity>

    @Query("""UPDATE observed_media SET lifecycleState = 'EXPIRED', lastVerifiedAtEpochMs = :nowMs
        WHERE keepForever = 0 AND isProtected = 0 AND lifecycleState = 'ACTIVE'
          AND expiresAtEpochMs IS NOT NULL AND expiresAtEpochMs <= :nowMs""")
    suspend fun refreshDue(nowMs: Long): Int

    @Query("""SELECT * FROM observed_media WHERE scopeAccount = :account AND scopeOrigin = :origin
        AND scopeDevice = :device AND volumeName = :volume AND mediaStoreId IN (:ids)
        AND availability = 'AVAILABLE'""")
    suspend fun currentCoordinates(account: String, origin: String, device: String, volume: String,
        ids: List<Long>): List<ObservedMediaEntity>

    @Query("SELECT * FROM observed_media")
    suspend fun getAllSnapshot(): List<ObservedMediaEntity>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(entity: ObservedMediaEntity)

    @Update
    suspend fun update(entity: ObservedMediaEntity)

    @Query(
        "UPDATE observed_media SET availability = :availability, lastVerifiedAtEpochMs = :nowMs WHERE id = :id",
    )
    suspend fun markAvailability(id: String, availability: String, nowMs: Long)

    @Query(
        "UPDATE observed_media SET isNewlyDetected = 0 WHERE isNewlyDetected = 1",
    )
    suspend fun clearNewlyDetectedFlags()

    @Query("SELECT COUNT(*) FROM observed_media")
    suspend fun countAll(): Int

    @Query(
        "UPDATE observed_media SET syncStatus = :syncStatus WHERE id = :id",
    )
    suspend fun updateSyncStatus(id: String, syncStatus: String)
}

@Dao
interface DeviceStateDao {
    @Query("SELECT * FROM device_state LIMIT 1")
    fun observe(): Flow<DeviceStateEntity?>

    @Query("SELECT * FROM device_state LIMIT 1")
    suspend fun get(): DeviceStateEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: DeviceStateEntity)
}

@Dao
interface SyncOutboxDao {
    @Query("SELECT EXISTS(SELECT 1 FROM sync_outbox WHERE itemId = :itemId AND status NOT IN ('ACCEPTED','SUPERSEDED'))")
    suspend fun hasUnresolved(itemId: String): Boolean

    @Query("SELECT * FROM sync_outbox WHERE itemId = :itemId AND status NOT IN ('ACCEPTED','SUPERSEDED') ORDER BY rowid")
    suspend fun unresolvedForItem(itemId: String): List<SyncOutboxEntity>

    @Query("""UPDATE sync_outbox SET status = 'SUPERSEDED', updatedAtEpochMs = :now
        WHERE itemId = :itemId AND eventKind = :kind AND status NOT IN ('ACCEPTED','SUPERSEDED')""")
    suspend fun supersede(itemId: String, kind: String, now: Long): Int

    @Query("SELECT * FROM sync_outbox WHERE status = 'PENDING' ORDER BY rowid ASC LIMIT :limit")
    suspend fun getPending(limit: Int = 10): List<SyncOutboxEntity>

    // Insertion order survives wall-clock changes. Never send successors of a rejected decision.
    @Query("""
        SELECT pending.* FROM sync_outbox AS pending
        WHERE pending.status = 'PENDING' AND NOT EXISTS (
            SELECT 1 FROM sync_outbox AS prior
            WHERE prior.itemId = pending.itemId AND prior.rowid < pending.rowid
              AND prior.status NOT IN ('ACCEPTED','SUPERSEDED')
        ) ORDER BY pending.rowid LIMIT 1
    """)
    suspend fun nextSendable(): SyncOutboxEntity?

    @Query("SELECT EXISTS(SELECT 1 FROM sync_outbox WHERE status IN ('CONFLICT', 'FAILED', 'REJECTED'))")
    suspend fun hasIssues(): Boolean

    @Query("SELECT COUNT(*) FROM sync_outbox WHERE status = 'PENDING'")
    fun observePendingCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM sync_outbox WHERE status = 'CONFLICT'")
    fun observeConflictCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM sync_outbox WHERE status IN ('FAILED', 'REJECTED')")
    fun observeFailedCount(): Flow<Int>

    @Query("SELECT * FROM sync_outbox WHERE status IN ('CONFLICT', 'FAILED', 'REJECTED') ORDER BY updatedAtEpochMs DESC LIMIT 20")
    fun observeIssues(): Flow<List<SyncOutboxEntity>>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIgnore(entity: SyncOutboxEntity): Long

    @Query(
        "UPDATE sync_outbox SET status = :status, attemptCount = attemptCount + 1, lastErrorCode = :errorCode, updatedAtEpochMs = :nowMs WHERE clientEventId = :clientEventId",
    )
    suspend fun markResult(clientEventId: String, status: String, errorCode: String?, nowMs: Long)

    @Query(
        "UPDATE sync_outbox SET status = 'PENDING', updatedAtEpochMs = :nowMs WHERE status = 'FAILED'",
    )
    suspend fun retryFailed(nowMs: Long)
}

@Dao
interface InboxEventDao {
    @Query("SELECT EXISTS(SELECT 1 FROM inbox_events WHERE eventId = :eventId)")
    suspend fun exists(eventId: String): Boolean

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIgnore(entity: InboxEventEntity): Long
}

@Dao
interface ObservationCheckpointDao {
    @Query("SELECT * FROM observation_checkpoints")
    suspend fun getAll(): List<ObservationCheckpointEntity>

    @Query("SELECT * FROM observation_checkpoints")
    fun observeAll(): Flow<List<ObservationCheckpointEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: ObservationCheckpointEntity)
}

@Dao
interface AppPreferenceDao {
    @Query("SELECT * FROM app_preferences LIMIT 1")
    fun observe(): Flow<AppPreferenceEntity?>

    @Query("SELECT * FROM app_preferences LIMIT 1")
    suspend fun get(): AppPreferenceEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entity: AppPreferenceEntity)
}

@Dao
interface TransactionalDao {
    @Transaction
    suspend fun runInTransaction(block: suspend () -> Unit) {
        block()
    }
}
