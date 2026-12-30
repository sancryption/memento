package com.memento.workers

import android.content.Context
import androidx.work.CoroutineWorker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.work.WorkerParameters
import com.memento.media.MediaPermissionInspector

/** A content trigger is one-shot. Re-arm separately from the potentially long full scan. */
class CaptureTriggerWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val access = MediaPermissionInspector.inspect(applicationContext)
        if (!access.hasImages || !access.hasVideos) return@withContext Result.success()
        (applicationContext as? CaptureListener)?.onCaptureStage(CaptureListener.Stage.CONTENT_TRIGGER)
        try {
            if (!captureChanges(applicationContext)) {
                ReconciliationScheduler.triggerImmediateReconciliation(applicationContext, forceFull = true, keepExisting = true)
                    .result.get()
            }
            ReconciliationScheduler.renewCaptureWatch(applicationContext).result.get()
            Result.success()
        } catch (_: java.util.concurrent.ExecutionException) {
            Result.retry()
        }
    }
}
