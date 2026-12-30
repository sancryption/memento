package com.memento.workers

import android.content.Context
import kotlinx.coroutines.sync.withLock
import com.memento.domain.MediaItem
import androidx.work.ListenableWorker.Result as WorkResult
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
        val listener = applicationContext as? CaptureListener
        listener?.onCaptureStage(CaptureListener.Stage.START)
        return try {
            val db = MementoDatabase.getInstance(applicationContext)
            db.cleanupJournal().recoverExpired(System.currentTimeMillis())
            reconcile(applicationContext, db, inputData.getBoolean(KEY_FORCE_FULL, true), false)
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

interface CaptureListener {
    enum class Stage { CONTENT_TRIGGER, START, DETECTED, INSERTED }
    fun onCaptureStage(stage: Stage) {}
    fun onReconciled(library: String, queue: List<MediaItem>, fresh: Set<String>)
}

private val captureMutex = kotlinx.coroutines.sync.Mutex()

/** Process observer and OS job can race. Read checkpoints only after acquiring the lock. */
suspend fun captureChanges(context: Context): Boolean = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
    captureMutex.withLock {
        try {
            val db = MementoDatabase.getInstance(context)
            reconcile(context, db, forceFull = false, captureOnly = true) == WorkResult.success()
        } catch (cancelled: kotlinx.coroutines.CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            false
        }
    }
}

private suspend fun reconcile(
    applicationContext: Context,
    db: MementoDatabase,
    forceFull: Boolean,
    captureOnly: Boolean,
): WorkResult {
    val listener = applicationContext as? CaptureListener
    val repository = MediaRepository(db)
    val observer = MediaStoreObserver(applicationContext)
    val prefs = repository.getPreferences()

    val checkpoints = repository.scanCheckpoints()
    val batch = observer.discover(
        volumeCheckpoints = checkpoints.mapValues { it.value.lastGenerationModified to it.value.lastDateModifiedSeconds },
        versions = checkpoints.mapValues { it.value.providerVersion },
        forceFullReconciliation = forceFull,
    )

    if (captureOnly && (!batch.permissionSnapshot.hasImages || !batch.permissionSnapshot.hasVideos ||
            batch.results.isEmpty() || batch.results.any { !it.available })) return WorkResult.retry()
    if (batch.results.any { it.records.isNotEmpty() }) listener?.onCaptureStage(CaptureListener.Stage.DETECTED)
    val grants = if (captureOnly) emptyList() else com.memento.media.SelectedMediaSource(applicationContext, checkNotNull(db.storageName)).scan()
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
                generationAdded = r.generationAdded,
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
            providerVersion = volume.providerVersion,
            lastErrorCode = volume.errorCode,
        )
    }

    val unchanged = captureOnly && incoming.isEmpty() && cpInputs.all { volume ->
        val previous = checkpoints[volume.volumeName]
        previous != null && previous.providerVersion == volume.providerVersion &&
            previous.lastGenerationModified == volume.lastGenerationModified
    }
    val summary = if (unchanged) null else repository.applyReconciliation(
        expectedCheckpoints = checkpoints,
        observations = incoming,
        checkpoints = cpInputs,
        activeIdentityTokens = batch.activeIdentityTokens,
        defaultTimezone = prefs.decisionTimezone,
    )
    if (summary != null && summary.insertedCount > 0) listener?.onCaptureStage(CaptureListener.Stage.INSERTED)
    for (grant in grants) {
        repository.checkGrant(grant.volumeName, grant.records.map { it.identityToken }.toSet(), grant.errorCode)
    }
    if (captureOnly || batch.activeIdentityTokens != null && batch.results.isNotEmpty()) {
        listener?.onReconciled(
            checkNotNull(db.storageName), repository.pendingCaptures(), summary?.freshCaptureIds.orEmpty(),
        )
    }
    if (!captureOnly) repository.refreshDueItems()
    return when {
        batch.results.any { !it.available } -> WorkResult.retry()
        grants.any { !it.available } -> WorkResult.failure()
        else -> WorkResult.success()
    }
}
