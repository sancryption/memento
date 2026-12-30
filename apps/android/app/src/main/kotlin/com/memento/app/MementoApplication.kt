package com.memento.app

import android.app.ActivityManager
import android.app.Application
import android.app.ApplicationStartInfo
import android.os.Build
import com.memento.data.db.MementoDatabase
import com.memento.data.MediaRepository
import com.memento.core.SecureCredentialStore
import com.memento.domain.MediaItem
import com.memento.media.MediaContentChangeMonitor
import com.memento.media.MediaPermissionInspector
import com.memento.workers.CaptureListener
import com.memento.workers.ReconciliationScheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import com.memento.workers.captureChanges

internal fun traceCapture(stage: String) {
    if (BuildConfig.DEBUG) android.util.Log.i("MementoCapture", "$stage elapsedMs=${android.os.SystemClock.elapsedRealtime()}")
}

class MementoApplication : Application(), CaptureListener {
    private var floatingLibrary: String? = null
    // Main-thread generation prevents a pre-commit Room read from repainting a decided capture.
    @Volatile private var floatingDecisionEpoch = 0L
    private val floating by lazy { FloatingCapturePrompt(this, saveDecision = { item, preset, custom, zone ->
        val db = MementoDatabase.getInstance(this)
        val decisions = FloatingCaptureDecisions(db) {
            val access = MediaPermissionInspector.inspect(this)
            db.storageName == floatingLibrary && db === MementoDatabase.getInstance(this) &&
                foregroundRefresh == null && access.hasImages && access.hasVideos &&
                getSharedPreferences(FLOATING_PREFS, 0).getBoolean("enabled", false) && overlayAllowed() &&
                !getSystemService(android.app.KeyguardManager::class.java).isKeyguardLocked &&
                getSystemService(android.os.PowerManager::class.java).isInteractive
        }
        floatingDecisionEpoch++
        val outcome = try { decisions.save(item, preset, custom, zone) }
            finally { floatingDecisionEpoch++ }
        // Notification and sync work cannot delay or invalidate the committed UI result.
        if (outcome.isSuccess) scope.launch {
            if (db !== MementoDatabase.getInstance(this@MementoApplication) || db.storageName != floatingLibrary) return@launch
            runCatching {
                if (SecureCredentialStore(this@MementoApplication).isDeviceRegistered()) {
                    ReconciliationScheduler.triggerImmediateSync(this@MementoApplication)
                }
            }
            val pending = MediaRepository(db).pendingCaptures()
            if (db === MementoDatabase.getInstance(this@MementoApplication) && db.storageName == floatingLibrary) {
                alerts.update(checkNotNull(db.storageName), pending, foregroundRefresh != null, retry = true)
            }
        }
        outcome
    }) }
    private val alerts by lazy { CaptureNotifications(this) }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val changes = Channel<Unit>(Channel.CONFLATED)
    @Volatile private var foregroundRefresh: ((String?) -> Unit)? = null
    private val monitor by lazy {
        MediaContentChangeMonitor(this) {
            traceCapture(if (foregroundRefresh == null) "observer.background" else "observer.foreground")
            changes.trySend(Unit)
        }
    }

    override fun onCreate() {
        super.onCreate()
        scope.launch {
            for (signal in changes) {
                val access = MediaPermissionInspector.inspect(this@MementoApplication)
                if (!access.hasImages || !access.hasVideos) continue
                if (!captureChanges(this@MementoApplication)) {
                    traceCapture("scan.recovery")
                    ReconciliationScheduler.triggerImmediateReconciliation(
                        this@MementoApplication, forceFull = true, keepExisting = true,
                    )
                }
            }
        }
        val access = MediaPermissionInspector.inspect(this)
        if (access.hasImages && access.hasVideos) {
            monitor.start()
            ReconciliationScheduler.watchCaptures(this)
            if (startedForJob()) {
                traceCapture("worker.cold_start")
                changes.trySend(Unit)
            }
        }
    }

    // WorkManager may reschedule a content job during process initialization,
    // losing the edge before doWork. On vivo the current JOB record has pid 0.
    // The start reason is only a hint to recheck permitted metadata.
    private fun startedForJob(): Boolean {
        if (Build.VERSION.SDK_INT < 35) return false
        return runCatching {
            getSystemService(ActivityManager::class.java).getHistoricalProcessStartReasons(1)
                .firstOrNull()?.reason == ApplicationStartInfo.START_REASON_JOB
        }.getOrDefault(false)
    }

    @Synchronized
    fun attach(refresh: (String?) -> Unit) {
        foregroundRefresh = refresh
        monitor.start()
        changes.trySend(Unit)
        floating.dismiss()
        alerts.cancel()
    }

    @Synchronized
    fun detach(refresh: (String?) -> Unit) {
        if (foregroundRefresh !== refresh) return
        foregroundRefresh = null
        val access = MediaPermissionInspector.inspect(this)
        if (access.hasImages && access.hasVideos) {
            ReconciliationScheduler.watchCaptures(this)
        } else {
            monitor.stop()
            ReconciliationScheduler.stopWatchingCaptures(this)
        }
    }

    override fun onCaptureStage(stage: CaptureListener.Stage) {
        traceCapture("worker.${stage.name}")
    }

    @Synchronized
    override fun onReconciled(library: String, queue: List<MediaItem>, fresh: Set<String>) {
        val arrivalEpoch = floatingDecisionEpoch
        traceCapture(if (queue.isEmpty()) "room.empty" else "room.pending")
        scope.launch {
            val db = MementoDatabase.getInstance(this@MementoApplication)
            if (library != db.storageName) return@launch
            val repository = MediaRepository(db)
            // A queued reconciliation callback can predate an inline decision. Read Room again.
            val timezone = repository.getPreferences().decisionTimezone
            var epoch: Long
            var current: List<MediaItem>
            do {
                epoch = floatingDecisionEpoch
                current = repository.pendingCaptures()
            } while (epoch != floatingDecisionEpoch)
            if (db !== MementoDatabase.getInstance(this@MementoApplication)) return@launch
            if (floatingLibrary != library) floating.dismiss()
            floatingLibrary = library
            val refresh = foregroundRefresh
            // A pre-commit arrival must not reopen the card for the remaining queue.
            val arrivals = if (arrivalEpoch == epoch) fresh else emptySet()
            val shown = refresh == null && floating.present(current, arrivals, timezone) {
                scope.launch {
                    val pending = repository.pendingCaptures()
                    if (foregroundRefresh == null && db === MementoDatabase.getInstance(this@MementoApplication)) {
                        alerts.update(library, pending, false, retry = true)
                    }
                }
            }
            alerts.update(library, current, refresh != null, floating = shown)
            if (refresh != null && current.isNotEmpty()) scope.launch {
                val trigger = arrivals.singleOrNull()?.takeIf { id -> current.any { it.id == id } }
                if (foregroundRefresh === refresh) refresh(trigger)
            }
        }
    }
}
