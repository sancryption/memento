package com.memento.media

import android.content.Context
import android.database.ContentObserver
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Lifecycle-aware MediaStore ContentObserver with debounce.
 * Note: Android does NOT guarantee ContentObserver delivery when the app process is not running.
 * WorkManager periodic reconciliation and on-resume reconciliation complement this observer.
 */
class MediaContentChangeMonitor(
    private val context: Context,
    private val scope: CoroutineScope,
    private val debounceMs: Long = 1200L,
    private val onMediaChanged: () -> Unit,
) {
    private var observer: ContentObserver? = null
    private var debounceJob: Job? = null

    fun start() {
        if (observer != null) return
        val contentObserver = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean, uri: Uri?) {
                debounceJob?.cancel()
                debounceJob = scope.launch {
                    delay(debounceMs)
                    onMediaChanged()
                }
            }
        }
        try {
            context.contentResolver.registerContentObserver(
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                true,
                contentObserver,
            )
            context.contentResolver.registerContentObserver(
                MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                true,
                contentObserver,
            )
            observer = contentObserver
        } catch (_: Exception) {
            runCatching { context.contentResolver.unregisterContentObserver(contentObserver) }
            observer = null
        }
    }

    fun stop() {
        debounceJob?.cancel()
        debounceJob = null
        observer?.let {
            runCatching { context.contentResolver.unregisterContentObserver(it) }
        }
        observer = null
    }
}
