package com.memento.app

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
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
        var saved: java.time.LocalDateTime? = null
        compose.setContent {
            MementoTheme(ThemeMode.LIGHT, reducedMotionOverride = true) {
                ExpirationSheet(item, "UTC", java.time.Instant.parse("2026-12-27T00:00:00Z"),
                    { preset, zone, value ->
                        assertEquals(ExpirationPreset.CUSTOM, preset)
                        assertEquals("UTC", zone)
                        saved = value
                    }, {}, {})
            }
        }
        compose.onNodeWithText("Custom").performScrollTo().performClick()
        compose.onNodeWithText("Date (YYYY-MM-DD)").performScrollTo().performTextReplacement("2026-12-30")
        compose.onNodeWithText("Time (HH:mm)").performScrollTo().performTextReplacement("17:45")
        compose.onNodeWithText("Save schedule").performScrollTo().performClick()
        compose.runOnIdle { assertEquals(java.time.LocalDateTime.parse("2026-12-30T17:45"), saved) }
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
