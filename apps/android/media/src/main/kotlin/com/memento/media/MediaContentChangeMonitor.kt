package com.memento.media

import android.content.Context
import android.database.ContentObserver
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
/**
 * Report the leading edge immediately. The application conflates signals during scans.
 * Note: Android does NOT guarantee ContentObserver delivery when the app process is not running.
 * WorkManager periodic reconciliation and on-resume reconciliation complement this observer.
 */
class MediaContentChangeMonitor(
    private val context: Context,
    private val onMediaChanged: () -> Unit,
) {
    private var observer: ContentObserver? = null

    fun start() {
        if (observer != null) return
        val contentObserver = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean, uri: Uri?) {
                onMediaChanged()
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
        observer?.let {
            runCatching { context.contentResolver.unregisterContentObserver(it) }
        }
        observer = null
    }
}
