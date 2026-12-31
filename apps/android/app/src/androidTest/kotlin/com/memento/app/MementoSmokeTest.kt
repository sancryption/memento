package com.memento.app

import androidx.compose.ui.test.click
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.test.core.app.ActivityScenario
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.isDisplayed
import androidx.compose.ui.test.hasText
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
        composeRule.waitForIdle()
        captureEvidence(tag)
    }

    @Test
    fun libraryNavigatesAllTabsWithFailClosedReview() {
        composeRule.enterIfNeeded()

        // Library renders
        assertScreenVisible("library_screen")

        for (tab in listOf("library", "timeline", "review", "devices", "settings")) {
            composeRule.onNodeWithTag("nav_$tab").assertHeightIsAtLeast(48.dp).assertWidthIsAtLeast(48.dp)
        }
        composeRule.onNodeWithTag("nav_library").assertIsSelected()

        // Navigate Timeline
        composeRule.onNodeWithTag("nav_timeline").performClick()
        assertScreenVisible("timeline_screen")

        composeRule.activityRule.scenario.recreate()
        assertScreenVisible("timeline_screen")
        composeRule.runOnIdle { composeRule.activity.onBackPressedDispatcher.onBackPressed() }
        assertScreenVisible("library_screen")

        // Navigate Cleanup Review and verify destructive controls are absent
        composeRule.onNodeWithTag("nav_review").performClick()
        assertScreenVisible("cleanup_review_screen")
        composeRule.onNodeWithTag("review_trash_disabled_button").assertDoesNotExist()

        // Navigate Devices
        composeRule.onNodeWithTag("nav_devices").performClick()
        assertScreenVisible("devices_screen")

        // Verify the appearance section has no replay action.
        composeRule.onNodeWithTag("nav_settings").performClick()
        assertScreenVisible("settings_screen")
        composeRule.onNodeWithTag("settings_screen").performScrollToNode(hasText("Reduce motion"))
        composeRule.onNodeWithTag("settings_replay_intro_button").assertDoesNotExist()
        composeRule.onNodeWithText("Replay opening").assertDoesNotExist()
    }
}

internal fun ComposeTestRule.waitForLaunch() {
    waitUntil(15000) {
        if (onNodeWithTag("opening_sequence_overlay").isDisplayed() &&
            onAllNodesWithTag("opening_enter_button").fetchSemanticsNodes().isEmpty()
        ) mainClock.advanceTimeBy(4000)
        onNodeWithTag("setup_done").isDisplayed() ||
        onAllNodesWithTag("opening_enter_button").fetchSemanticsNodes().isNotEmpty() ||
            onAllNodesWithTag("nav_library").fetchSemanticsNodes().isNotEmpty()
    }
}

internal fun ComposeTestRule.enterAfterDelay() {
    mainClock.advanceTimeBy(4200)
    waitUntil(8000) {
        onNodeWithTag("opening_enter_button").fetchSemanticsNode().config
            .contains(androidx.compose.ui.semantics.SemanticsProperties.Disabled).not()
    }
    onNodeWithTag("opening_enter_button").performClick()
}

internal fun ComposeTestRule.enterIfNeeded() {
    waitForLaunch()
    if (onAllNodesWithTag("opening_enter_button").fetchSemanticsNodes().isNotEmpty()) {
        enterAfterDelay()
        waitUntil(5000) { onNodeWithTag("setup_done").isDisplayed() }
    }
    if (onNodeWithTag("setup_done").isDisplayed()) {
        onNodeWithTag("setup_done").performClick()
        waitUntil(5000) { onAllNodesWithTag("nav_library").fetchSemanticsNodes().isNotEmpty() }
    }
}

@RunWith(AndroidJUnit4::class)
class FirstLaunchTest {
    @get:Rule val compose = createEmptyComposeRule()

    @Test fun onlyOpenLibraryCompletesAndSurvivesFreshActivity() {
        val context = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().targetContext
        org.junit.Assume.assumeTrue(context.packageName == "com.memento.app.verification")
        val repo = com.memento.data.MediaRepository(com.memento.data.db.MementoDatabase.getInstance(context))
        fun preferences() = kotlinx.coroutines.runBlocking { repo.getPreferences() }
        fun completed(value: Boolean) {
            val current = preferences()
            kotlinx.coroutines.runBlocking { repo.savePreferences(current.copy(introCompleted = value)) }
        }
        val original = preferences().introCompleted
        try {
            completed(false)
            ActivityScenario.launch(MainActivity::class.java).use { scenario ->
                compose.waitForLaunch()
                val opening = compose.onNodeWithTag("opening_sequence_overlay")
                opening.assertIsDisplayed()
                compose.onNodeWithText("Skip").assertDoesNotExist()
                compose.onNodeWithTag("opening_skip_button").assertDoesNotExist()
                compose.onNodeWithTag("nav_library").assertDoesNotExist()
                opening.performTouchInput { click(percentOffset(0.95f, 0.08f)) }
                compose.waitForIdle()
                opening.assertIsDisplayed()
                scenario.onActivity { it.onBackPressedDispatcher.onBackPressed() }
                compose.waitForIdle()
                opening.assertIsDisplayed()
                org.junit.Assert.assertFalse(preferences().introCompleted)
                compose.enterAfterDelay()
                compose.waitUntil(5000) { compose.onNodeWithTag("setup_done").isDisplayed() }
                for (label in listOf("Set up Memento", "Photos and videos", "Notifications", "Display over other apps")) {
                    compose.onNodeWithText(label).assertExists()
                }
                compose.onNodeWithTag("setup_done").assertHeightIsAtLeast(48.dp).performClick()
                compose.waitUntil(5000) { compose.onNodeWithTag("library_screen").isDisplayed() }
                opening.assertDoesNotExist()
                org.junit.Assert.assertTrue(preferences().introCompleted)
                scenario.moveToState(androidx.lifecycle.Lifecycle.State.CREATED)
                scenario.moveToState(androidx.lifecycle.Lifecycle.State.RESUMED)
                opening.assertDoesNotExist()
                scenario.recreate()
                compose.waitForLaunch()
                compose.onNodeWithTag("library_screen").assertIsDisplayed()
            }
            ActivityScenario.launch(MainActivity::class.java).use {
                compose.waitUntil(5000) { compose.onNodeWithTag("opening_sequence_overlay").isDisplayed() }
                compose.onNodeWithTag("opening_enter_button").assertDoesNotExist()
                compose.waitForLaunch()
                compose.onNodeWithTag("setup_done").performClick()
                org.junit.Assert.assertTrue(preferences().introCompleted)
                compose.onNodeWithTag("opening_sequence_overlay").assertDoesNotExist()
                compose.onNodeWithTag("library_screen").assertIsDisplayed()
            }
        } finally {
            completed(original)
        }
    }
}

internal fun captureEvidence(name: String) {
    val runner = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation()
    if (runner.targetContext.packageName != "com.memento.app.verification" ||
        androidx.test.platform.app.InstrumentationRegistry.getArguments().getString("screenshots") != "true"
    ) return
    runner.waitForIdleSync()
    android.os.SystemClock.sleep(350) // Allow the emulator compositor to present the frame.
    val image = requireNotNull(runner.uiAutomation.takeScreenshot())
    runner.targetContext.openFileOutput("$name.png", 0).use {
        check(image.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it))
    }
    image.recycle()
}
