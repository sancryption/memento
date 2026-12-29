package com.memento.app

import androidx.core.view.descendants
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.espresso.Espresso.onView
import androidx.test.espresso.matcher.ViewMatchers.withId
import androidx.test.espresso.action.ViewActions.click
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
        var deferred = false
        var saved: java.time.LocalDateTime? = null
        compose.setContent {
            MementoTheme(ThemeMode.LIGHT, reducedMotionOverride = true) {
                androidx.compose.foundation.text.BasicTextField(
                    value = "Search", onValueChange = {}, modifier = androidx.compose.ui.Modifier.testTag("search"),
                )
                if (showSheet.value) ExpirationSheet(item, "Asia/Kolkata", java.time.Instant.parse("2026-12-27T00:00:00Z"),
                    { preset, zone, value ->
                        assertEquals(ExpirationPreset.CUSTOM, preset)
                        assertEquals("Asia/Kolkata", zone)
                        val result = ExpirationResolver.resolve(preset, zone,
                            java.time.Instant.parse("2026-12-27T00:00:00Z"), localDateTime = value)
                            as ExpirationResolutionResult.Success
                        assertEquals(java.time.Instant.parse("2026-12-30T12:15:00Z"), result.resolved.expiresAt)
                        assertEquals(zone, result.resolved.decisionTimezone)
                        saved = value
                    }, {}, { deferred = true }, pendingCount = 2)
            }
        }
        compose.onNodeWithTag("search").performClick()
        fun keyboardVisible(): Boolean {
            var visible = false
            InstrumentationRegistry.getInstrumentation().runOnMainSync {
                visible = android.view.inspector.WindowInspector.getGlobalWindowViews().any {
                    it.rootWindowInsets?.isVisible(android.view.WindowInsets.Type.ime()) == true
                }
            }
            return visible
        }
        compose.waitUntil(10000) { keyboardVisible() }
        compose.runOnIdle { showSheet.value = true }
        compose.onNodeWithText("How long should you keep this?").assertExists()
        compose.onNodeWithText("Tomorrow").assertIsSelected()
        compose.onNodeWithText("Custom").performScrollTo().performClick()
        compose.onNodeWithTag("expiration_time").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Save schedule").performScrollTo().assertIsDisplayed()
        assertTrue(keyboardVisible())
        androidx.test.espresso.Espresso.closeSoftKeyboard()
        compose.waitUntil(10000) { !keyboardVisible() }
        compose.onNodeWithText("Decide later").performScrollTo().performClick()
        compose.runOnIdle { assertTrue(deferred); assertNull(saved) }
        compose.onNodeWithText("Custom").performScrollTo().performClick()
        compose.onNodeWithText("UTC", substring = true).assertDoesNotExist()
        compose.onNodeWithText("Asia/Kolkata", substring = true).assertDoesNotExist()
        for (tag in listOf("expiration_date", "expiration_time")) {
            compose.onNodeWithTag(tag).performScrollTo().assertIsDisplayed().performClick()
            compose.waitUntil(5000) {
                android.view.inspector.WindowInspector.getGlobalWindowViews().any {
                    it.findViewById<android.view.View>(android.R.id.button1) != null
                }
            }
            compose.runOnIdle {
                val dialog = android.view.inspector.WindowInspector.getGlobalWindowViews().single {
                    it.findViewById<android.view.View>(android.R.id.button1) != null
                }
                if (tag == "expiration_date") {
                    (dialog as android.view.ViewGroup).descendants.filterIsInstance<android.widget.DatePicker>().single().updateDate(2026, 11, 30)
                } else {
                    val picker = (dialog as android.view.ViewGroup).descendants.filterIsInstance<android.widget.TimePicker>().single()
                    picker.hour = 17
                    picker.minute = 45
                }
            }
            onView(withId(android.R.id.button1)).inRoot(androidx.test.espresso.matcher.RootMatchers.isDialog())
                .perform(click())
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
        val queue = LibraryProjector.intakeQueue(listOf(item.copy(id = "two"), item))
        CaptureNotifications(context).update(library, queue, false)
        compose.waitUntil(5000) {
            alerts().singleOrNull()?.notification?.extras?.getString(android.app.Notification.EXTRA_TITLE) ==
                "2 items pending review"
        }
        val notification = alerts().single().notification
        assertEquals("Review", notification.actions.single().title.toString())
        assertEquals(notification.contentIntent, notification.actions.single().actionIntent)
        repeat(2) { notification.contentIntent.send() }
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
                    CleanupReviewScreen(state, loader, {}, {})
                }
            }
        }
        for (theme in listOf(ThemeMode.LIGHT, ThemeMode.DARK)) {
            compose.runOnIdle { mode.value = theme }
            compose.onNodeWithTag("cleanup_review_screen")
                .performScrollToNode(hasTestTag("review_trash_disabled_button"))
            compose.onNodeWithTag("review_trash_disabled_button").assertIsDisplayed().assertIsNotEnabled()
        }
    }
}
