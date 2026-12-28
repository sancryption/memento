package com.memento.workers

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.memento.data.IncomingObservation
import com.memento.data.MediaRepository
import com.memento.data.VolumeCheckpointInput
import com.memento.data.db.MementoDatabase
import com.memento.media.MediaStoreObserver

/**
 * Best-effort WorkManager worker for incremental MediaStore reconciliation and due-item refresh.
 * - Android background execution is approximate; exact-second timing is NEVER promised.
 * - Performs metadata observation only; NEVER deletes, trashes, moves, or uploads media.
 */
class MediaReconciliationWorker(
    appContext: Context,
    workerParams: WorkerParameters,
) : CoroutineWorker(appContext, workerParams) {
    override suspend fun doWork(): Result {
        return try {
            val db = MementoDatabase.getInstance(applicationContext)
            db.cleanupJournal().recoverExpired(System.currentTimeMillis())
            val repository = MediaRepository(db)
            val observer = MediaStoreObserver(applicationContext)
            val prefs = repository.getPreferences()

            val forceFull = inputData.getBoolean(KEY_FORCE_FULL, true)
            val checkpoints = repository.getVolumeCheckpoints()
            val batch = observer.discover(volumeCheckpoints = checkpoints, forceFullReconciliation = forceFull)

            val grants = com.memento.media.SelectedMediaSource(applicationContext, checkNotNull(db.storageName)).scan()
            val incoming = (batch.results + grants).flatMap { volume ->
                volume.records.map { r ->
                    IncomingObservation(
                        itemId = r.itemId,
                        identityToken = r.identityToken,
                        contentUri = r.contentUri,
                        volumeName = r.volumeName,
                        mediaStoreId = r.mediaStoreId,
                        displayName = r.displayName,
                        mimeType = r.mimeType,
                        mediaType = r.mediaType,
                        byteSize = r.byteSize,
                        widthPx = r.widthPx,
                        heightPx = r.heightPx,
                        durationMs = r.durationMs,
                        relativePath = r.relativePath,
                        dateAddedEpochMs = r.dateAddedEpochMs,
                        dateModifiedEpochMs = r.dateModifiedEpochMs,
                        generationModified = r.generationModified,
                    )
                }
            }

            val cpInputs = batch.results.map { volume ->
                VolumeCheckpointInput(
                    volumeName = volume.volumeName,
                    lastGenerationModified = volume.highestGenerationModified,
                    lastDateModifiedSeconds = volume.highestDateModifiedSeconds,
                    permissionAccessLevel = batch.permissionSnapshot.accessLevel,
                    volumeAvailable = volume.available,
                    lastErrorCode = volume.errorCode,
                )
            }

            repository.applyReconciliation(
                observations = incoming,
                checkpoints = cpInputs,
                activeIdentityTokens = batch.activeIdentityTokens,
                defaultTimezone = prefs.decisionTimezone,
            )
            for (grant in grants) {
                repository.checkGrant(grant.volumeName, grant.records.map { it.identityToken }.toSet(), grant.errorCode)
            }
            // Eligibility refresh only — NEVER deletes or trashes files
            repository.refreshDueItems()
            when {
                batch.results.any { !it.available } -> Result.retry()
                grants.any { !it.available } -> Result.failure()
                else -> Result.success()
            }
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            Result.retry()
        }
    }

    companion object {
        const val KEY_FORCE_FULL = "force_full_reconciliation"
        const val PERIODIC_WORK_NAME = "memento_periodic_media_reconciliation"
        const val ONE_SHOT_WORK_NAME = "memento_oneshot_media_reconciliation"
    }
}
