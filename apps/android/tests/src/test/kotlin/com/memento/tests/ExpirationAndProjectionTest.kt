package com.memento.tests

import com.memento.domain.AndroidDeviceCapabilities
import com.memento.domain.ExpirationPreset
import com.memento.domain.ExpirationResolutionResult
import com.memento.domain.ExpirationResolver
import com.memento.domain.ExpirationStatus
import com.memento.domain.LibraryCollectionFilter
import com.memento.domain.LibraryProjector
import com.memento.domain.LibrarySortMode
import com.memento.domain.LifecycleState
import com.memento.domain.MediaItem
import com.memento.domain.MediaType
import com.memento.domain.ObservationAvailability
import com.memento.domain.PermissionAccessLevel
import com.memento.domain.PreviewState
import com.memento.domain.SyncStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset

class ExpirationAndProjectionTest {
    private val baseNow = Instant.parse("2026-12-25T10:00:00Z")

    private fun sampleItem(
        id: String = "item-1",
        name: String = "IMG_001.png",
        state: LifecycleState = LifecycleState.ACTIVE,
        keepForever: Boolean = false,
        isProtected: Boolean = false,
        expiresAt: Instant? = null,
        zone: String = "UTC",
        availability: ObservationAvailability = ObservationAvailability.AVAILABLE,
        mediaType: MediaType = MediaType.IMAGE,
        byteSize: Long? = 1024L,
    ) = MediaItem(
        id = id,
        identityToken = "tok-$id",
        contentUri = "content://media/external/images/media/1",
        volumeName = "external_primary",
        mediaStoreId = 1L,
        displayName = name,
        mimeType = if (mediaType == MediaType.VIDEO) "video/mp4" else "image/png",
        mediaType = mediaType,
        byteSize = byteSize,
        widthPx = 1080,
        heightPx = 1920,
        durationMs = null,
        relativePath = "Pictures/Screenshots/",
        dateAddedEpochMs = baseNow.toEpochMilli(),
        dateModifiedEpochMs = baseNow.toEpochMilli(),
        generationModified = 1L,
        lifecycleState = state,
        lifecycleVersion = 1,
        observationVersion = 1,
        keepForever = keepForever,
        isProtected = isProtected,
        expiresAtEpochMs = expiresAt?.toEpochMilli(),
        decisionTimezone = zone,
        availability = availability,
        syncStatus = SyncStatus.LOCAL_ONLY,
    )

    @Test
    fun intakeQueueRestoresPendingDecisionsWithoutSurfacingUnavailableItems() {
        val pending = sampleItem(state = LifecycleState.AWAITING_DECISION).copy(isNewlyDetected = true)
        val newer = pending.copy(id = "new", dateAddedEpochMs = pending.dateAddedEpochMs + 1)
        val paused = pending.copy(id = "paused", availability = ObservationAvailability.PERMISSION_REQUIRED)
        val items = listOf(newer, paused, pending, pending.copy(id = "kept", keepForever = true),
            pending.copy(id = "seen", isNewlyDetected = false), pending.copy(id = "active", lifecycleState = LifecycleState.ACTIVE))
        assertEquals(listOf(pending, newer), LibraryProjector.intakeQueue(items))
        // DATE_ADDED has only second resolution. Stable UUID order can scramble a burst.
        val burst = (1L..5L).map { pending.copy(mediaStoreId = it, id = "capture-${6 - it}") }
        assertEquals(burst, LibraryProjector.intakeQueue(burst.reversed()))
        val emptyRecording = pending.copy(mediaType = MediaType.VIDEO, byteSize = 0L)
        assertTrue(LibraryProjector.intakeQueue(listOf(emptyRecording)).isEmpty())
        assertEquals(pending.id, LibraryProjector.intakeQueue(listOf(emptyRecording.copy(byteSize = 2093L))).single().id)
        assertEquals(3, LibraryProjector.intakeQueue(items + paused.copy(availability = ObservationAvailability.AVAILABLE)).size)
    }

