package com.memento.domain

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * Pure Kotlin read-only projections for Library collections, search, counts, and virtual calendar dates.
 * Never mutates files or invents scheduled expiration dates for items without an expiration.
 */
object LibraryProjector {
    // Room persists the pending flag alongside the observation and clears it on a decision.
    // An unavailable item stays pending without blocking other in-app notifications.
    fun isPendingCapture(item: MediaItem): Boolean = with(item) {
        // A failed recorder can publish an empty row. Retain the intake flag so
        // a later size update can surface it without inventing a new identity.
        isNewlyDetected && byteSize != 0L && lifecycleState == LifecycleState.AWAITING_DECISION &&
            availability == ObservationAvailability.AVAILABLE && !keepForever &&
            !isProtected && expiresAtEpochMs == null
    }

    fun intakeQueue(items: List<MediaItem>): List<MediaItem> = items.filter(::isPendingCapture)
        .sortedWith(compareBy<MediaItem> { it.dateAddedEpochMs }.thenBy { it.mediaStoreId }.thenBy { it.id })


    fun computeCounts(items: List<MediaItem>, now: Instant): LibraryCounts {
        var reviewQueue = 0
        var expiringSoon = 0
        var temporary = 0
        var keptForever = 0

        for (item in items) {
            if (item.lifecycleState == LifecycleState.KEPT_FOREVER || item.keepForever) {
                keptForever++
                continue
            }
            when (ExpirationResolver.computeExpirationStatus(item, now)) {
                ExpirationStatus.ELIGIBLE_FOR_CLEANUP -> {
                    reviewQueue++
                    temporary++
                }
                ExpirationStatus.EXPIRING_SOON -> {
                    expiringSoon++
                    temporary++
                }
                null -> {
                    if (item.expiresAtEpochMs != null) {
                        temporary++
                    }
                }
            }
        }
        return LibraryCounts(
            all = items.size,
            reviewQueue = reviewQueue,
            expiringSoon = expiringSoon,
            temporary = temporary,
            keptForever = keptForever,
        )
    }

    fun filterAndSort(
        items: List<MediaItem>,
        collection: LibraryCollectionFilter,
        query: String,
        sortMode: LibrarySortMode,
        now: Instant,
    ): List<MediaItem> {
        val trimmedQuery = query.trim().lowercase()
        val filtered = items.filter { item ->
            val matchesCollection = when (collection) {
                LibraryCollectionFilter.ALL -> true
                LibraryCollectionFilter.REVIEW_QUEUE ->
                    ExpirationResolver.computeExpirationStatus(item, now) == ExpirationStatus.ELIGIBLE_FOR_CLEANUP
                LibraryCollectionFilter.EXPIRING_SOON ->
                    ExpirationResolver.computeExpirationStatus(item, now) == ExpirationStatus.EXPIRING_SOON
                LibraryCollectionFilter.TEMPORARY ->
                    !item.keepForever &&
                        item.lifecycleState != LifecycleState.KEPT_FOREVER &&
                        (item.expiresAtEpochMs != null ||
                            ExpirationResolver.computeExpirationStatus(item, now) == ExpirationStatus.ELIGIBLE_FOR_CLEANUP)
                LibraryCollectionFilter.KEPT_FOREVER ->
                    item.keepForever || item.lifecycleState == LifecycleState.KEPT_FOREVER
            }
            if (!matchesCollection) return@filter false
            if (trimmedQuery.isEmpty()) return@filter true
            item.displayName.lowercase().contains(trimmedQuery) ||
                item.mimeType.lowercase().contains(trimmedQuery) ||
                (item.relativePath?.lowercase()?.contains(trimmedQuery) == true)
        }

        return when (sortMode) {
            LibrarySortMode.NEWEST_FIRST -> filtered.sortedByDescending { it.dateAddedEpochMs }
            LibrarySortMode.EXPIRING_FIRST -> filtered.sortedWith(
                compareBy<MediaItem> { it.expiresAtEpochMs == null || it.keepForever }
                    .thenBy { it.expiresAtEpochMs ?: Long.MAX_VALUE }
                    .thenByDescending { it.dateAddedEpochMs },
            )
            LibrarySortMode.LARGEST_FIRST -> filtered.sortedByDescending { it.byteSize ?: -1L }
            LibrarySortMode.NAME_ASC -> filtered.sortedBy { it.displayName.lowercase() }
        }
    }

