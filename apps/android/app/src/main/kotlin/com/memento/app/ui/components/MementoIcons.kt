package com.memento.app.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * Monochrome thin line vector icons (1.65dp–2.0dp stroke, rounded caps and joins)
 * matching `DESIGN.md` v2.0.0.
 * Zero emojis and zero decorative diamonds.
 */
object MementoIcons {
    private fun strokeIcon(name: String, block: ImageVector.Builder.() -> Unit): ImageVector =
        ImageVector.Builder(
            name = name,
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).apply(block).build()

    private val stroke = SolidColor(Color.Black)

    val Library: ImageVector by lazy {
        strokeIcon("Library") {
            path(stroke = stroke, strokeLineWidth = 1.65f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(5.5f, 3.5f); lineTo(8.5f, 3.5f); quadTo(10.5f, 3.5f, 10.5f, 5.5f)
                lineTo(10.5f, 8.5f); quadTo(10.5f, 10.5f, 8.5f, 10.5f); lineTo(5.5f, 10.5f)
                quadTo(3.5f, 10.5f, 3.5f, 8.5f); lineTo(3.5f, 5.5f); quadTo(3.5f, 3.5f, 5.5f, 3.5f); close()

                moveTo(15.5f, 3.5f); lineTo(18.5f, 3.5f); quadTo(20.5f, 3.5f, 20.5f, 5.5f)
                lineTo(20.5f, 8.5f); quadTo(20.5f, 10.5f, 18.5f, 10.5f); lineTo(15.5f, 10.5f)
                quadTo(13.5f, 10.5f, 13.5f, 8.5f); lineTo(13.5f, 5.5f); quadTo(13.5f, 3.5f, 15.5f, 3.5f); close()

                moveTo(5.5f, 13.5f); lineTo(8.5f, 13.5f); quadTo(10.5f, 13.5f, 10.5f, 15.5f)
                lineTo(10.5f, 18.5f); quadTo(10.5f, 20.5f, 8.5f, 20.5f); lineTo(5.5f, 20.5f)
                quadTo(3.5f, 20.5f, 3.5f, 18.5f); lineTo(3.5f, 15.5f); quadTo(3.5f, 13.5f, 5.5f, 13.5f); close()

                moveTo(15.5f, 13.5f); lineTo(18.5f, 13.5f); quadTo(20.5f, 13.5f, 20.5f, 15.5f)
                lineTo(20.5f, 18.5f); quadTo(20.5f, 20.5f, 18.5f, 20.5f); lineTo(15.5f, 20.5f)
                quadTo(13.5f, 20.5f, 13.5f, 18.5f); lineTo(13.5f, 15.5f); quadTo(13.5f, 13.5f, 15.5f, 13.5f); close()
            }
        }
    }

    val Timeline: ImageVector by lazy {
        strokeIcon("Timeline") {
            path(stroke = stroke, strokeLineWidth = 1.65f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(6.5f, 5.5f); lineTo(17.5f, 5.5f); quadTo(20.5f, 5.5f, 20.5f, 8.5f)
                lineTo(20.5f, 17.5f); quadTo(20.5f, 20.5f, 17.5f, 20.5f); lineTo(6.5f, 20.5f)
                quadTo(3.5f, 20.5f, 3.5f, 17.5f); lineTo(3.5f, 8.5f); quadTo(3.5f, 5.5f, 6.5f, 5.5f); close()
                moveTo(8f, 3f); lineTo(8f, 7f)
                moveTo(16f, 3f); lineTo(16f, 7f)
                moveTo(3.5f, 10.5f); lineTo(20.5f, 10.5f)
            }
        }
    }

    val Review: ImageVector by lazy {
        strokeIcon("Review") {
            path(stroke = stroke, strokeLineWidth = 1.65f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(8f, 4f); lineTo(16f, 4f); quadTo(20f, 4f, 20f, 8f)
                lineTo(20f, 16f); quadTo(20f, 20f, 16f, 20f); lineTo(8f, 20f)
                quadTo(4f, 20f, 4f, 16f); lineTo(4f, 8f); quadTo(4f, 4f, 8f, 4f); close()
                moveTo(8.5f, 12.2f); lineTo(10.8f, 14.5f); lineTo(15.6f, 9.5f)
            }
        }
    }

