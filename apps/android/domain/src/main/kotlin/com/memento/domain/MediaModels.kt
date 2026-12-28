package com.memento.domain

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

enum class MediaType {
    IMAGE,
    VIDEO,
    DOCUMENT,
    OTHER,
}

enum class ObservationAvailability {
    AVAILABLE,
    MISSING,
    PERMISSION_REQUIRED,
    UNAVAILABLE,
    EXCLUDED,
    PENDING,
}

/**
 * Android API 33/34+ media access scope, represented explicitly without claiming broader access.
 */
enum class PermissionAccessLevel {
    FULL_ACCESS,
    SELECTED_MEDIA_ONLY,
    DENIED,
    TEMPORARILY_UNAVAILABLE,
}

enum class ExpirationPreset(val wireName: String, val label: String) {
    ONE_HOUR("1_HOUR", "1 hour"),
    THREE_HOURS("3_HOURS", "3 hours"),
    TONIGHT("TONIGHT", "Tonight"),
    TOMORROW("TOMORROW", "Tomorrow"),
    SEVEN_DAYS("7_DAYS", "7 days"),
    THIRTY_DAYS("30_DAYS", "30 days"),
    CUSTOM("CUSTOM", "Custom"),
}

enum class ExpirationStatus {
    EXPIRING_SOON,
    ELIGIBLE_FOR_CLEANUP,
}

enum class SyncStatus {
    LOCAL_ONLY,
    PENDING_SYNC,
    SYNCED,
    CONFLICT,
    FAILED,
}

enum class LibraryCollectionFilter(val label: String) {
    ALL("All"),
    REVIEW_QUEUE("Review Queue"),
    EXPIRING_SOON("Expiring Soon"),
    TEMPORARY("Temporary"),
    KEPT_FOREVER("Kept Forever"),
}

enum class LibrarySortMode(val label: String) {
    NEWEST_FIRST("Newest"),
    EXPIRING_FIRST("Expiring soon"),
    LARGEST_FIRST("Largest"),
    NAME_ASC("Name"),
}

/**
 * Mutually exclusive primary preview states for the media preview surface.
 * Prevents overlapping or contradictory messages.
 */
sealed interface PreviewState {
    data object None : PreviewState
    data class Loading(val itemId: String) : PreviewState
    data class Available(val item: MediaItem) : PreviewState
    data class PrivacyHidden(val item: MediaItem) : PreviewState
    data class Unsupported(val item: MediaItem, val reason: String) : PreviewState
    data class Missing(val item: MediaItem) : PreviewState
    data class PermissionDenied(val item: MediaItem?) : PreviewState
    data class Failed(val item: MediaItem, val message: String) : PreviewState
}

data class MediaItem(
    val id: String,
    val identityToken: String,
    val contentUri: String,
    val volumeName: String,
    val mediaStoreId: Long,
    val displayName: String,
    val mimeType: String,
    val mediaType: MediaType,
    val byteSize: Long?,
    val widthPx: Int?,
    val heightPx: Int?,
    val durationMs: Long?,
    val relativePath: String?,
    val dateAddedEpochMs: Long,
    val dateModifiedEpochMs: Long,
    val generationModified: Long?,
    val lifecycleState: LifecycleState,
    val lifecycleVersion: Int,
    val observationVersion: Int,
    val keepForever: Boolean,
    val isProtected: Boolean,
    val expiresAtEpochMs: Long?,
    val decisionTimezone: String,
    val availability: ObservationAvailability,
    val syncStatus: SyncStatus,
    val isNewlyDetected: Boolean = false,
    val isUserSelected: Boolean = false,
) {
    // A reused provider row may resolve an old URI to a different file.
    val previewUri: String? get() = contentUri.takeIf { availability == ObservationAvailability.AVAILABLE }

    val expiresAtInstant: Instant?
        get() = expiresAtEpochMs?.let(Instant::ofEpochMilli)
}

data class LibraryCounts(
    val all: Int,
    val reviewQueue: Int,
    val expiringSoon: Int,
    val temporary: Int,
    val keptForever: Int,
)

data class TimelineDayGroup(
    val date: LocalDate,
    val isOverdue: Boolean,
    val items: List<MediaItem>,
    val totalKnownBytes: Long,
)

data class ResolvedExpiration(
    val expiresAt: Instant,
    val decisionTimezone: String,
    val resolvedOffset: ZoneOffset,
)

sealed class ExpirationResolutionResult {
    data class Success(val resolved: ResolvedExpiration) : ExpirationResolutionResult()
    data class Error(val code: String, val message: String) : ExpirationResolutionResult()
}

/**
 * Authoritative Android capability advertisement for Phase 7.
 * Cleanup capabilities MUST NOT be advertised during Phase 7.
 */
object AndroidDeviceCapabilities {
    val PHASE_7_CAPABILITIES: List<String> = listOf("detection")
    const val CLEANUP_CAPABILITY_ENABLED: Boolean = false
}
