package com.memento.app

import android.app.Application
import com.memento.data.db.MementoDatabase
import com.memento.domain.MediaItem
import com.memento.media.MediaContentChangeMonitor
import com.memento.media.MediaPermissionInspector
import com.memento.workers.CaptureListener
import com.memento.workers.ReconciliationScheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

class MementoApplication : Application(), CaptureListener {
    private val alerts by lazy { CaptureNotifications(this) }
    private val backgroundMonitor by lazy {
        MediaContentChangeMonitor(this, CoroutineScope(SupervisorJob() + Dispatchers.Main)) {
            ReconciliationScheduler.triggerImmediateReconciliation(this, forceFull = true)
        }
    }
    private var visible = false

    @Synchronized
    fun setVisible(value: Boolean) {
        visible = value
        if (value) {
            backgroundMonitor.stop()
            alerts.cancel()
        } else {
            val access = MediaPermissionInspector.inspect(this)
            if (access.hasImages && access.hasVideos) backgroundMonitor.start()
        }
    }

    @Synchronized
    override fun onReconciled(library: String, queue: List<MediaItem>) {
        if (library == MementoDatabase.getInstance(this).storageName) {
            alerts.update(library, queue, visible)
        }
    }
}
