package com.memento.app

import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import com.memento.app.ui.brand.OpeningHourglass
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.test.platform.app.InstrumentationRegistry
import com.memento.app.ui.brand.OpeningSequenceOverlay
import com.memento.app.ui.theme.MementoTheme
import com.memento.data.ThemeMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.File

class OpeningPanelTest {
    @get:Rule val compose = createComposeRule()

    @Test fun lightOpening() = checkOpening(ThemeMode.LIGHT, 0xFFF6F5EF, 0xFF222220)
    @Test fun darkOpening() = checkOpening(ThemeMode.DARK, 0xFF141412, 0xFFF6F5EF)

    @Test fun sandMovesOnlyWhenEnabled() {
        compose.mainClock.autoAdvance = false
        val reduced = androidx.compose.runtime.mutableStateOf(false)
        compose.setContent { OpeningHourglass(reduced.value) }
        val logo = compose.onNodeWithContentDescription("Memento logo")
        fun frameAfter(ms: Long): android.graphics.Bitmap {
            compose.mainClock.advanceTimeBy(ms)
            return logo.captureToImage().asAndroidBitmap()
        }
        val falling = frameAfter(500)
        val settled = frameAfter(950)
        assertTrue(!falling.sameAs(settled))
        reduced.value = true
        val still = frameAfter(100)
        assertTrue(still.sameAs(frameAfter(900)))
    }

    private fun checkOpening(mode: ThemeMode, canvas: Long, panel: Long) {
        var dismissed = false
        compose.setContent {
            MementoTheme(mode, reducedMotionOverride = true) {
                OpeningSequenceOverlay(onOpenLibrary = { dismissed = true })
            }
        }
        val overlay = compose.onNodeWithTag("opening_sequence_overlay")
        val bitmap = overlay.captureToImage().asAndroidBitmap()
        val button = compose.onNodeWithTag("opening_enter_button")
        val y = button.fetchSemanticsNode().boundsInRoot.center.y.toInt()
        assertEquals(canvas.toInt(), bitmap.getPixel(5, bitmap.height / 3))
        assertEquals(panel.toInt(), bitmap.getPixel(5, y))
        assertEquals(panel.toInt(), bitmap.getPixel(bitmap.width - 6, y))
        if (InstrumentationRegistry.getArguments().getString("captureScreenshots") == "true") {
            val dir = InstrumentationRegistry.getInstrumentation().targetContext.filesDir
            File(dir, "opening-$mode.png").outputStream().use {
                assertTrue(bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it))
            }
        }
        compose.mainClock.advanceTimeBy(3500)
        button.assertIsNotEnabled()
        compose.runOnIdle { assertTrue(!dismissed) }
        compose.enterAfterDelay()
        compose.runOnIdle { assertTrue(dismissed) }
    }
}
