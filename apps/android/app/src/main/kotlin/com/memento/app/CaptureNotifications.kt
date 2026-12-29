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
import com.memento.domain.captureLabel
import java.security.MessageDigest

internal class CaptureNotifications(private val context: Context) {
    private val manager = context.getSystemService(NotificationManager::class.java)
    private val preferences = context.getSharedPreferences("capture_alerts", Context.MODE_PRIVATE)

    fun cancel() {
        runCatching { manager.cancel(ID) }
    }

    // Remember only a digest so periodic scans do not revive a dismissed alert.
    fun update(library: String, queue: List<MediaItem>, visible: Boolean) {
        val digest = MessageDigest.getInstance("SHA-256")
        digest.update(library.toByteArray())
        queue.forEach { digest.update(it.id.toByteArray()) }
        val signature = android.util.Base64.encodeToString(digest.digest(), android.util.Base64.NO_WRAP)
        if (visible || queue.isEmpty()) {
            cancel()
        } else {
            if (preferences.getString("last", null) == signature) return
            if (context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) !=
                PackageManager.PERMISSION_GRANTED
            ) return
            try {
                if (!manager.areNotificationsEnabled()) return
                manager.createNotificationChannel(
                    NotificationChannel(CHANNEL, "Capture review", NotificationManager.IMPORTANCE_HIGH),
                )
                val review = PendingIntent.getActivity(
                    context, ID, Intent(context, MainActivity::class.java)
                        .setAction(REVIEW)
                        .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
                    PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
                )
                val title = if (queue.size > 1) "${queue.size} items pending review"
                    else "New ${queue.first().captureLabel().lowercase()} detected"
                val notification = Notification.Builder(context, CHANNEL)
                    .setSmallIcon(android.R.drawable.ic_menu_gallery)
                    .setContentTitle(title)
                    .setContentText(if (queue.size > 1) "Choose how long to keep them" else "Choose how long to keep it")
                    .setVisibility(Notification.VISIBILITY_PRIVATE)
                    .setContentIntent(review)
                    .addAction(Notification.Action.Builder(null, "Review", review).build())
                    .setOnlyAlertOnce(true)
                    .setAutoCancel(true)
                    .build()
                manager.notify(ID, notification)
            } catch (_: RuntimeException) {
                // Notification service or permission changes must never fail reconciliation.
                return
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
