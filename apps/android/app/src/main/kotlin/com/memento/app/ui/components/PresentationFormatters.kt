package com.memento.app.ui.components

import com.memento.domain.ExpirationResolver
import com.memento.domain.ExpirationStatus
import com.memento.domain.LifecycleState
import com.memento.domain.MediaItem
import com.memento.domain.ObservationAvailability
import com.memento.domain.SyncStatus
import com.memento.domain.captureLabel
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

enum class StatusVisualKind {
    EXPIRING_DOT,
    REVIEW_WARNING_ICON,
    ACTIVE_DOT,
    NEUTRAL_DOT,
    LOCK_ICON,
    PLAIN_TEXT,
    DANGER_ICON,
}

data class StatusPresentation(
    val label: String,
    val kind: StatusVisualKind,
)

object PresentationFormatters {
    private val shortDateFormatter = DateTimeFormatter.ofPattern("MMM d", Locale.US)
    private val dayMonthFormatter = DateTimeFormatter.ofPattern("d MMMM", Locale.US)
    private val weekdayShortDateFormatter = DateTimeFormatter.ofPattern("EEE · MMM d", Locale.US)
    private val dateTimeFormatter = DateTimeFormatter.ofPattern("MMM d, yyyy · HH:mm", Locale.US)
    private val utcFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm 'UTC'", Locale.US)

    fun captureDetails(item: MediaItem): String = buildString {
        append(item.captureLabel())
        append(" · ").append(formatBytes(item.byteSize))
        if (item.dateAddedEpochMs > 0) {
            append("\n").append(formatLocalInstant(item.dateAddedEpochMs, ZoneId.systemDefault().id))
        }
    }

    fun availability(item: MediaItem): String = when (item.availability) {
        ObservationAvailability.AVAILABLE -> "Available on this device"
        ObservationAvailability.MISSING -> "Missing on device"
        ObservationAvailability.PERMISSION_REQUIRED -> "Permission required"
        ObservationAvailability.PENDING -> "Checking availability"
        ObservationAvailability.EXCLUDED -> "Excluded"
        ObservationAvailability.UNAVAILABLE -> "Currently unavailable"
    }

    fun formatBytes(bytes: Long?): String {
        if (bytes == null || bytes < 0L) return "Size unknown"
        if (bytes < 1024L) return "$bytes B"
        val kb = bytes / 1024.0
        if (kb < 1024.0) return String.format(Locale.US, "%.0f KB", kb)
        val mb = kb / 1024.0
        if (mb < 1024.0) return String.format(Locale.US, "%.1f MB", mb)
        val gb = mb / 1024.0
        return String.format(Locale.US, "%.2f GB", gb)
    }

    fun formatDuration(durationMs: Long?): String {
        if (durationMs == null || durationMs <= 0L) return ""
        val totalSeconds = durationMs / 1000L
        val minutes = totalSeconds / 60L
        val seconds = totalSeconds % 60L
        return String.format(Locale.US, "%d:%02d", minutes, seconds)
    }

    fun formatDayKicker(date: LocalDate, today: LocalDate): String = when (date) {
        today -> "Today"
        today.plusDays(1) -> "Tomorrow"
        else -> weekdayShortDateFormatter.format(date)
    }

    fun formatTimelineDateHeading(date: LocalDate, today: LocalDate): String = when (date) {
        today -> "Today"
        today.plusDays(1) -> "Tomorrow"
        else -> dayMonthFormatter.format(date)
    }

    fun formatLocalInstant(epochMs: Long, timezoneId: String): String {
        val zone = ExpirationResolver.parseZoneId(timezoneId) ?: ZoneId.systemDefault()
        return dateTimeFormatter.format(Instant.ofEpochMilli(epochMs).atZone(zone))
    }

    fun formatUtcInstant(epochMs: Long): String =
        utcFormatter.format(Instant.ofEpochMilli(epochMs).atZone(ZoneId.of("UTC")))