    val Devices: ImageVector by lazy {
        strokeIcon("Devices") {
            path(stroke = stroke, strokeLineWidth = 1.65f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(9f, 3f); lineTo(15f, 3f); quadTo(17.5f, 3f, 17.5f, 5.5f)
                lineTo(17.5f, 18.5f); quadTo(17.5f, 21f, 15f, 21f); lineTo(9f, 21f)
                quadTo(6.5f, 21f, 6.5f, 18.5f); lineTo(6.5f, 5.5f); quadTo(6.5f, 3f, 9f, 3f); close()
                moveTo(10.5f, 17.5f); lineTo(13.5f, 17.5f)
            }
        }
    }

    val Settings: ImageVector by lazy {
        strokeIcon("Settings") {
            path(stroke = stroke, strokeLineWidth = 1.65f, strokeLineCap = StrokeCap.Round) {
                moveTo(4f, 7f); lineTo(20f, 7f)
                moveTo(4f, 12f); lineTo(20f, 12f)
                moveTo(4f, 17f); lineTo(20f, 17f)
            }
            path(fill = stroke) {
                moveTo(10.9f, 7f); arcTo(1.9f, 1.9f, 0f, true, true, 7.1f, 7f)
                arcTo(1.9f, 1.9f, 0f, true, true, 10.9f, 7f); close()
                moveTo(16.9f, 12f); arcTo(1.9f, 1.9f, 0f, true, true, 13.1f, 12f)
                arcTo(1.9f, 1.9f, 0f, true, true, 16.9f, 12f); close()
                moveTo(12.4f, 17f); arcTo(1.9f, 1.9f, 0f, true, true, 8.6f, 17f)
                arcTo(1.9f, 1.9f, 0f, true, true, 12.4f, 17f); close()
            }
        }
    }

    val AlertCircle: ImageVector by lazy {
        strokeIcon("AlertCircle") {
            path(stroke = stroke, strokeLineWidth = 2.0f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(21f, 12f); arcTo(9f, 9f, 0f, true, true, 3f, 12f)
                arcTo(9f, 9f, 0f, true, true, 21f, 12f); close()
                moveTo(12f, 7.4f); lineTo(12f, 13.2f)
            }
            path(fill = stroke) {
                moveTo(13.1f, 16.4f); arcTo(1.1f, 1.1f, 0f, true, true, 10.9f, 16.4f)
                arcTo(1.1f, 1.1f, 0f, true, true, 13.1f, 16.4f); close()
            }
        }
    }

    val Search: ImageVector by lazy {
        strokeIcon("Search") {
            path(stroke = stroke, strokeLineWidth = 1.65f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(17.5f, 11f); arcTo(6.5f, 6.5f, 0f, true, true, 4.5f, 11f)
                arcTo(6.5f, 6.5f, 0f, true, true, 17.5f, 11f); close()
                moveTo(16f, 16f); lineTo(20f, 20f)
            }
        }
    }

    val Plus: ImageVector by lazy {
        strokeIcon("Plus") {
            path(stroke = stroke, strokeLineWidth = 1.65f, strokeLineCap = StrokeCap.Round) {
                moveTo(12f, 6f); lineTo(12f, 18f)
                moveTo(6f, 12f); lineTo(18f, 12f)
            }
        }
    }

    val Close: ImageVector by lazy {
        strokeIcon("Close") {
            path(stroke = stroke, strokeLineWidth = 1.65f, strokeLineCap = StrokeCap.Round) {
                moveTo(6.5f, 6.5f); lineTo(17.5f, 17.5f)
                moveTo(17.5f, 6.5f); lineTo(6.5f, 17.5f)
            }
        }
    }

    val ChevronLeft: ImageVector by lazy {
        strokeIcon("ChevronLeft") {
            path(stroke = stroke, strokeLineWidth = 1.65f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(14.5f, 6f); lineTo(8.5f, 12f); lineTo(14.5f, 18f)
            }
        }
    }

