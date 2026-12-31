package com.memento.app

import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.lifecycle.ViewModelProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.memento.app.ui.state.MementoViewModel
import com.memento.data.db.MementoDatabase
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import java.time.ZoneId

class ExpirationJourneyTest {
    @get:Rule val compose = createAndroidComposeRule<MainActivity>()

    @Test fun confirmThenDeferThenKeepOnSyntheticCapture() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("disposableFixture") == "true")
        check(android.os.Build.MODEL.contains("sdk", ignoreCase = true))
        compose.enterIfNeeded()
        val vm = compose.runOnIdle { ViewModelProvider(compose.activity)[MementoViewModel::class.java] }
        fun state() = vm.uiState.value
        compose.waitUntil(20000) { state().captureReady && state().allItems.isNotEmpty() }
        val original = state().allItems.first { it.expiresAtEpochMs != null && !it.keepForever }
        fun item() = state().allItems.single { it.id == original.id }
        fun open() = compose.runOnIdle { vm.openExpirationSheet(item()) }
        fun tap(label: String) = compose.onNodeWithText(label).performScrollTo().performClick()
        fun closed() {
            compose.waitUntil(10000) { state().expirationTargetItem == null && !state().savingExpiration }
            compose.onNodeWithText("Choose an expiration").assertDoesNotExist()
            compose.onNodeWithText("Save schedule").assertDoesNotExist()
        }
        open()
        tap("3 hours")
        compose.runOnIdle { assertEquals(original.lifecycleVersion, item().lifecycleVersion) }
        tap("Save schedule")
        closed()
        compose.waitUntil(10000) { item().lifecycleVersion == original.lifecycleVersion + 1 }
        val scheduled = item()
        assertTrue(kotlin.math.abs(scheduled.expiresAtEpochMs!! - System.currentTimeMillis() - 10800000L) < 60000)
        assertEquals(scheduled.expiresAtInstant!!.atZone(ZoneId.systemDefault()).toLocalDate(),
            state().timelineGroups.single { scheduled in it.items }.date)
        open()
        tap("Decide later")
        closed()
        assertEquals(scheduled.lifecycleVersion, item().lifecycleVersion)
        open()
        tap("Keep forever")
        closed()
        compose.waitUntil(10000) { item().keepForever }
        assertNull(item().expiresAtEpochMs)
        val db = MementoDatabase.getInstance(compose.activity)
        runBlocking { assertTrue(db.cleanupJournal().observe().first().isEmpty()) }
    }
}
