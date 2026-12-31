package com.memento.app

import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.first
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import android.view.ViewGroup
import android.view.inspector.WindowInspector
import androidx.core.view.descendants
import android.widget.DatePicker
import android.widget.TimePicker
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.Density
import androidx.test.platform.app.InstrumentationRegistry
import com.memento.app.ui.screens.CleanupReviewScreen
import com.memento.app.ui.components.ExpirationSheet
import com.memento.domain.*
import com.memento.app.ui.state.MementoUiState
import com.memento.app.ui.theme.MementoTheme
import com.memento.app.ui.theme.QuietObsidianColors
import com.memento.app.ui.theme.WarmPaperColors
import com.memento.data.ThemeMode
import com.memento.media.MediaPermissionInspector
import com.memento.media.MediaStoreObserver
import com.memento.media.ThumbnailLoader
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class IsolatedReviewTest {
    @get:Rule val compose = createComposeRule()
    private val context get() = InstrumentationRegistry.getInstrumentation().targetContext

    @Test
    fun onlyOpenLibraryEntersWithReducedMotion() {
        val theme = mutableStateOf(ThemeMode.LIGHT)
        var entered = 0
        compose.setContent {
            MementoTheme(theme.value, reducedMotionOverride = true) {
                com.memento.app.ui.brand.OpeningSequenceOverlay(
                    onOpenLibrary = { entered++ },
                )
            }
        }
        compose.onNodeWithTag("opening_skip_button").assertDoesNotExist()
        compose.runOnIdle {
            assertEquals(0, entered)
            theme.value = ThemeMode.DARK
        }
        compose.onNodeWithTag("opening_enter_button").assertIsDisplayed().assertHeightIsAtLeast(48.dp)
        captureEvidence("opening_dark")
        compose.enterAfterDelay()
        compose.runOnIdle {
            assertEquals(1, entered)
        }
    }

    @Test
    fun localDecisionsReachLibraryTimelineAndReview() {
        val zone = java.time.ZoneId.systemDefault()
        val now = java.time.Instant.now()
        val loader = ThumbnailLoader(context)
        val page = mutableStateOf("library")
        val screen = mutableStateOf(MementoUiState())
        val db = androidx.room.Room.inMemoryDatabaseBuilder(context, com.memento.data.db.MementoDatabase::class.java).build()
        val repository = com.memento.data.MediaRepository(db)
        fun addCapture(n: Long) = runBlocking {
            val time = now.toEpochMilli() + n
            db.observedMediaDao().insert(com.memento.data.db.ObservedMediaEntity(
                db.owner, "capture-$n", "synthetic-$n", "content://fixture/$n", "fixture", n,
                "Screenshot $n.png", "image/png", "IMAGE", 240000, 1080, 2400, null, "Pictures/Screenshots/",
                time, time, n, "AWAITING_DECISION", 1, 1, false, false, null, zone.id,
                "AVAILABLE", "LOCAL_ONLY", true, time, time,
            ))
        }
        fun refresh() {
            val items = runBlocking { repository.observeMediaItems().first() }
            screen.value = MementoUiState(
                isLoading = false, captureReady = true, allItems = items, filteredItems = items,
                pendingCaptures = runBlocking { repository.pendingCaptures() },
                counts = LibraryProjector.computeCounts(items, now), now = now,
                timelineGroups = LibraryProjector.groupByExpirationDate(items, zone, now),
                permissionSnapshot = MediaPermissionInspector.classify(
                    sdkInt = 35, imagesGranted = true, videosGranted = true, userSelectedGranted = false,
                ),
            )
        }
        try {
            addCapture(1)
            val first = runBlocking { repository.pendingCaptures().single() }
            runBlocking {
                repository.assignExpiration(first.id, ExpirationPreset.TONIGHT, zone.id,
                    expectedVersion = first.lifecycleVersion, now = now).getOrThrow()
            }
            refresh()
            compose.setContent {
                val state = screen.value
                MementoTheme(ThemeMode.LIGHT, reducedMotionOverride = true) {
                    when (page.value) {
                        "library" -> com.memento.app.ui.screens.LibraryScreen(
                            state, loader, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {}, {},
                            modifier = androidx.compose.ui.Modifier.safeDrawingPadding(),
                        )
                        "timeline" -> com.memento.app.ui.screens.TimelineScreen(state, loader, {}, {}, {}, androidx.compose.ui.Modifier.safeDrawingPadding())
                        else -> CleanupReviewScreen(state, loader, {}, {}, androidx.compose.ui.Modifier.safeDrawingPadding())
                    }
                }
            }
            compose.onNodeWithTag("gallery_tile_" + first.id).performScrollTo().assertIsDisplayed()
            captureEvidence("scheduled_library")
            compose.runOnIdle { page.value = "timeline" }
            compose.onNodeWithTag("timeline_screen").performScrollToNode(androidx.compose.ui.test.hasText(first.displayName))
            captureEvidence("scheduled_timeline")
            addCapture(2)
            refresh()
            compose.runOnIdle { page.value = "review" }
            val pending = screen.value.pendingCaptures.single()
            compose.onNodeWithText(pending.displayName).assertIsDisplayed()
            captureEvidence("second_capture")
            runBlocking { repository.markKeepForever(pending.id, expectedVersion = pending.lifecycleVersion).getOrThrow() }
            refresh()
            assertTrue(screen.value.pendingCaptures.isEmpty())
            assertTrue(screen.value.allItems.single { it.id == pending.id }.keepForever)
            assertEquals(first.id, screen.value.timelineGroups.single().items.single().id)
            compose.runOnIdle { page.value = "library" }
            compose.onNodeWithTag("gallery_tile_" + pending.id).performScrollTo().assertIsDisplayed()
            captureEvidence("kept_library")
            runBlocking { assertTrue(db.cleanupJournal().observe().first().isEmpty()) }
        } finally {
            db.close()
        }
    }

    @Test
    fun reviewSelectsOnlyTheRequestedPendingCapture() {
        val item = MediaItem(
            "test", "synthetic", "content://fixture/test", "fixture", 1L, "test.png",
            "image/png", MediaType.IMAGE, 100L, 10, 10, null, null, 0L, 0L, null,
            LifecycleState.AWAITING_DECISION, 1, 1, false, false, null, "UTC",
            ObservationAvailability.AVAILABLE, SyncStatus.LOCAL_ONLY,
        ).copy(isNewlyDetected = true)
        val second = item.copy(id = "second", displayName = "second.png", identityToken = "second-token")
        val state = MementoUiState(
            isLoading = false, captureReady = true, pendingCaptures = listOf(item, second),
        )
        var chosen: MediaItem? = null
        val loader = ThumbnailLoader(context)
        compose.setContent {
            MementoTheme(ThemeMode.LIGHT, reducedMotionOverride = true) {
                CleanupReviewScreen(state, loader, {}, {}, androidx.compose.ui.Modifier.safeDrawingPadding(), onChoose = { chosen = it })
            }
        }
        compose.onNodeWithContentDescription("Set expiration for second.png")
            .performScrollTo().assertHeightIsAtLeast(48.dp).performClick()
        compose.runOnIdle { assertEquals(second, chosen) }
    }

    @Test
    fun customExpirationRendersAndSavesEditedFields() {
        val item = MediaItem(
            "test", "synthetic", "content://fixture/test", "fixture", 1L, "test.png",
            "image/png", MediaType.IMAGE, 100L, 10, 10, null, null, 0L, 0L, null,
            LifecycleState.AWAITING_DECISION, 1, 1, false, false, null, "UTC",
            ObservationAvailability.AVAILABLE, SyncStatus.LOCAL_ONLY,
        )
        assertEquals("Screenshot", item.copy(relativePath = "Pictures/Screenshots/").captureLabel())
        assertEquals("Camera photo", item.copy(relativePath = "DCIM/Camera/").captureLabel())
        assertEquals("Screen recording", item.copy(mediaType = MediaType.VIDEO,
            relativePath = "Movies/Screen recordings/").captureLabel())
        val showSheet = mutableStateOf(false)
        var quickChoice: ExpirationPreset? = null
        var deferred = false
        var kept = false
        var saved: java.time.LocalDateTime? = null
        compose.setContent {
            MementoTheme(ThemeMode.LIGHT, reducedMotionOverride = true) {
                androidx.compose.foundation.text.BasicTextField(
                    value = "Search", onValueChange = {}, modifier = androidx.compose.ui.Modifier.testTag("search"),
                )
                if (showSheet.value) ExpirationSheet(item, "Asia/Kolkata", java.time.Instant.parse("2026-12-27T00:00:00Z"),
                    { preset, zone, value ->
                        if (preset != ExpirationPreset.CUSTOM) {
                            quickChoice = preset
                            return@ExpirationSheet
                        }
                        assertEquals(ExpirationPreset.CUSTOM, preset)
                        assertEquals("Asia/Kolkata", zone)
                        val result = ExpirationResolver.resolve(preset, zone,
                            java.time.Instant.parse("2026-12-27T00:00:00Z"), localDateTime = value)
                            as ExpirationResolutionResult.Success
                        assertEquals(java.time.Instant.parse("2026-12-30T12:15:00Z"), result.resolved.expiresAt)
                        assertEquals(zone, result.resolved.decisionTimezone)
                        saved = value
                    }, { kept = true }, { deferred = true }, pendingCount = 2)
            }
        }
        compose.onNodeWithTag("search").performClick().assertIsFocused()
        compose.runOnIdle { showSheet.value = true }
        compose.onNodeWithText("How long should you keep this?").assertExists()
        for (preset in ExpirationPreset.entries.filter { it != ExpirationPreset.CUSTOM }) {
            compose.onNodeWithText(preset.label).performScrollTo().assertHeightIsAtLeast(48.dp).performClick()
            compose.runOnIdle { assertNull(quickChoice) }
            compose.onNodeWithText("Save schedule").performScrollTo().performClick()
            compose.runOnIdle { assertEquals(preset, quickChoice); quickChoice = null }
        }
        compose.onNodeWithText("Keep forever").performScrollTo().assertHeightIsAtLeast(48.dp).performClick()
        compose.runOnIdle { assertTrue(kept) }
        compose.onNodeWithText("Custom").performScrollTo().performClick()
        compose.onNodeWithTag("expiration_time").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Save schedule").performScrollTo().assertIsDisplayed()
        captureEvidence("custom_expiration")
        compose.runOnIdle { kept = false }
        compose.onNodeWithText("Decide later").performScrollTo().performClick()
        compose.runOnIdle {
            assertTrue(deferred)
            assertNull(saved)
            assertFalse(kept)
            assertNull(quickChoice)
            showSheet.value = false
        }
        compose.onNodeWithTag("expiration_date").assertDoesNotExist()
        compose.runOnIdle { showSheet.value = true }
        compose.onNodeWithText("Custom").performScrollTo().performClick()
        compose.onNodeWithText("UTC", substring = true).assertDoesNotExist()
        compose.onNodeWithText("Asia/Kolkata", substring = true).assertDoesNotExist()
        for (tag in listOf("expiration_date", "expiration_time")) {
            compose.onNodeWithTag(tag).performScrollTo().assertIsDisplayed().performClick()
            val pickerType = if (tag == "expiration_date") DatePicker::class.java else TimePicker::class.java
            // Native dialogs are outside the Compose semantics tree. Match the picker
            // itself, even while the previous dialog is losing window focus.
            compose.runOnIdle {
                val dialog = WindowInspector.getGlobalWindowViews().filterIsInstance<ViewGroup>()
                    .single { it.isAttachedToWindow && it.descendants.any(pickerType::isInstance) }
                val view = dialog.descendants.single(pickerType::isInstance)
                when (view) {
                    is DatePicker -> view.updateDate(2026, 11, 30)
                    is TimePicker -> {
                        view.hour = 17
                        view.minute = 45
                    }
                    else -> error("Expected a native picker")
                }
                val ok = dialog.findViewById<android.widget.Button>(android.R.id.button1)
                assertTrue(ok.isEnabled && ok.performClick())
            }
        }
        compose.onNodeWithText("Save schedule").performScrollTo().performClick()
        compose.runOnIdle { assertEquals(java.time.LocalDateTime.parse("2026-12-30T17:45"), saved) }
    }

    @Test
    fun offlineCaptureNotification() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val manager = context.getSystemService(android.app.NotificationManager::class.java)
        fun alerts() = manager.activeNotifications.filter { it.id == CaptureNotifications.ID }
        val item = MediaItem(
            "one", "synthetic", "content://fixture/test", "fixture", 1L, "test.png",
            "image/png", MediaType.IMAGE, 100L, 10, 10, null, null, 0L, 0L, null,
            LifecycleState.AWAITING_DECISION, 1, 1, false, false, null, "UTC",
            ObservationAvailability.AVAILABLE, SyncStatus.LOCAL_ONLY,
        ).copy(isNewlyDetected = true)
        val library = java.util.UUID.randomUUID().toString()
        val notifier = CaptureNotifications(context)
        notifier.update(library, listOf(item), false)
        if (!manager.areNotificationsEnabled()) {
            assertTrue(alerts().isEmpty())
            return
        }
        compose.waitUntil(5000) { alerts().size == 1 }
        assertEquals(android.app.NotificationManager.IMPORTANCE_HIGH,
            manager.getNotificationChannel(CaptureNotifications.CHANNEL).importance)
        val single = alerts().single().notification
        assertNull(single.fullScreenIntent)
        assertEquals("New capture - Set expiration", single.extras.getString(android.app.Notification.EXTRA_TITLE))
        assertEquals("Set expiration", single.actions.single().title.toString())
        assertEquals(single.contentIntent, single.actions.single().actionIntent)
        val queue = LibraryProjector.intakeQueue(listOf(item.copy(id = "two"), item))
        CaptureNotifications(context).update(library, queue, false)
        compose.waitUntil(5000) {
            alerts().singleOrNull()?.notification?.extras?.getString(android.app.Notification.EXTRA_TITLE) ==
                "2 new captures - Review"
        }
        val notification = alerts().single().notification
        assertEquals(0, notification.flags and android.app.Notification.FLAG_ONLY_ALERT_ONCE)
        assertEquals("Set expiration", notification.actions.single().title.toString())
        assertTrue(notification.actions.single().actionIntent.isImmutable)
        assertNull(notification.fullScreenIntent)
        assertEquals(notification.contentIntent, notification.actions.single().actionIntent)
        repeat(2) { notification.actions.single().actionIntent.send() }
        instrumentation.waitForIdleSync()
        compose.waitUntil(10000) {
            var resumed = false
            instrumentation.runOnMainSync {
                resumed = androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry.getInstance()
                    .getActivitiesInStage(androidx.test.runner.lifecycle.Stage.RESUMED).singleOrNull() is MainActivity
            }
            resumed
        }
        compose.waitUntil(5000) { alerts().isEmpty() }
        assertEquals(listOf("one", "two"), queue.map { it.id })
    }

    @Test
    fun deniedDiscoveryDoesNotClaimCoverage() = runBlocking {
        val permission = MediaPermissionInspector.inspect(context)
        org.junit.Assume.assumeTrue(!permission.canQueryImages && !permission.canQueryVideos)
        val result = MediaStoreObserver(context).discover(emptyMap(), forceFullReconciliation = true)
        assertTrue(result.results.isEmpty())
        assertNull(result.activeIdentityTokens)
        assertFalse(result.isFullReconciliation)
    }

    @Test
    fun reviewRemainsReadOnlyAtDoubleFontScaleInBothThemes() {
        val mode = mutableStateOf(ThemeMode.LIGHT)
        val loader = ThumbnailLoader(context)
        val state = MementoUiState(isLoading = false, showOpeningOverlay = false)
        compose.setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 2f)) {
                MementoTheme(mode.value, reducedMotionOverride = true) {
                    check(MementoTheme.reducedMotion)
                    check(MementoTheme.colors == if (mode.value == ThemeMode.LIGHT) WarmPaperColors else QuietObsidianColors)
                    CleanupReviewScreen(state, loader, {}, {}, androidx.compose.ui.Modifier.safeDrawingPadding())
                }
            }
        }
        for (theme in listOf(ThemeMode.LIGHT, ThemeMode.DARK)) {
            compose.runOnIdle { mode.value = theme }
            compose.onNodeWithTag("cleanup_review_screen")
                .performScrollToNode(androidx.compose.ui.test.hasText("No expirations due"))
            captureEvidence("review_" + theme.name.lowercase())
            compose.onNodeWithTag("review_trash_disabled_button").assertDoesNotExist()
        }
    }
}
