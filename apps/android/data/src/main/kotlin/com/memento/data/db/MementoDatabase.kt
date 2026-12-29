package com.memento.data.db

import android.content.Context
import com.memento.core.SecureCredentialStore
import com.memento.data.storageFile
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

/**
 * Authoritative local Room persistence for Memento Android.
 * Schema is exported (`exportSchema = true`) for explicit reviewed migrations.
 * Destructive migration fallback is intentionally forbidden in production to preserve user data.
 */
@Database(
    entities = [
        ObservedMediaEntity::class,
        DeviceStateEntity::class,
        SyncOutboxEntity::class,
        InboxEventEntity::class,
        ObservationCheckpointEntity::class,
        AppPreferenceEntity::class,
        CleanupEntry::class,
    ],
    version = 5,
    autoMigrations = [androidx.room.AutoMigration(from = 2, to = 3), androidx.room.AutoMigration(from = 3, to = 4),
        androidx.room.AutoMigration(from = 4, to = 5, spec = CaptureMigration::class)],
    exportSchema = true,
)
abstract class MementoDatabase : RoomDatabase() {
    abstract fun cleanupJournal(): CleanupJournal
    abstract fun observedMediaDao(): ObservedMediaDao
    abstract fun deviceStateDao(): DeviceStateDao
    abstract fun syncOutboxDao(): SyncOutboxDao
    abstract fun inboxEventDao(): InboxEventDao
    abstract fun observationCheckpointDao(): ObservationCheckpointDao
    abstract fun appPreferenceDao(): AppPreferenceDao
    abstract fun transactionalDao(): TransactionalDao

    var owner = LibraryScope("offline", "local", java.util.UUID.randomUUID().toString())
        private set

    var storageName: String? = null
        private set

    companion object {
        const val DATABASE_NAME = "memento_android.db"
        private val databases = mutableMapOf<String, MementoDatabase>()

        // A v1 device record cannot establish account ownership of individual rows.
        fun hasQuarantinedLibrary(context: Context): Boolean = context.getDatabasePath(DATABASE_NAME).exists()

        @Synchronized
        fun getInstance(context: Context): MementoDatabase {
            val store = SecureCredentialStore(context)
            val (session, identity) = store.libraryIdentity()
            val scope = if (session == null) LibraryScope("offline", "local", identity.deviceId)
                else LibraryScope(session.userId, session.origin, identity.deviceId)
            val name = if (session == null) "offline_${identity.deviceId}.db"
                else storageFile(scope.scopeAccount, scope.scopeOrigin, scope.scopeDevice)
            return databases.getOrPut(name) {
                Room.databaseBuilder(context.applicationContext, MementoDatabase::class.java, name)
                    .addCallback(OwnerGuard(scope))
                    .build().also {
                        it.owner = scope
                        it.storageName = name
                    }
            }
        }
    }

    // One immutable scope per file. Reject a misplaced file before Room exposes any rows.
    private class OwnerGuard(private val scope: LibraryScope) : RoomDatabase.Callback() {
        override fun onOpen(db: androidx.sqlite.db.SupportSQLiteDatabase) {
            val columns = mapOf("scopeAccount" to scope.scopeAccount, "scopeOrigin" to scope.scopeOrigin,
                "scopeDevice" to scope.scopeDevice)
            fun mismatch(prefix: String) = columns.entries.joinToString(" OR ") { (column, value) ->
                "$prefix$column IS NOT ${android.database.DatabaseUtils.sqlEscapeString(value)}"
            }
            for (table in listOf("observed_media", "device_state", "sync_outbox", "inbox_events",
                "observation_checkpoints", "app_preferences", "cleanup_journal")) {
                db.query("SELECT 1 FROM $table WHERE ${mismatch("")} LIMIT 1").use {
                    check(!it.moveToFirst()) { "Library ownership mismatch. Access blocked." }
                }
                for (action in listOf("INSERT", "UPDATE")) {
                    db.execSQL("CREATE TRIGGER IF NOT EXISTS guard_${table}_$action BEFORE $action ON $table " +
                        "WHEN ${mismatch("NEW.")} BEGIN SELECT RAISE(ABORT, 'Library ownership mismatch'); END")
                }
            }
        }
    }
}

/** Legacy intake flags included the entire library. Preserve items and all decisions. */
class CaptureMigration : androidx.room.migration.AutoMigrationSpec {
    override fun onPostMigrate(db: androidx.sqlite.db.SupportSQLiteDatabase) {
        db.execSQL("UPDATE observed_media SET isNewlyDetected = 0 WHERE isNewlyDetected = 1")
    }
}
