package com.memento.app

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import com.memento.domain.MediaItem
import java.security.MessageDigest

internal class CaptureNotifications(private val context: Context) {
    private val manager = context.getSystemService(NotificationManager::class.java)
    private val preferences = context.getSharedPreferences("capture_alerts", Context.MODE_PRIVATE)

    fun cancel() {
        runCatching { manager.cancel(ID) }
    }

    // Remember only a digest so periodic scans do not revive a dismissed alert.
    fun update(library: String, queue: List<MediaItem>, visible: Boolean, retry: Boolean = false, floating: Boolean = false) {
        val digest = MessageDigest.getInstance("SHA-256")
        digest.update(library.toByteArray())
        queue.forEach { digest.update(it.id.toByteArray()) }
        val signature = android.util.Base64.encodeToString(digest.digest(), android.util.Base64.NO_WRAP)
        if (visible || floating || queue.isEmpty()) {
            traceCapture(when {
                visible -> "alert.foreground"
                floating -> "alert.floating"
                else -> "alert.empty"
            })
            cancel()
        } else {
            if (!retry && preferences.getString("last", null) == signature) return traceCapture("alert.duplicate")
            if (context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) !=
                PackageManager.PERMISSION_GRANTED
            ) return traceCapture("alert.permission_denied")
            try {
                if (!manager.areNotificationsEnabled()) return traceCapture("alert.disabled")
                manager.createNotificationChannel(
                    NotificationChannel(CHANNEL, "Capture review", NotificationManager.IMPORTANCE_HIGH),
                )
                val importance = manager.getNotificationChannel(CHANNEL)?.importance
                    ?: return traceCapture("channel.missing")
                traceCapture("channel.importance=$importance")
                if (importance == NotificationManager.IMPORTANCE_NONE) return
                val review = PendingIntent.getActivity(
                    context, ID, Intent(context, MainActivity::class.java)
                        .setAction(REVIEW)
                        .putExtra("capture", queue.singleOrNull()?.id)
                        .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                )
                val multiple = queue.size > 1
                val title = if (multiple) "${queue.size} new captures - Review"
                    else "New capture - Set expiration"
                traceCapture("alert.build count=${queue.size}")
                val notification = Notification.Builder(context, CHANNEL)
                    .setSmallIcon(android.R.drawable.ic_menu_gallery)
                    .setContentTitle(title)
                    .setContentText(if (multiple) "Choose how long to keep each, oldest first." else "How long should you keep this?")
                    .setVisibility(Notification.VISIBILITY_PRIVATE)
                    .setContentIntent(review)
                    .addAction(Notification.Action.Builder(null, "Set expiration", review).build())
                    .setOnlyAlertOnce(false)
                    .setAutoCancel(true)
                    .build()
                manager.notify(ID, notification)
                traceCapture("alert.submitted")
            } catch (_: RuntimeException) {
                // Notification service or permission changes must never fail reconciliation.
                return traceCapture("alert.error")
            }
        }
        preferences.edit().putString("last", signature).apply()
    }

    companion object {
        const val REVIEW = "com.memento.app.REVIEW_CAPTURES"
        const val ID = 1401
        const val CHANNEL = "capture_review"
    }
}