    val ChevronRight: ImageVector by lazy {
        strokeIcon("ChevronRight") {
            path(stroke = stroke, strokeLineWidth = 1.65f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(9.5f, 6f); lineTo(15.5f, 12f); lineTo(9.5f, 18f)
            }
        }
    }

    val Lock: ImageVector by lazy {
        strokeIcon("Lock") {
            path(stroke = stroke, strokeLineWidth = 1.65f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(8f, 10.5f); lineTo(16f, 10.5f); quadTo(18.5f, 10.5f, 18.5f, 13f)
                lineTo(18.5f, 17.5f); quadTo(18.5f, 20f, 16f, 20f); lineTo(8f, 20f)
                quadTo(5.5f, 20f, 5.5f, 17.5f); lineTo(5.5f, 13f); quadTo(5.5f, 10.5f, 8f, 10.5f); close()
                moveTo(8.5f, 10.5f); lineTo(8.5f, 7.8f)
                arcTo(3.5f, 3.5f, 0f, false, true, 15.5f, 7.8f); lineTo(15.5f, 10.5f)
            }
        }
    }

    val Shield: ImageVector by lazy {
        strokeIcon("Shield") {
            path(stroke = stroke, strokeLineWidth = 1.65f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(12f, 3f); lineTo(19.5f, 6f); lineTo(19.5f, 11.5f)
                curveTo(19.5f, 16.1f, 16.4f, 19.5f, 12f, 21f)
                curveTo(7.6f, 19.5f, 4.5f, 16.1f, 4.5f, 11.5f)
                lineTo(4.5f, 6f); close()
                moveTo(9f, 12.2f); lineTo(11f, 14.2f); lineTo(15f, 10f)
            }
        }
    }

    val Clock: ImageVector by lazy {
        strokeIcon("Clock") {
            path(stroke = stroke, strokeLineWidth = 1.65f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(20.5f, 12f); arcTo(8.5f, 8.5f, 0f, true, true, 3.5f, 12f)
                arcTo(8.5f, 8.5f, 0f, true, true, 20.5f, 12f); close()
                moveTo(12f, 7.5f); lineTo(12f, 12f); lineTo(15f, 14f)
            }
        }
    }

    val Sync: ImageVector by lazy {
        strokeIcon("Sync") {
            path(stroke = stroke, strokeLineWidth = 1.65f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(20f, 7f); lineTo(20f, 12f); lineTo(15f, 12f)
                moveTo(4f, 17f); lineTo(4f, 12f); lineTo(9f, 12f)
                moveTo(6.4f, 9f); arcTo(7f, 7f, 0f, false, true, 18f, 7f); lineTo(20f, 12f)
                moveTo(17.6f, 15f); arcTo(7f, 7f, 0f, false, true, 6f, 17f); lineTo(4f, 12f)
            }
        }
    }

    val Moon: ImageVector by lazy {
        strokeIcon("Moon") {
            path(stroke = stroke, strokeLineWidth = 1.65f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(20f, 14.5f); arcTo(8.2f, 8.2f, 0f, true, true, 9.5f, 4f)
                arcTo(6.4f, 6.4f, 0f, false, false, 20f, 14.5f); close()
            }
        }
    }

    val Sun: ImageVector by lazy {
        strokeIcon("Sun") {
            path(stroke = stroke, strokeLineWidth = 1.65f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(16f, 12f); arcTo(4f, 4f, 0f, true, true, 8f, 12f)
                arcTo(4f, 4f, 0f, true, true, 16f, 12f); close()
                moveTo(12f, 3f); lineTo(12f, 5f)
                moveTo(12f, 19f); lineTo(12f, 21f)
                moveTo(3f, 12f); lineTo(5f, 12f)
                moveTo(19f, 12f); lineTo(21f, 12f)
                moveTo(5.6f, 5.6f); lineTo(7f, 7f)
                moveTo(17f, 17f); lineTo(18.4f, 18.4f)
                moveTo(5.6f, 18.4f); lineTo(7f, 17f)
                moveTo(17f, 7f); lineTo(18.4f, 5.6f)
            }
        }
    }

