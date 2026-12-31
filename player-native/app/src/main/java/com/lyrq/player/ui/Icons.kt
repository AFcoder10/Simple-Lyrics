package com.lyrq.player.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * Lightweight vector icons so Phase 3 stays lean without pulling material-icons-extended.
 */
object AppIcons {
    val Home: ImageVector by lazy {
        icon("Home") {
            path(fill = SolidColor(Color.White)) {
                moveTo(12f, 3f)
                lineTo(4f, 10f)
                verticalLineTo(20f)
                horizontalLineTo(9.5f)
                verticalLineTo(14f)
                horizontalLineTo(14.5f)
                verticalLineTo(20f)
                horizontalLineTo(20f)
                verticalLineTo(10f)
                close()
            }
        }
    }

    val Search: ImageVector by lazy {
        icon("Search") {
            path(stroke = SolidColor(Color.White), strokeLineWidth = 2.1f, strokeLineCap = StrokeCap.Round) {
                moveTo(11f, 4.5f)
                arcToRelative(6.5f, 6.5f, 0f, true, false, 0f, 13f)
                arcToRelative(6.5f, 6.5f, 0f, true, false, 0f, -13f)
                moveTo(16f, 16f)
                lineTo(20f, 20f)
            }
        }
    }

    val Library: ImageVector by lazy {
        icon("Library") {
            path(stroke = SolidColor(Color.White), strokeLineWidth = 2f, strokeLineCap = StrokeCap.Round) {
                moveTo(5f, 5f); lineTo(5f, 19f)
                moveTo(10f, 5f); lineTo(10f, 19f)
                moveTo(15f, 5.5f); lineTo(19f, 18.5f)
            }
        }
    }

    val Play: ImageVector by lazy {
        icon("Play") {
            path(fill = SolidColor(Color.White)) {
                moveTo(7f, 5f)
                lineTo(19f, 12f)
                lineTo(7f, 19f)
                close()
            }
        }
    }

    val Pause: ImageVector by lazy {
        icon("Pause") {
            path(fill = SolidColor(Color.White)) {
                moveTo(6.5f, 5f); lineTo(10.5f, 5f); lineTo(10.5f, 19f); lineTo(6.5f, 19f); close()
                moveTo(13.5f, 5f); lineTo(17.5f, 5f); lineTo(17.5f, 19f); lineTo(13.5f, 19f); close()
            }
        }
    }

    val SkipNext: ImageVector by lazy {
        icon("SkipNext") {
            path(fill = SolidColor(Color.White)) {
                moveTo(6f, 6f); lineTo(15f, 12f); lineTo(6f, 18f); close()
                moveTo(16.5f, 6f); lineTo(19f, 6f); lineTo(19f, 18f); lineTo(16.5f, 18f); close()
            }
        }
    }

    val SkipPrev: ImageVector by lazy {
        icon("SkipPrev") {
            path(fill = SolidColor(Color.White)) {
                moveTo(18f, 6f); lineTo(9f, 12f); lineTo(18f, 18f); close()
                moveTo(5f, 6f); lineTo(7.5f, 6f); lineTo(7.5f, 18f); lineTo(5f, 18f); close()
            }
        }
    }

    val Shuffle: ImageVector by lazy {
        icon("Shuffle") {
            path(stroke = SolidColor(Color.White), strokeLineWidth = 1.9f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(4f, 7f); lineTo(8f, 7f); lineTo(15f, 17f); lineTo(20f, 17f)
                moveTo(17.5f, 14.5f); lineTo(20f, 17f); lineTo(17.5f, 19.5f)
                moveTo(4f, 17f); lineTo(8f, 17f); lineTo(10.3f, 13.7f)
                moveTo(13.4f, 9.3f); lineTo(15f, 7f); lineTo(20f, 7f)
                moveTo(17.5f, 4.5f); lineTo(20f, 7f); lineTo(17.5f, 9.5f)
            }
        }
    }

    val Repeat: ImageVector by lazy {
        icon("Repeat") {
            path(stroke = SolidColor(Color.White), strokeLineWidth = 1.9f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(17f, 4.5f); lineTo(20f, 7.5f); lineTo(17f, 10.5f)
                moveTo(4f, 12f); verticalLineTo(9.5f); quadTo(4f, 7.5f, 6.5f, 7.5f); lineTo(20f, 7.5f)
                moveTo(7f, 19.5f); lineTo(4f, 16.5f); lineTo(7f, 13.5f)
                moveTo(20f, 12f); verticalLineTo(14.5f); quadTo(20f, 16.5f, 17.5f, 16.5f); lineTo(4f, 16.5f)
            }
        }
    }

    val Queue: ImageVector by lazy {
        icon("Queue") {
            path(stroke = SolidColor(Color.White), strokeLineWidth = 2f, strokeLineCap = StrokeCap.Round) {
                moveTo(4f, 7f); lineTo(16f, 7f)
                moveTo(4f, 12f); lineTo(16f, 12f)
                moveTo(4f, 17f); lineTo(12f, 17f)
                moveTo(18f, 14f); lineTo(18f, 20f)
                moveTo(15f, 17f); lineTo(21f, 17f)
            }
        }
    }

    val MoreVert: ImageVector by lazy {
        icon("MoreVert") {
            path(fill = SolidColor(Color.White)) {
                moveTo(12f, 5f); arcToRelative(1.6f, 1.6f, 0f, true, false, 0f, 3.2f); arcToRelative(1.6f, 1.6f, 0f, true, false, 0f, -3.2f)
                moveTo(12f, 10.4f); arcToRelative(1.6f, 1.6f, 0f, true, false, 0f, 3.2f); arcToRelative(1.6f, 1.6f, 0f, true, false, 0f, -3.2f)
                moveTo(12f, 15.8f); arcToRelative(1.6f, 1.6f, 0f, true, false, 0f, 3.2f); arcToRelative(1.6f, 1.6f, 0f, true, false, 0f, -3.2f)
            }
        }
    }