    @Test
    fun resolvesElapsedPresetsInUtc() {
        val oneHour = ExpirationResolver.resolve(ExpirationPreset.ONE_HOUR, "UTC", baseNow)
        assertTrue(oneHour is ExpirationResolutionResult.Success)
        assertEquals(baseNow.plusSeconds(3600), (oneHour as ExpirationResolutionResult.Success).resolved.expiresAt)

        val sevenDays = ExpirationResolver.resolve(ExpirationPreset.SEVEN_DAYS, "Asia/Kolkata", baseNow)
        assertTrue(sevenDays is ExpirationResolutionResult.Success)
        assertEquals(ZoneOffset.ofHoursMinutes(5, 30), (sevenDays as ExpirationResolutionResult.Success).resolved.resolvedOffset)
    }

    @Test
    fun resolvesTonightAndTomorrowAtEndOfLocalDay() {
        val tonight = ExpirationResolver.resolve(ExpirationPreset.TONIGHT, "Asia/Kolkata", baseNow)
        assertTrue(tonight is ExpirationResolutionResult.Success)
        assertEquals(
            Instant.parse("2026-12-25T18:29:59Z"), // 23:59:59 IST
            (tonight as ExpirationResolutionResult.Success).resolved.expiresAt,
        )

        val tomorrow = ExpirationResolver.resolve(ExpirationPreset.TOMORROW, "Asia/Kolkata", baseNow)
        assertTrue(tomorrow is ExpirationResolutionResult.Success)
        assertEquals(
            Instant.parse("2026-12-26T18:29:59Z"),
            (tomorrow as ExpirationResolutionResult.Success).resolved.expiresAt,
        )
    }

    @Test
    fun rejectsNonexistentLocalTimeDuringDstSpringForward() {
        // America/New_York spring forward 2026-03-08 02:30 does not exist
        val now = Instant.parse("2026-03-01T12:00:00Z")
        val result = ExpirationResolver.resolve(
            preset = ExpirationPreset.CUSTOM,
            decisionTimezone = "America/New_York",
            now = now,
            localDateTime = LocalDateTime.of(2026, 3, 8, 2, 30, 0),
        )
        assertTrue(result is ExpirationResolutionResult.Error)
        assertEquals("NONEXISTENT_LOCAL_TIME", (result as ExpirationResolutionResult.Error).code)
    }

    @Test
    fun resolvesDstOverlapToEarlierOffset() {
        // America/New_York fall back 2026-11-01 01:30 occurs in both EDT (-04:00) and EST (-05:00)
        val now = Instant.parse("2026-10-30T12:00:00Z")
        val result = ExpirationResolver.resolve(
            preset = ExpirationPreset.CUSTOM,
            decisionTimezone = "America/New_York",
            now = now,
            localDateTime = LocalDateTime.of(2026, 11, 1, 1, 30, 0),
        )
        assertTrue(result is ExpirationResolutionResult.Success)
        val resolved = (result as ExpirationResolutionResult.Success).resolved
        assertEquals(ZoneOffset.ofHours(-4), resolved.resolvedOffset)
        assertEquals(Instant.parse("2026-11-01T05:30:00Z"), resolved.expiresAt)
    }

    @Test
    fun expirationStatusRespectsProtectionAndKeepForever() {
        val soon = sampleItem(expiresAt = baseNow.plusSeconds(3600))
        val past = sampleItem(expiresAt = baseNow.minusSeconds(60))
        val kept = sampleItem(state = LifecycleState.KEPT_FOREVER, keepForever = true, expiresAt = baseNow.minusSeconds(60))
        val protectedItem = sampleItem(isProtected = true, expiresAt = baseNow.minusSeconds(60))
        val far = sampleItem(expiresAt = baseNow.plusSeconds(48 * 3600))

        assertEquals(ExpirationStatus.EXPIRING_SOON, ExpirationResolver.computeExpirationStatus(soon, baseNow))
        assertEquals(ExpirationStatus.ELIGIBLE_FOR_CLEANUP, ExpirationResolver.computeExpirationStatus(past, baseNow))
        assertNull(ExpirationResolver.computeExpirationStatus(kept, baseNow))
        assertNull(ExpirationResolver.computeExpirationStatus(protectedItem, baseNow))
        assertNull(ExpirationResolver.computeExpirationStatus(far, baseNow))
    }

