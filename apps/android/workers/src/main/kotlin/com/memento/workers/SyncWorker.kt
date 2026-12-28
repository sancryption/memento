package com.memento.workers

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.memento.core.SecureCredentialStore
import com.memento.data.MediaRepository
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

            val summary = coordinator.runSync(prefs.backendBaseUrl)
            if (summary.succeeded) {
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
