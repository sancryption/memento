package com.memento.workers

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.memento.core.SecureCredentialStore
import com.memento.data.MediaRepository
import com.memento.data.CleanupRecovery
import com.memento.data.db.LocalCheck
import com.memento.data.MementoBackendClient
import com.memento.data.SyncCoordinator
import com.memento.data.db.MementoDatabase

/**
 * Best-effort WorkManager sync worker for draining pending metadata outbox events
 * and pulling lifecycle transitions when network connectivity is available.
 */
class SyncWorker(
    appContext: Context,
    workerParams: WorkerParameters,
) : CoroutineWorker(appContext, workerParams) {
    override suspend fun doWork(): Result {
        return try {
            val db = MementoDatabase.getInstance(applicationContext)
            val repository = MediaRepository(db)
            val credentials = SecureCredentialStore(applicationContext)
            val client = MementoBackendClient(credentials)
            val coordinator = SyncCoordinator(db, credentials, client)
            val prefs = repository.getPreferences()

            val provider = com.memento.media.MediaStorePreflight(applicationContext)
            val retryReceipt = if (db.owner.scopeOrigin == prefs.backendBaseUrl.trimEnd('/')) {
                CleanupRecovery(db.cleanupJournal(), db.owner, client::lookupReview, { row ->
                    val (session, device) = credentials.libraryIdentity()
                    check(session?.userId == row.owner.scopeAccount && session.origin == row.owner.scopeOrigin &&
                        device.deviceId == row.owner.scopeDevice)
                    val item = repository.cleanupSnapshot(row.itemId)
                    when {
                        item == null -> LocalCheck.UNAVAILABLE
                        item.identityToken != row.identityToken -> LocalCheck.IDENTITY_CHANGED
                        item.lifecycleVersion !in setOf(row.reviewedVersion, row.frozenVersion) ||
                            item.observationVersion != row.observationVersion -> LocalCheck.VERSION_CHANGED
                        else -> when (provider.inspect(item)?.trashed) {
                            true -> LocalCheck.TRASHED
                            false -> LocalCheck.PRESENT
                            null -> LocalCheck.UNAVAILABLE
                        }
                    }
                }, client::uploadReceipt).run(System.currentTimeMillis())
            } else false
            val summary = coordinator.runSync(prefs.backendBaseUrl)
            if (summary.succeeded && retryReceipt) Result.retry() else if (summary.succeeded) {
                Result.success()
            } else {
                if (credentials.loadAuthTokens() == null || !credentials.isDeviceRegistered() ||
                    !summary.retryable
                ) Result.failure() else Result.retry()
            }
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            Result.retry()
        }
    }

    companion object {
        const val PERIODIC_WORK_NAME = "memento_periodic_sync"
        const val ONE_SHOT_WORK_NAME = "memento_oneshot_sync"
    }
}