    val Back: ImageVector by lazy {
        icon("Back") {
            path(stroke = SolidColor(Color.White), strokeLineWidth = 2.2f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(15f, 5f); lineTo(8f, 12f); lineTo(15f, 19f)
            }
        }
    }

    val Close: ImageVector by lazy {
        icon("Close") {
            path(stroke = SolidColor(Color.White), strokeLineWidth = 2.1f, strokeLineCap = StrokeCap.Round) {
                moveTo(6f, 6f); lineTo(18f, 18f)
                moveTo(18f, 6f); lineTo(6f, 18f)
            }
        }
    }

    val Settings: ImageVector by lazy {
        icon("Settings") {
            path(stroke = SolidColor(Color.White), strokeLineWidth = 1.9f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(12f, 8.8f)
                arcToRelative(3.2f, 3.2f, 0f, true, false, 0f, 6.4f)
                arcToRelative(3.2f, 3.2f, 0f, true, false, 0f, -6.4f)
                moveTo(12f, 3.5f); lineTo(12f, 5.5f)
                moveTo(12f, 18.5f); lineTo(12f, 20.5f)
                moveTo(3.5f, 12f); lineTo(5.5f, 12f)
                moveTo(18.5f, 12f); lineTo(20.5f, 12f)
                moveTo(6f, 6f); lineTo(7.4f, 7.4f)
                moveTo(16.6f, 16.6f); lineTo(18f, 18f)
                moveTo(18f, 6f); lineTo(16.6f, 7.4f)
                moveTo(7.4f, 16.6f); lineTo(6f, 18f)
            }
        }
    }

    val MusicNote: ImageVector by lazy {
        icon("MusicNote") {
            path(fill = SolidColor(Color.White)) {
                moveTo(10f, 16.5f)
                arcToRelative(2.8f, 2.3f, 0f, true, false, -0.01f, 0.01f)
                close()
                moveTo(12f, 16.5f)
                verticalLineTo(5f)
                lineTo(18f, 4f)
                verticalLineTo(7f)
                lineTo(13.8f, 7.7f)
                verticalLineTo(16.5f)
                close()
            }
        }
    }

    val ArrowUp: ImageVector by lazy {
        icon("ArrowUp") {
            path(stroke = SolidColor(Color.White), strokeLineWidth = 2f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(7f, 14f); lineTo(12f, 9f); lineTo(17f, 14f)
            }
        }
    }

    val ArrowDown: ImageVector by lazy {
        icon("ArrowDown") {
            path(stroke = SolidColor(Color.White), strokeLineWidth = 2f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(7f, 10f); lineTo(12f, 15f); lineTo(17f, 10f)
            }
        }
    }

    val ChevronDown: ImageVector by lazy { ArrowDown }

    val HeartOutline: ImageVector by lazy {
        icon("HeartOutline") {
            path(stroke = SolidColor(Color.White), strokeLineWidth = 1.9f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(12f, 20f)
                curveTo(12f, 20f, 4.5f, 15.2f, 4.5f, 9.6f)
                curveTo(4.5f, 7.1f, 6.4f, 5.2f, 8.8f, 5.2f)
                curveTo(10.3f, 5.2f, 11.4f, 6.0f, 12f, 7.0f)
                curveTo(12.6f, 6.0f, 13.7f, 5.2f, 15.2f, 5.2f)
                curveTo(17.6f, 5.2f, 19.5f, 7.1f, 19.5f, 9.6f)
                curveTo(19.5f, 15.2f, 12f, 20f, 12f, 20f)
                close()
            }
        }
    }

    val HeartFilled: ImageVector by lazy {
        icon("HeartFilled") {
            path(fill = SolidColor(Color.White)) {
                moveTo(12f, 20f)
                curveTo(12f, 20f, 4.5f, 15.2f, 4.5f, 9.6f)
                curveTo(4.5f, 7.1f, 6.4f, 5.2f, 8.8f, 5.2f)
                curveTo(10.3f, 5.2f, 11.4f, 6.0f, 12f, 7.0f)
                curveTo(12.6f, 6.0f, 13.7f, 5.2f, 15.2f, 5.2f)
                curveTo(17.6f, 5.2f, 19.5f, 7.1f, 19.5f, 9.6f)
                curveTo(19.5f, 15.2f, 12f, 20f, 12f, 20f)
                close()
            }
        }
    }

    val Download: ImageVector by lazy {
        icon("Download") {
            path(stroke = SolidColor(Color.White), strokeLineWidth = 1.9f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(12f, 4f); lineTo(12f, 15f)
                moveTo(7.5f, 10.5f); lineTo(12f, 15f); lineTo(16.5f, 10.5f)
                moveTo(5f, 19.5f); lineTo(19f, 19.5f)
            }
        }
    }

    val Check: ImageVector by lazy {
        icon("Check") {
            path(stroke = SolidColor(Color.White), strokeLineWidth = 2.1f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(5f, 12.5f); lineTo(9.8f, 17.2f); lineTo(19f, 7.5f)
            }
        }
    }

    val Plus: ImageVector by lazy {
        icon("Plus") {
            path(stroke = SolidColor(Color.White), strokeLineWidth = 2.1f, strokeLineCap = StrokeCap.Round) {
                moveTo(12f, 5f); lineTo(12f, 19f)
                moveTo(5f, 12f); lineTo(19f, 12f)
            }
        }
    }

    private inline fun icon(name: String, block: ImageVector.Builder.() -> Unit): ImageVector =
        ImageVector.Builder(
            name = name,
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).apply(block).build()
}