    @Test
    fun libraryProjectorFiltersCountsAndTimelineWithoutInventingDates() {
        val unscheduled = sampleItem(id = "u", name = "camera.jpg", state = LifecycleState.AWAITING_DECISION)
        val soon = sampleItem(id = "s", name = "ticket.png", expiresAt = baseNow.plusSeconds(7200))
        val due = sampleItem(id = "d", name = "qr.png", expiresAt = baseNow.minusSeconds(300))
        val kept = sampleItem(id = "k", name = "family.jpg", state = LifecycleState.KEPT_FOREVER, keepForever = true)
        val all = listOf(unscheduled, soon, due, kept)

        val counts = LibraryProjector.computeCounts(all, baseNow)
        assertEquals(4, counts.all)
        assertEquals(1, counts.reviewQueue)
        assertEquals(1, counts.expiringSoon)
        assertEquals(2, counts.temporary)
        assertEquals(1, counts.keptForever)

        assertEquals(listOf("d"), LibraryProjector.filterAndSort(all, LibraryCollectionFilter.REVIEW_QUEUE, "", LibrarySortMode.NEWEST_FIRST, baseNow).map { it.id })
        assertEquals(listOf("s"), LibraryProjector.filterAndSort(all, LibraryCollectionFilter.EXPIRING_SOON, "ticket", LibrarySortMode.NEWEST_FIRST, baseNow).map { it.id })

        val timeline = LibraryProjector.groupByExpirationDate(all, ZoneId.of("UTC"), baseNow)
        val groupedIds = timeline.flatMap { group -> group.items.map { it.id } }.toSet()
        assertEquals(setOf("s", "d"), groupedIds) // unscheduled and kept forever never get invented dates
    }

    @Test
    fun unavailableRowsNeverSupplyThumbnailLocators() {
        for (availability in ObservationAvailability.entries) {
            val item = sampleItem(availability = availability)
            assertEquals(if (availability == ObservationAvailability.AVAILABLE) item.contentUri else null,
                item.previewUri)
        }
    }

    @Test
    fun previewStateIsMutuallyExclusive() {
        val item = sampleItem()
        assertEquals(PreviewState.None, LibraryProjector.resolvePreviewState(null, PermissionAccessLevel.FULL_ACCESS, false, false))
        val selected = item.copy(volumeName = "grant-test")
        assertTrue(LibraryProjector.resolvePreviewState(selected, PermissionAccessLevel.DENIED, false, false) is PreviewState.Available)
        assertTrue(LibraryProjector.resolvePreviewState(selected.copy(availability = ObservationAvailability.PERMISSION_REQUIRED),
            PermissionAccessLevel.FULL_ACCESS, false, false) is PreviewState.PermissionDenied)
        assertTrue(LibraryProjector.resolvePreviewState(selected.copy(availability = ObservationAvailability.UNAVAILABLE),
            PermissionAccessLevel.FULL_ACCESS, false, false) is PreviewState.Failed)
        assertTrue(LibraryProjector.resolvePreviewState(item, PermissionAccessLevel.DENIED, true, true) is PreviewState.PermissionDenied)
        assertTrue(LibraryProjector.resolvePreviewState(item.copy(availability = ObservationAvailability.MISSING), PermissionAccessLevel.FULL_ACCESS, false, false) is PreviewState.Missing)
        assertTrue(LibraryProjector.resolvePreviewState(item, PermissionAccessLevel.FULL_ACCESS, true, false) is PreviewState.PrivacyHidden)
        assertTrue(LibraryProjector.resolvePreviewState(item.copy(mediaType = MediaType.DOCUMENT), PermissionAccessLevel.FULL_ACCESS, false, false) is PreviewState.Unsupported)
        assertTrue(LibraryProjector.resolvePreviewState(item, PermissionAccessLevel.FULL_ACCESS, false, false) is PreviewState.Available)
    }

    @Test
    fun phase7DoesNotAdvertiseCleanupCapability() {
        assertEquals(listOf("detection"), AndroidDeviceCapabilities.PHASE_7_CAPABILITIES)
        assertFalse(AndroidDeviceCapabilities.CLEANUP_CAPABILITY_ENABLED)
    }
}