    /**
     * Groups items that actually carry an expiration instant by local date in their decisionTimezone
     * (falling back to [displayZone]). Items without an expiration are intentionally omitted — never
     * invent deletion dates.
     */
    fun groupByExpirationDate(
        items: List<MediaItem>,
        displayZone: ZoneId,
        now: Instant,
    ): List<TimelineDayGroup> {
        val today = now.atZone(displayZone).toLocalDate()
        val buckets = sortedMapOf<LocalDate, MutableList<MediaItem>>()

        for (item in items) {
            if (item.keepForever || item.lifecycleState == LifecycleState.KEPT_FOREVER) continue
            val expires = item.expiresAtInstant ?: continue
            val zone = ExpirationResolver.parseZoneId(item.decisionTimezone) ?: displayZone
            val date = expires.atZone(zone).toLocalDate()
            buckets.getOrPut(date) { mutableListOf() }.add(item)
        }

        return buckets.map { (date, dayItems) ->
            TimelineDayGroup(
                date = date,
                isOverdue = date.isBefore(today) ||
                    dayItems.any { ExpirationResolver.computeExpirationStatus(it, now) == ExpirationStatus.ELIGIBLE_FOR_CLEANUP },
                items = dayItems.sortedBy { it.expiresAtEpochMs ?: Long.MAX_VALUE },
                totalKnownBytes = dayItems.sumOf { it.byteSize ?: 0L },
            )
        }
    }

    /**
     * Computes mutually exclusive primary preview state for the given selection.
     */
    fun resolvePreviewState(
        selectedItem: MediaItem?,
        permissionAccess: PermissionAccessLevel,
        privacyHidden: Boolean,
        isLoading: Boolean,
        failureMessage: String? = null,
    ): PreviewState {
        if (selectedItem == null) return PreviewState.None
        if ((permissionAccess == PermissionAccessLevel.DENIED && !selectedItem.volumeName.startsWith("grant-")) ||
            selectedItem.availability == ObservationAvailability.PERMISSION_REQUIRED
        ) {
            return PreviewState.PermissionDenied(selectedItem)
        }
        if (selectedItem.availability == ObservationAvailability.MISSING ||
            selectedItem.lifecycleState == LifecycleState.MISSING
        ) {
            return PreviewState.Missing(selectedItem)
        }
        if (selectedItem.availability == ObservationAvailability.UNAVAILABLE) {
            return PreviewState.Failed(selectedItem, "The selected media is unavailable.")
        }
        if (failureMessage != null) return PreviewState.Failed(selectedItem, failureMessage)
        if (isLoading) return PreviewState.Loading(selectedItem.id)
        if (privacyHidden) return PreviewState.PrivacyHidden(selectedItem)
        if (selectedItem.mediaType != MediaType.IMAGE && selectedItem.mediaType != MediaType.VIDEO) {
            return PreviewState.Unsupported(selectedItem, "Preview is only available for images and videos.")
        }
        return PreviewState.Available(selectedItem)
    }
}

/** Folder hints affect local wording only, never identity or eligibility. */
fun MediaItem.captureLabel(): String {
    val folder = relativePath.orEmpty().trimEnd('/').substringAfterLast('/')
        .lowercase().filter { it.isLetter() }
    return when {
        mediaType == MediaType.IMAGE && folder == "screenshots" -> "Screenshot"
        mediaType == MediaType.IMAGE && folder == "camera" -> "Camera photo"
        mediaType == MediaType.VIDEO && folder in setOf("screenrecordings", "screenrecorder", "screenrecords") -> "Screen recording"
        mediaType == MediaType.VIDEO -> "Video"
        else -> "Image"
    }
}