    fun formatShortExpiry(item: MediaItem, now: Instant): String {
        if (item.availability == ObservationAvailability.MISSING) return "Missing on device"
        if (item.availability == ObservationAvailability.PERMISSION_REQUIRED) return "Permission required"
        if (item.keepForever || item.lifecycleState == LifecycleState.KEPT_FOREVER) return "Kept forever"
        val status = ExpirationResolver.computeExpirationStatus(item, now)
        if (item.syncStatus == SyncStatus.CONFLICT) return "Conflict needs review"
        if (status == ExpirationStatus.ELIGIBLE_FOR_CLEANUP) return "Review required"
        val expires = item.expiresAtInstant ?: return "Not scheduled"
        val zone = ZoneId.systemDefault()
        val expDate = expires.atZone(zone).toLocalDate()
        val today = now.atZone(zone).toLocalDate()
        return when {
            expDate == today -> "Today · ${expires.atZone(zone).toLocalTime().withSecond(0).withNano(0)}"
            expDate == today.plusDays(1) -> "Tomorrow"
            else -> shortDateFormatter.format(expires.atZone(zone))
        }
    }

    fun itemStatus(item: MediaItem, now: Instant): StatusPresentation {
        if (item.availability == ObservationAvailability.PERMISSION_REQUIRED) {
            return StatusPresentation("Permission required", StatusVisualKind.LOCK_ICON)
        }
        if (item.availability == ObservationAvailability.MISSING) {
            return StatusPresentation("Missing on device", StatusVisualKind.NEUTRAL_DOT)
        }
        if (item.keepForever || item.lifecycleState == LifecycleState.KEPT_FOREVER) {
            return StatusPresentation("Kept forever", StatusVisualKind.PLAIN_TEXT)
        }
        if (item.syncStatus == SyncStatus.CONFLICT) {
            return StatusPresentation("Conflict needs review", StatusVisualKind.REVIEW_WARNING_ICON)
        }
        if (item.isNewlyDetected) return StatusPresentation("Needs a decision", StatusVisualKind.NEUTRAL_DOT)
        return when (ExpirationResolver.computeExpirationStatus(item, now)) {
            ExpirationStatus.ELIGIBLE_FOR_CLEANUP ->
                StatusPresentation("Review required", StatusVisualKind.REVIEW_WARNING_ICON)
            ExpirationStatus.EXPIRING_SOON ->
                StatusPresentation(formatShortExpiry(item, now), StatusVisualKind.EXPIRING_DOT)
            null -> when (item.lifecycleState) {
                LifecycleState.FAILED -> StatusPresentation("Failed", StatusVisualKind.DANGER_ICON)
                LifecycleState.RESTORED -> StatusPresentation("Restored", StatusVisualKind.ACTIVE_DOT)
                LifecycleState.ACTIVE -> StatusPresentation(formatShortExpiry(item, now), StatusVisualKind.NEUTRAL_DOT)
                LifecycleState.AWAITING_PLATFORM_APPROVAL -> StatusPresentation("Permission required", StatusVisualKind.LOCK_ICON)
                LifecycleState.TRASHED -> StatusPresentation("In trash", StatusVisualKind.PLAIN_TEXT)
                LifecycleState.MISSING -> StatusPresentation("Missing on device", StatusVisualKind.NEUTRAL_DOT)
                LifecycleState.DEVICE_REVOKED -> StatusPresentation("Device revoked", StatusVisualKind.DANGER_ICON)
                else -> StatusPresentation("Not scheduled", StatusVisualKind.PLAIN_TEXT)
            }
        }
    }

    fun lifecycleLabel(item: MediaItem, now: Instant): String = itemStatus(item, now).label

    fun syncStatusLabel(status: SyncStatus): String = when (status) {
        SyncStatus.LOCAL_ONLY -> "On device"
        SyncStatus.PENDING_SYNC -> "Waiting for sync"
        SyncStatus.SYNCED -> "Synced"
        SyncStatus.CONFLICT -> "Conflict needs review"
        SyncStatus.FAILED -> "Sync failed"
    }
}
