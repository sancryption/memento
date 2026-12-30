package com.memento.workers

import android.content.Context
import android.provider.MediaStore
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import java.util.concurrent.TimeUnit

/**
 * Schedules best-effort periodic and on-demand WorkManager reconciliation and sync jobs.
 * Never promises exact-second execution timing.
 */
object ReconciliationScheduler {
    private const val CAPTURE_WATCH = "memento_capture_watch"

    // The OS owns this subscription even while the application's looper is suspended.
    internal fun captureWatchRequest() = OneTimeWorkRequestBuilder<CaptureTriggerWorker>()
        .setConstraints(
            Constraints.Builder()
                .addContentUriTrigger(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, true)
                .addContentUriTrigger(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, true)
                .setTriggerContentUpdateDelay(500, TimeUnit.MILLISECONDS)
                .setTriggerContentMaxDelay(1, TimeUnit.SECONDS)
                .build(),
        ).build()

    fun watchCaptures(context: Context) = WorkManager.getInstance(context)
        .enqueueUniqueWork(CAPTURE_WATCH, ExistingWorkPolicy.KEEP, captureWatchRequest())

    internal fun renewCaptureWatch(context: Context) = WorkManager.getInstance(context)
        .enqueueUniqueWork(CAPTURE_WATCH, ExistingWorkPolicy.APPEND_OR_REPLACE, captureWatchRequest())

    fun stopWatchingCaptures(context: Context) = WorkManager.getInstance(context)
        .cancelUniqueWork(CAPTURE_WATCH)

    fun schedulePeriodic(context: Context) {
        val workManager = WorkManager.getInstance(context)

        val reconcileRequest = PeriodicWorkRequestBuilder<MediaReconciliationWorker>(
            repeatInterval = 1,
            repeatIntervalTimeUnit = TimeUnit.HOURS,
        )
            .setConstraints(Constraints.Builder().setRequiresBatteryNotLow(true).build())
            .build()

        workManager.enqueueUniquePeriodicWork(
            MediaReconciliationWorker.PERIODIC_WORK_NAME,
            ExistingPeriodicWorkPolicy.KEEP,
            reconcileRequest,
        )

        val syncRequest = PeriodicWorkRequestBuilder<SyncWorker>(
            repeatInterval = 1,
            repeatIntervalTimeUnit = TimeUnit.HOURS,
        )
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .setRequiresBatteryNotLow(true)
                    .build(),
            )
            .build()

        workManager.enqueueUniquePeriodicWork(
            SyncWorker.PERIODIC_WORK_NAME,
            ExistingPeriodicWorkPolicy.KEEP,
            syncRequest,
        )
    }

    fun triggerImmediateReconciliation(
        context: Context,
        forceFull: Boolean = false,
        keepExisting: Boolean = false,
    ): androidx.work.Operation {
        val request = OneTimeWorkRequestBuilder<MediaReconciliationWorker>()
            .setInputData(workDataOf(MediaReconciliationWorker.KEY_FORCE_FULL to forceFull))
            .build()
        return WorkManager.getInstance(context).enqueueUniqueWork(
            MediaReconciliationWorker.ONE_SHOT_WORK_NAME,
            if (keepExisting) ExistingWorkPolicy.KEEP else ExistingWorkPolicy.REPLACE,
            request,
        )
    }

    fun triggerImmediateSync(context: Context): java.util.UUID {
        val request = OneTimeWorkRequestBuilder<SyncWorker>()
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(
            SyncWorker.ONE_SHOT_WORK_NAME,
            ExistingWorkPolicy.APPEND_OR_REPLACE,
            request,
        )
        return request.id
    }
}
