package com.memento.app.ui.brand

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.withSaveLayer
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.toIntSize
import com.memento.app.R
import com.memento.app.ui.theme.MementoTheme

@Composable
internal fun OpeningHourglass(reducedMotion: Boolean) {
    val frame = ImageBitmap.imageResource(R.drawable.memento_logo_frame)
    val top = ImageBitmap.imageResource(R.drawable.memento_logo_sand_top)
    val drop = ImageBitmap.imageResource(R.drawable.memento_logo_droplet)
    val bottom = ImageBitmap.imageResource(R.drawable.memento_logo_sand_bottom)
    val cavity = ImageBitmap.imageResource(R.drawable.memento_logo_lower_cavity)
    val tint = ColorFilter.tint(MementoTheme.colors.ink)
    val paint = remember { Paint() }
    val cycle = if (reducedMotion) null else {
        rememberInfiniteTransition(label = "Hourglass").animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(tween(2400, easing = LinearEasing)),
            label = "Sand transfer",
        )
    }

    Canvas(Modifier.size(64.dp).semantics { contentDescription = "Memento logo" }) {
        val phase = cycle?.value ?: 0f
        val bounds = size.toIntSize()
        drawImage(top, dstSize = bounds)
        // Positions are fractions of the common square artwork, matching the web layers.
        if (reducedMotion) {
            drawImage(drop, dstSize = bounds)
        } else if (phase < 0.55f) {
            val fall = ((phase - 0.16f) / 0.31f).coerceIn(0f, 1f)
            val alpha = minOf(phase / 0.16f, (0.55f - phase) / 0.08f, 1f)
            translate(top = size.height * (-0.055f + 0.095f * fall * fall)) {
                scale(1.3f, Offset(size.width * 0.8042f, size.height * 0.7458f)) {
                    drawImage(drop, dstSize = bounds, alpha = alpha)
                }
            }
        }
        val rise = minOf((phase - 0.46f) / 0.13f, (1f - phase) / 0.41f).coerceIn(0f, 1f)
        drawContext.canvas.withSaveLayer(Rect(Offset.Zero, size), paint) {
            scale(1f, 1f + 0.24f * rise, Offset(center.x, size.height * 0.8986f)) {
                drawImage(bottom, dstSize = bounds)
            }
            drawImage(cavity, dstSize = bounds, blendMode = BlendMode.DstIn)
        }
        drawImage(frame, dstSize = bounds, colorFilter = tint)
    }
}
