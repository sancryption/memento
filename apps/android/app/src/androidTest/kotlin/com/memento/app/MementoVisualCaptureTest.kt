package com.memento.app

import android.content.ContentValues
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.memento.data.MediaRepository
import com.memento.data.db.MementoDatabase
import com.memento.domain.ExpirationPreset
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.FileOutputStream
import java.time.Instant
import java.util.UUID

/**
 * Captures unobstructed runtime screenshots and opening animation frames directly from the live
 * emulator UI using UiAutomation. Activates only when `-e captureScreenshots true` is passed.
 * Uses only disposable synthetic images created in MediaStore and cleaned up in [tearDown].
 */
@RunWith(AndroidJUnit4::class)
class MementoVisualCaptureTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<MainActivity>()

    private val insertedUris = mutableListOf<Uri>()

    @After
    fun tearDown() {
        val resolver = InstrumentationRegistry.getInstrumentation().targetContext.contentResolver
        for (uri in insertedUris) {
            runCatching { resolver.delete(uri, null, null) }
        }
        insertedUris.clear()
    }

    private fun saveShot(name: String) {
        composeRule.waitForIdle()
        val uiAuto = InstrumentationRegistry.getInstrumentation().uiAutomation
        val bitmap = uiAuto.takeScreenshot() ?: return
        val dir = File(
            InstrumentationRegistry.getInstrumentation().targetContext.getExternalFilesDir(null),
            "screenshots",
        )
        dir.mkdirs()
        FileOutputStream(File(dir, "$name.png")).use { out ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
        bitmap.recycle()
    }

    private fun seedSyntheticMedia(): List<String> {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val resolver = context.contentResolver
        val palette = listOf(
            Triple("receipt_studio_01.png", Color.rgb(218, 210, 200), "RECEIPT"),
            Triple("screenshot_notes_02.png", Color.rgb(198, 206, 212), "SCREENSHOT"),
            Triple("whiteboard_plan_03.png", Color.rgb(206, 198, 190), "BOARD"),
            Triple("temp_ticket_04.png", Color.rgb(220, 214, 204), "TICKET"),
            Triple("draft_sketch_05.png", Color.rgb(188, 186, 182), "DRAFT"),
            Triple("parcel_label_06.png", Color.rgb(204, 212, 202), "PARCEL"),
        )
        val createdNames = mutableListOf<String>()
        palette.forEachIndexed { idx, (name, bg, label) ->
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, name)
                put(MediaStore.Images.Media.MIME_TYPE, "image/png")
                put(MediaStore.Images.Media.RELATIVE_PATH, "${Environment.DIRECTORY_PICTURES}/MementoSynthetic")
                put(MediaStore.Images.Media.IS_PENDING, 1)
            }
            val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values) ?: return@forEachIndexed
            insertedUris.add(uri)
            val w = if (idx % 2 == 0) 640 else 480
            val h = if (idx % 2 == 0) 480 else 600
            val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bmp)
            canvas.drawColor(bg)
            val linePaint = Paint().apply {
                color = Color.argb(60, 13, 13, 13)
                strokeWidth = 3f
            }
            canvas.drawLine(36f, h * 0.25f, w - 36f, h * 0.25f, linePaint)
            canvas.drawLine(36f, h * 0.78f, w - 36f, h * 0.78f, linePaint)
            val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.rgb(42, 40, 38)
                textSize = 36f
            }
            canvas.drawText(label, 38f, h * 0.52f, textPaint)
            resolver.openOutputStream(uri)?.use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
            bmp.recycle()
            resolver.update(uri, ContentValues().apply { put(MediaStore.Images.Media.IS_PENDING, 0) }, null, null)
            createdNames.add(name)
        }
        return createdNames
    }

    @Test
    fun captureAllApprovedScreensAndAnimationEvidence() {
        val enabled = InstrumentationRegistry.getArguments().getString("captureScreenshots") == "true"
        assumeTrue("Pass -e captureScreenshots true to run visual capture", enabled)

        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val db = MementoDatabase.getInstance(context)
        val repo = MediaRepository(db)

        // 1. Capture opening animation frames across the 8-step sequence
        if (composeRule.onAllNodesWithTag("opening_skip_button").fetchSemanticsNodes().isNotEmpty()) {
            Thread.sleep(250)
            saveShot("01_opening_early_strokes")
            Thread.sleep(700)
            saveShot("02_opening_mid_choreography")
            Thread.sleep(1150)
            saveShot("03_opening_settled")
            composeRule.onNodeWithTag("opening_skip_button").performClick()
            Thread.sleep(900)
        } else {
            // Replay from Settings so opening animation evidence is always captured
            composeRule.onNodeWithTag("nav_settings").performClick()
            composeRule.onNodeWithTag("settings_screen").performScrollToNode(hasTestTag("settings_replay_intro_button"))
            composeRule.onNodeWithTag("settings_replay_intro_button").performClick()
            Thread.sleep(250)
            saveShot("01_opening_early_strokes")
            Thread.sleep(700)
            saveShot("02_opening_mid_choreography")
            Thread.sleep(1150)
            saveShot("03_opening_settled")
            composeRule.onNodeWithTag("opening_skip_button").performClick()
            Thread.sleep(900)
        }

        // 2. Capture permission state (if not yet granted or after seeding)
        val capturePermissionDeniedOnly = InstrumentationRegistry.getArguments().getString("captureDeniedOnly") == "true"
        if (capturePermissionDeniedOnly) {
            composeRule.onNodeWithTag("nav_library").performClick()
            Thread.sleep(400)
            saveShot("14_library_permission_denied")
            return
        }

        // 3. Seed disposable synthetic media & trigger reconciliation + lifecycle states
        val names = seedSyntheticMedia()
        composeRule.onNodeWithTag("nav_devices").performClick()
        Thread.sleep(400)
        if (composeRule.onAllNodesWithText("Reconcile").fetchSemanticsNodes().isNotEmpty()) {
            composeRule.onNodeWithText("Reconcile").performClick()
            Thread.sleep(1800)
        }
        // Assign realistic synthetic lifecycle states (1 expired, 2 expiring soon, 1 kept forever)
        runBlocking {
            val all = db.observedMediaDao().getAllSnapshot()
            val now = Instant.now()
            all.firstOrNull { it.displayName == names.getOrNull(0) }?.let {
                repo.assignExpiration(it.id, ExpirationPreset.ONE_HOUR, "UTC", now = now.minusSeconds(7200))
                repo.refreshDueItems(nowMs = now.toEpochMilli())
            }
            all.firstOrNull { it.displayName == names.getOrNull(1) }?.let {
                repo.assignExpiration(it.id, ExpirationPreset.ONE_HOUR, "UTC", now = now)
            }
            all.firstOrNull { it.displayName == names.getOrNull(2) }?.let {
                repo.assignExpiration(it.id, ExpirationPreset.TOMORROW, "UTC", now = now)
            }
            all.firstOrNull { it.displayName == names.getOrNull(3) }?.let {
                repo.markKeepForever(it.id, now = now)
            }
        }
        Thread.sleep(800)

        // 4. Library (Light) — hero, collection index, gallery, inverted band
        composeRule.onNodeWithTag("nav_library").performClick()
        Thread.sleep(1000)
        saveShot("04_library_light_top")
        composeRule.onNodeWithTag("collection_row_review_queue").performClick()
        Thread.sleep(600)
        saveShot("05_library_collection_review_active")
        composeRule.onNodeWithTag("collection_row_all").performClick()
        Thread.sleep(600)
        composeRule.onNodeWithTag("library_screen").performScrollToIndex(4)
        Thread.sleep(1000)
        saveShot("06_library_gallery_light")
        composeRule.onNodeWithTag("library_screen").performScrollToIndex(6)
        Thread.sleep(800)
        saveShot("07_library_inverted_band_light")

        // 5. Media Preview & Expiration Sheet (Light)
        composeRule.onNodeWithTag("library_screen").performScrollToIndex(4)
        Thread.sleep(400)
        val firstTile = runBlocking { db.observedMediaDao().getAllSnapshot().firstOrNull()?.id }
        if (firstTile != null && composeRule.onAllNodesWithTag("gallery_tile_$firstTile").fetchSemanticsNodes().isNotEmpty()) {
            composeRule.onNodeWithTag("gallery_tile_$firstTile").performClick()
            Thread.sleep(500)
            saveShot("08_media_preview_light")
            val scheduleBtn = if (composeRule.onAllNodesWithText("Reschedule").fetchSemanticsNodes().isNotEmpty()) "Reschedule" else "Set expiration"
            if (composeRule.onAllNodesWithText(scheduleBtn).fetchSemanticsNodes().isNotEmpty()) {
                composeRule.onNodeWithText(scheduleBtn).performClick()
                Thread.sleep(400)
                saveShot("09_expiration_sheet_light")
                composeRule.onNodeWithText("Cancel").performClick()
                Thread.sleep(300)
            }
            if (composeRule.onAllNodesWithTag("preview_close_button").fetchSemanticsNodes().isNotEmpty()) {
                composeRule.onNodeWithTag("preview_close_button").performClick()
                Thread.sleep(300)
            }
        }

        // 6. Timeline & Calendar (Light)
        composeRule.onNodeWithTag("nav_timeline").performClick()
        Thread.sleep(500)
        saveShot("10_timeline_calendar_light")

        // 7. Cleanup Review (Light)
        composeRule.onNodeWithTag("nav_review").performClick()
        Thread.sleep(500)
        saveShot("11_cleanup_review_light")

        // 8. Devices (Light)
        composeRule.onNodeWithTag("nav_devices").performClick()
        Thread.sleep(500)
        saveShot("12_devices_light")

        // 9. Settings (Light)
        composeRule.onNodeWithTag("nav_settings").performClick()
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithTag("settings_screen").fetchSemanticsNodes().isNotEmpty()
        }
        Thread.sleep(600)
        saveShot("13_settings_light")

        // 10. Switch to Quiet Obsidian (Dark) and capture Library, Cleanup Review, Devices
        composeRule.onNodeWithText("Dark").performClick()
        Thread.sleep(600)
        composeRule.onNodeWithTag("nav_library").performClick()
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithTag("library_screen").fetchSemanticsNodes().isNotEmpty()
        }
        Thread.sleep(700)
        saveShot("15_library_dark")
        composeRule.onNodeWithTag("nav_review").performClick()
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithTag("cleanup_review_screen").fetchSemanticsNodes().isNotEmpty()
        }
        Thread.sleep(600)
        saveShot("16_cleanup_review_dark")
        composeRule.onNodeWithTag("nav_devices").performClick()
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithTag("devices_screen").fetchSemanticsNodes().isNotEmpty()
        }
        Thread.sleep(600)
        saveShot("17_devices_dark")

        // Restore Light mode cleanly
        composeRule.onNodeWithTag("nav_settings").performClick()
        Thread.sleep(300)
        composeRule.onNodeWithText("Light").performClick()
        Thread.sleep(300)
    }
}
