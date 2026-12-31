package com.memento.app

import android.provider.Settings
import androidx.test.platform.app.InstrumentationRegistry
import com.memento.domain.*
import org.junit.Assert.*
import org.junit.Test
import java.util.UUID

class FloatingCaptureTest {
    private val runner = InstrumentationRegistry.getInstrumentation()
    private val context = runner.targetContext
    private val item = MediaItem(
        "one", "synthetic", "content://fixture/test", "external_primary", 1L,
        "fixture-${UUID.randomUUID()}.png", "image/png", MediaType.IMAGE, 100L,
        8, 8, null, "Pictures/Screenshots/", 0L, 0L, null,
        LifecycleState.AWAITING_DECISION, 1, 1, false, false, null, "UTC",
        ObservationAvailability.AVAILABLE, SyncStatus.LOCAL_ONLY, isNewlyDetected = true,
    )

    @Test fun requiresFreshHeadAndExplicitOptInWithoutFixtureMetadata() {
        val prefs = context.getSharedPreferences("floating_test", 0)
        prefs.edit().putBoolean("enabled", false).commit()
        runner.runOnMainSync {
            val prompt = FloatingCapturePrompt(context, prefs)
            try {
                fun show(head: MediaItem = item, fresh: Set<String> = setOf("one")) =
                    prompt.present(listOf(head), fresh) {}
                assertFalse(show())
                prefs.edit().putBoolean("enabled", true).apply()
                assertFalse(show(fresh = emptySet()))
                assertFalse(show(item.copy(isNewlyDetected = false)))
                val allowed = Settings.canDrawOverlays(context)
                assertEquals(allowed, show())
                // Metadata-only synthetic objects: no real media is read or published.
                assertEquals(allowed, show(item.copy(displayName = "Screenshot.png", widthPx = 1080, heightPx = 2400)))
                assertEquals(allowed, show(item.copy(displayName = "Photo.jpg", mimeType = "image/jpeg", relativePath = "DCIM/Camera/")))
                assertEquals(allowed, show(item.copy(displayName = "Recording.mp4", mimeType = "video/mp4", mediaType = MediaType.VIDEO, relativePath = "Movies/ScreenRecordings/")))
                if (allowed) {
                    assertTrue(prompt.present(listOf(item, item.copy(id = "two")), setOf("two")) {})
                    assertTrue(show(fresh = emptySet()))
                    prompt.dismiss()
                    assertFalse(show(fresh = emptySet()))
                }
            } finally {
                prompt.dismiss()
                prefs.edit().putBoolean("enabled", false).apply()
            }
        }
    }

    @Test fun unavailableWindowUsesNotificationFallback() {
        org.junit.Assume.assumeTrue(InstrumentationRegistry.getArguments().getString("unavailable") == "true")
        val prefs = context.getSharedPreferences("floating_fallback_test", 0)
        prefs.edit().putBoolean("enabled", true).commit()
        val notifications = CaptureNotifications(context)
        val manager = context.getSystemService(android.app.NotificationManager::class.java)
        try {
            assertTrue("Enable notifications on the isolated emulator", manager.areNotificationsEnabled())
            runner.runOnMainSync {
                val prompt = FloatingCapturePrompt(context, prefs)
                try {
                    val older = item.copy(id = "older", identityToken = "older-token", mediaStoreId = 0L)
                    val pending = listOf(older, item)
                    val shown = prompt.present(pending, setOf(item.id)) {}
                    assertFalse(shown)
                    notifications.update("synthetic-fallback", pending, false, retry = true, floating = shown)
                } finally {
                    prompt.dismiss()
                }
            }
            // Android publishes notifications asynchronously. Wait off the UI thread.
            val deadline = android.os.SystemClock.elapsedRealtime() + 5000
            fun posted() = manager.activeNotifications.any {
                it.id == CaptureNotifications.ID &&
                    it.notification.extras.getString(android.app.Notification.EXTRA_TITLE) == "2 new captures - Review"
            }
            while (!posted() && android.os.SystemClock.elapsedRealtime() < deadline) {
                android.os.SystemClock.sleep(50)
            }
            assertTrue("Expected a two-capture review notification", posted())
        } finally {
            notifications.cancel()
            prefs.edit().clear().commit()
        }
    }
}
