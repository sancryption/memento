package com.memento.app

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.isDisplayed
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MementoSmokeTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    private fun assertScreenVisible(tag: String) {
        val screen = composeRule.onNodeWithTag(tag)
        composeRule.waitUntil(timeoutMillis = 5_000) { screen.isDisplayed() }
        screen.assertIsDisplayed()
    }

    @Test
    fun openingSequenceSkipsToLibraryAndNavigatesAllTabsWithFailClosedReview() {
        // Dismiss opening overlay if shown on cold launch
        if (composeRule.onAllNodesWithTag("opening_skip_button").fetchSemanticsNodes().isNotEmpty()) {
            composeRule.onNodeWithTag("opening_skip_button").performClick()
            composeRule.waitForIdle()
        }

        // Library renders
        assertScreenVisible("library_screen")

        // Navigate Timeline
        composeRule.onNodeWithTag("nav_timeline").performClick()
        assertScreenVisible("timeline_screen")

        // Navigate Cleanup Review and verify destructive button stays disabled
        composeRule.onNodeWithTag("nav_review").performClick()
        assertScreenVisible("cleanup_review_screen")
        composeRule.onNodeWithTag("review_trash_disabled_button").assertIsNotEnabled()

        // Navigate Devices
        composeRule.onNodeWithTag("nav_devices").performClick()
        assertScreenVisible("devices_screen")

        // Navigate Settings and test replay intro (scroll LazyColumn first)
        composeRule.onNodeWithTag("nav_settings").performClick()
        assertScreenVisible("settings_screen")
        composeRule.onNodeWithTag("settings_screen").performScrollToNode(hasTestTag("settings_replay_intro_button"))
        composeRule.onNodeWithTag("settings_replay_intro_button").performClick()
        composeRule.onNodeWithTag("opening_sequence_overlay").assertIsDisplayed()
        composeRule.onNodeWithTag("opening_skip_button").performClick()
    }
}
