package com.memento.app.ui.brand

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Isolated replaceable temporary logo contract (DESIGN.md v2.0.0 §1.2 & §7.2).
 *
 * - Coordinate space: 64x64 logical square scaled uniformly to [size].
 * - Monochrome strokes adapt automatically between Light and Dark themes.
 * - Optional [dotColor] allows the opening sequence's subtle warm-yellow accent dot.
 * - STATUS: Temporary placeholder pending owner replacement.
 */
@Composable
fun BrandLogoMark(
    tint: Color,
    modifier: Modifier = Modifier,
    size: Dp = 64.dp,
    primaryProgress: Float = 1f,
    secondaryProgress: Float = 1f,
    fillAlpha: Float = 1f,
    dotScale: Float = 1f,
    dotColor: Color = tint,
) {
    Canvas(
        modifier = modifier
            .size(size)
            .semantics {
                role = Role.Image
                contentDescription = "Memento logo (temporary placeholder)"
            },
    ) {
        val scale = this.size.minDimension / 64f
        val strokeWidth = 2f * scale

        if (primaryProgress > 0f) {
            val framePath = Path().apply {
                addRoundRect(
                    RoundRect(
                        left = 8f * scale,
                        top = 8f * scale,
                        right = 56f * scale,
                        bottom = 56f * scale,
                        cornerRadius = CornerRadius(14f * scale, 14f * scale),
                    ),
                )
            }
            val measure = PathMeasure().apply { setPath(framePath, forceClosed = false) }
            val segment = Path()
            measure.getSegment(0f, measure.length * primaryProgress.coerceIn(0f, 1f), segment, true)
            drawPath(
                path = segment,
                color = tint,
                style = Stroke(width = strokeWidth, cap = StrokeCap.Round, join = StrokeJoin.Round),
            )
        }

        if (secondaryProgress > 0f) {
            val arcPath = Path().apply {
                arcTo(
                    rect = Rect(18f * scale, 18f * scale, 46f * scale, 46f * scale),
                    startAngleDegrees = -90f,
                    sweepAngleDegrees = 270f,
                    forceMoveTo = true,
                )
            }
            val arcMeasure = PathMeasure().apply { setPath(arcPath, forceClosed = false) }
            val arcSegment = Path()
            arcMeasure.getSegment(0f, arcMeasure.length * secondaryProgress.coerceIn(0f, 1f), arcSegment, true)
            drawPath(
                path = arcSegment,
                color = tint,
                style = Stroke(width = strokeWidth, cap = StrokeCap.Round, join = StrokeJoin.Round),
            )
        }

        if (fillAlpha > 0f) {
            drawCircle(
                color = dotColor.copy(alpha = fillAlpha.coerceIn(0f, 1f) * dotColor.alpha),
                radius = 2.8f * scale * dotScale.coerceIn(0.1f, 1.5f),
                center = Offset(32f * scale, 32f * scale),
            )
        }
    }
}