    val Globe: ImageVector by lazy {
        strokeIcon("Globe") {
            path(stroke = stroke, strokeLineWidth = 1.65f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(20.5f, 12f); arcTo(8.5f, 8.5f, 0f, true, true, 3.5f, 12f)
                arcTo(8.5f, 8.5f, 0f, true, true, 20.5f, 12f); close()
                moveTo(3.5f, 12f); lineTo(20.5f, 12f)
            }
        }
    }

    val Image: ImageVector by lazy {
        strokeIcon("Image") {
            path(stroke = stroke, strokeLineWidth = 1.65f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(6.5f, 4.5f); lineTo(17.5f, 4.5f); quadTo(20.5f, 4.5f, 20.5f, 7.5f)
                lineTo(20.5f, 16.5f); quadTo(20.5f, 19.5f, 17.5f, 19.5f); lineTo(6.5f, 19.5f)
                quadTo(3.5f, 19.5f, 3.5f, 16.5f); lineTo(3.5f, 7.5f); quadTo(3.5f, 4.5f, 6.5f, 4.5f); close()
                moveTo(20.5f, 15.5f); lineTo(16f, 11f); lineTo(9f, 18f)
            }
            path(fill = stroke) {
                moveTo(10f, 9.5f); arcTo(1.5f, 1.5f, 0f, true, true, 7f, 9.5f)
                arcTo(1.5f, 1.5f, 0f, true, true, 10f, 9.5f); close()
            }
        }
    }

    val Folder: ImageVector by lazy {
        strokeIcon("Folder") {
            path(stroke = stroke, strokeLineWidth = 1.65f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(5.5f, 5.5f); lineTo(9.5f, 5.5f); lineTo(11.5f, 7.5f); lineTo(18.5f, 7.5f)
                quadTo(20.5f, 7.5f, 20.5f, 9.5f); lineTo(20.5f, 17.5f)
                quadTo(20.5f, 19.5f, 18.5f, 19.5f); lineTo(5.5f, 19.5f)
                quadTo(3.5f, 19.5f, 3.5f, 17.5f); lineTo(3.5f, 7.5f)
                quadTo(3.5f, 5.5f, 5.5f, 5.5f); close()
            }
        }
    }

    val Replay: ImageVector by lazy {
        strokeIcon("Replay") {
            path(stroke = stroke, strokeLineWidth = 1.65f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(4.5f, 12f); arcTo(7.5f, 7.5f, 0f, true, true, 6.7f, 17.3f)
                moveTo(4.5f, 7f); lineTo(4.5f, 12f); lineTo(9.5f, 12f)
            }
        }
    }

    val Play: ImageVector by lazy {
        strokeIcon("Play") {
            path(fill = stroke) {
                moveTo(8f, 6.5f); lineTo(18f, 12f); lineTo(8f, 17.5f); close()
            }
        }
    }

    val Check: ImageVector by lazy {
        strokeIcon("Check") {
            path(stroke = stroke, strokeLineWidth = 1.75f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(5f, 12.5f); lineTo(9.2f, 16.7f); lineTo(19f, 7f)
            }
        }
    }

    val EyeOff: ImageVector by lazy {
        strokeIcon("EyeOff") {
            path(stroke = stroke, strokeLineWidth = 1.65f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(3.5f, 3.5f); lineTo(20.5f, 20.5f)
                moveTo(10.5f, 10.6f); arcTo(2.3f, 2.3f, 0f, false, false, 13.5f, 13.6f)
                moveTo(6.6f, 6.8f); arcTo(10.7f, 10.7f, 0f, false, false, 2.5f, 12f)
                quadTo(6.5f, 18f, 12f, 18f); quadTo(14.8f, 18f, 17f, 16.8f)
                moveTo(14.3f, 6.3f); arcTo(10.7f, 10.7f, 0f, false, true, 21.5f, 12f)
                quadTo(20.3f, 14f, 19f, 15.3f)
            }
        }
    }
}
