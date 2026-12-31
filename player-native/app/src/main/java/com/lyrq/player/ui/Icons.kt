package com.lyrq.player.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * Single-weight vector icon set styled to BitChord's monochrome minimal language.
 */
object AppIcons {
    val Home: ImageVector by lazy {
        icon("Home") {
            path(fill = SolidColor(Color.White)) {
                moveTo(12f, 3.2f)
                lineTo(4f, 10.1f)
                verticalLineTo(19.5f)
                quadTo(4f, 20.5f, 5f, 20.5f)
                horizontalLineTo(9.2f)
                verticalLineTo(14.5f)
                horizontalLineTo(14.8f)
                verticalLineTo(20.5f)
                horizontalLineTo(19f)
                quadTo(20f, 20.5f, 20f, 19.5f)
                verticalLineTo(10.1f)
                close()
            }
        }
    }

    val HomeOutline: ImageVector by lazy {
        icon("HomeOutline") {
            path(stroke = SolidColor(Color.White), strokeLineWidth = 1.85f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(4.2f, 10.2f)
                lineTo(12f, 3.6f)
                lineTo(19.8f, 10.2f)
                verticalLineTo(19f)
                quadTo(19.8f, 20f, 18.8f, 20f)
                horizontalLineTo(14.8f)
                verticalLineTo(14.2f)
                horizontalLineTo(9.2f)
                verticalLineTo(20f)
                horizontalLineTo(5.2f)
                quadTo(4.2f, 20f, 4.2f, 19f)
                close()
            }
        }
    }

    val Search: ImageVector by lazy {
        icon("Search") {
            path(stroke = SolidColor(Color.White), strokeLineWidth = 2.0f, strokeLineCap = StrokeCap.Round) {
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
            path(stroke = SolidColor(Color.White), strokeLineWidth = 1.95f, strokeLineCap = StrokeCap.Round) {
                moveTo(5f, 5f); lineTo(5f, 19f)
                moveTo(10f, 5f); lineTo(10f, 19f)
                moveTo(15f, 5.5f); lineTo(19.2f, 18.5f)
            }
        }
    }

    val Play: ImageVector by lazy {
        icon("Play") {
            path(fill = SolidColor(Color.White)) {
                moveTo(7.5f, 5f)
                lineTo(19f, 12f)
                lineTo(7.5f, 19f)
                close()
            }
        }
    }

    val Pause: ImageVector by lazy {
        icon("Pause") {
            path(fill = SolidColor(Color.White)) {
                moveTo(6.5f, 5f); lineTo(10.3f, 5f); lineTo(10.3f, 19f); lineTo(6.5f, 19f); close()
                moveTo(13.7f, 5f); lineTo(17.5f, 5f); lineTo(17.5f, 19f); lineTo(13.7f, 19f); close()
            }
        }
    }

    val SkipNext: ImageVector by lazy {
        icon("SkipNext") {
            path(fill = SolidColor(Color.White)) {
                moveTo(5.5f, 6f); lineTo(14.5f, 12f); lineTo(5.5f, 18f); close()
                moveTo(16f, 6f); lineTo(18.5f, 6f); lineTo(18.5f, 18f); lineTo(16f, 18f); close()
            }
        }
    }

    val SkipPrev: ImageVector by lazy {
        icon("SkipPrev") {
            path(fill = SolidColor(Color.White)) {
                moveTo(18.5f, 6f); lineTo(9.5f, 12f); lineTo(18.5f, 18f); close()
                moveTo(5.5f, 6f); lineTo(8f, 6f); lineTo(8f, 18f); lineTo(5.5f, 18f); close()
            }
        }
    }

    val Shuffle: ImageVector by lazy {
        icon("Shuffle") {
            path(stroke = SolidColor(Color.White), strokeLineWidth = 1.85f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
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
            path(stroke = SolidColor(Color.White), strokeLineWidth = 1.85f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(17f, 4.5f); lineTo(20f, 7.5f); lineTo(17f, 10.5f)
                moveTo(4f, 12f); verticalLineTo(9.5f); quadTo(4f, 7.5f, 6.5f, 7.5f); lineTo(20f, 7.5f)
                moveTo(7f, 19.5f); lineTo(4f, 16.5f); lineTo(7f, 13.5f)
                moveTo(20f, 12f); verticalLineTo(14.5f); quadTo(20f, 16.5f, 17.5f, 16.5f); lineTo(4f, 16.5f)
            }
        }
    }

    val Queue: ImageVector by lazy {
        icon("Queue") {
            path(stroke = SolidColor(Color.White), strokeLineWidth = 1.9f, strokeLineCap = StrokeCap.Round) {
                moveTo(4f, 7f); lineTo(16f, 7f)
                moveTo(4f, 12f); lineTo(16f, 12f)
                moveTo(4f, 17f); lineTo(11.5f, 17f)
                moveTo(18f, 14f); lineTo(18f, 20f)
                moveTo(15f, 17f); lineTo(21f, 17f)
            }
        }
    }

    val MoreVert: ImageVector by lazy {
        icon("MoreVert") {
            path(fill = SolidColor(Color.White)) {
                moveTo(12f, 5.2f); arcToRelative(1.5f, 1.5f, 0f, true, false, 0f, 3f); arcToRelative(1.5f, 1.5f, 0f, true, false, 0f, -3f)
                moveTo(12f, 10.5f); arcToRelative(1.5f, 1.5f, 0f, true, false, 0f, 3f); arcToRelative(1.5f, 1.5f, 0f, true, false, 0f, -3f)
                moveTo(12f, 15.8f); arcToRelative(1.5f, 1.5f, 0f, true, false, 0f, 3f); arcToRelative(1.5f, 1.5f, 0f, true, false, 0f, -3f)
            }
        }
    }

    val Back: ImageVector by lazy {
        icon("Back") {
            path(stroke = SolidColor(Color.White), strokeLineWidth = 2.1f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(15f, 5f); lineTo(8f, 12f); lineTo(15f, 19f)
            }
        }
    }

    val ChevronRight: ImageVector by lazy {
        icon("ChevronRight") {
            path(stroke = SolidColor(Color.White), strokeLineWidth = 1.9f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(9.5f, 6f); lineTo(15.5f, 12f); lineTo(9.5f, 18f)
            }
        }
    }

    val Close: ImageVector by lazy {
        icon("Close") {
            path(stroke = SolidColor(Color.White), strokeLineWidth = 2.0f, strokeLineCap = StrokeCap.Round) {
                moveTo(6.5f, 6.5f); lineTo(17.5f, 17.5f)
                moveTo(17.5f, 6.5f); lineTo(6.5f, 17.5f)
            }
        }
    }

    val Settings: ImageVector by lazy {
        icon("Settings") {
            path(stroke = SolidColor(Color.White), strokeLineWidth = 1.85f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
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
            path(stroke = SolidColor(Color.White), strokeLineWidth = 1.9f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(7f, 14f); lineTo(12f, 9f); lineTo(17f, 14f)
            }
        }
    }

    val ArrowDown: ImageVector by lazy {
        icon("ArrowDown") {
            path(stroke = SolidColor(Color.White), strokeLineWidth = 1.9f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(7f, 10f); lineTo(12f, 15f); lineTo(17f, 10f)
            }
        }
    }

    val ChevronDown: ImageVector by lazy { ArrowDown }

    val HeartOutline: ImageVector by lazy {
        icon("HeartOutline") {
            path(stroke = SolidColor(Color.White), strokeLineWidth = 1.85f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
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
            path(stroke = SolidColor(Color.White), strokeLineWidth = 1.85f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(12f, 4f); lineTo(12f, 15f)
                moveTo(7.5f, 10.5f); lineTo(12f, 15f); lineTo(16.5f, 10.5f)
                moveTo(5f, 19.5f); lineTo(19f, 19.5f)
            }
        }
    }

    val Check: ImageVector by lazy {
        icon("Check") {
            path(stroke = SolidColor(Color.White), strokeLineWidth = 2.0f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(5f, 12.5f); lineTo(9.8f, 17.2f); lineTo(19f, 7.5f)
            }
        }
    }

    val Plus: ImageVector by lazy {
        icon("Plus") {
            path(stroke = SolidColor(Color.White), strokeLineWidth = 2.0f, strokeLineCap = StrokeCap.Round) {
                moveTo(12f, 5f); lineTo(12f, 19f)
                moveTo(5f, 12f); lineTo(19f, 12f)
            }
        }
    }

    val Clock: ImageVector by lazy {
        icon("Clock") {
            path(stroke = SolidColor(Color.White), strokeLineWidth = 1.85f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(12f, 4f); arcToRelative(8f, 8f, 0f, true, false, 0f, 16f); arcToRelative(8f, 8f, 0f, true, false, 0f, -16f)
                moveTo(12f, 7.8f); lineTo(12f, 12.2f); lineTo(15f, 14f)
            }
        }
    }

    val Folder: ImageVector by lazy {
        icon("Folder") {
            path(stroke = SolidColor(Color.White), strokeLineWidth = 1.85f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(4f, 7.5f); quadTo(4f, 6f, 5.5f, 6f); lineTo(10f, 6f); lineTo(12f, 8.5f)
                lineTo(18.5f, 8.5f); quadTo(20f, 8.5f, 20f, 10f); lineTo(20f, 17f)
                quadTo(20f, 18.5f, 18.5f, 18.5f); lineTo(5.5f, 18.5f); quadTo(4f, 18.5f, 4f, 17f); close()
            }
        }
    }

    val Sliders: ImageVector by lazy {
        icon("Sliders") {
            path(stroke = SolidColor(Color.White), strokeLineWidth = 1.85f, strokeLineCap = StrokeCap.Round) {
                moveTo(4f, 7f); lineTo(14f, 7f); moveTo(18f, 7f); lineTo(20f, 7f)
                moveTo(16f, 5f); arcToRelative(2f, 2f, 0f, true, false, 0f, 4f); arcToRelative(2f, 2f, 0f, true, false, 0f, -4f)
                moveTo(4f, 17f); lineTo(6f, 17f); moveTo(10f, 17f); lineTo(20f, 17f)
                moveTo(8f, 15f); arcToRelative(2f, 2f, 0f, true, false, 0f, 4f); arcToRelative(2f, 2f, 0f, true, false, 0f, -4f)
            }
        }
    }

    val GridView: ImageVector by lazy {
        icon("GridView") {
            path(stroke = SolidColor(Color.White), strokeLineWidth = 1.8f, strokeLineJoin = StrokeJoin.Round) {
                moveTo(4.5f, 4.5f); lineTo(10.5f, 4.5f); lineTo(10.5f, 10.5f); lineTo(4.5f, 10.5f); close()
                moveTo(13.5f, 4.5f); lineTo(19.5f, 4.5f); lineTo(19.5f, 10.5f); lineTo(13.5f, 10.5f); close()
                moveTo(4.5f, 13.5f); lineTo(10.5f, 13.5f); lineTo(10.5f, 19.5f); lineTo(4.5f, 19.5f); close()
                moveTo(13.5f, 13.5f); lineTo(19.5f, 13.5f); lineTo(19.5f, 19.5f); lineTo(13.5f, 19.5f); close()
            }
        }
    }

    val ListView: ImageVector by lazy {
        icon("ListView") {
            path(stroke = SolidColor(Color.White), strokeLineWidth = 1.9f, strokeLineCap = StrokeCap.Round) {
                moveTo(4.5f, 6.5f); lineTo(19.5f, 6.5f)
                moveTo(4.5f, 12f); lineTo(19.5f, 12f)
                moveTo(4.5f, 17.5f); lineTo(19.5f, 17.5f)
            }
        }
    }

    val Layers: ImageVector by lazy {
        icon("Layers") {
            path(stroke = SolidColor(Color.White), strokeLineWidth = 1.8f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(12f, 4f); lineTo(20f, 8.5f); lineTo(12f, 13f); lineTo(4f, 8.5f); close()
                moveTo(4.5f, 12.5f); lineTo(12f, 16.8f); lineTo(19.5f, 12.5f)
                moveTo(4.5f, 16f); lineTo(12f, 20.3f); lineTo(19.5f, 16f)
            }
        }
    }

    val StarOutline: ImageVector by lazy {
        icon("StarOutline") {
            path(stroke = SolidColor(Color.White), strokeLineWidth = 1.85f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(12f, 3.6f)
                lineTo(14.55f, 8.85f)
                lineTo(20.3f, 9.65f)
                lineTo(16.12f, 13.7f)
                lineTo(17.12f, 19.4f)
                lineTo(12f, 16.68f)
                lineTo(6.88f, 19.4f)
                lineTo(7.88f, 13.7f)
                lineTo(3.7f, 9.65f)
                lineTo(9.45f, 8.85f)
                close()
            }
        }
    }

    val StarFilled: ImageVector by lazy {
        icon("StarFilled") {
            path(fill = SolidColor(Color.White)) {
                moveTo(12f, 3.6f)
                lineTo(14.55f, 8.85f)
                lineTo(20.3f, 9.65f)
                lineTo(16.12f, 13.7f)
                lineTo(17.12f, 19.4f)
                lineTo(12f, 16.68f)
                lineTo(6.88f, 19.4f)
                lineTo(7.88f, 13.7f)
                lineTo(3.7f, 9.65f)
                lineTo(9.45f, 8.85f)
                close()
            }
        }
    }

    val MoreHoriz: ImageVector by lazy {
        icon("MoreHoriz") {
            path(fill = SolidColor(Color.White)) {
                moveTo(5.2f, 12f); arcToRelative(1.6f, 1.6f, 0f, true, false, 3.2f, 0f); arcToRelative(1.6f, 1.6f, 0f, true, false, -3.2f, 0f)
                moveTo(10.4f, 12f); arcToRelative(1.6f, 1.6f, 0f, true, false, 3.2f, 0f); arcToRelative(1.6f, 1.6f, 0f, true, false, -3.2f, 0f)
                moveTo(15.6f, 12f); arcToRelative(1.6f, 1.6f, 0f, true, false, 3.2f, 0f); arcToRelative(1.6f, 1.6f, 0f, true, false, -3.2f, 0f)
            }
        }
    }

    val Infinity: ImageVector by lazy {
        icon("Infinity") {
            path(stroke = SolidColor(Color.White), strokeLineWidth = 2.0f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(7.2f, 8.2f)
                curveTo(4.6f, 8.2f, 2.8f, 9.9f, 2.8f, 12f)
                curveTo(2.8f, 14.1f, 4.6f, 15.8f, 7.2f, 15.8f)
                curveTo(9.6f, 15.8f, 11.1f, 13.9f, 12f, 12f)
                curveTo(12.9f, 10.1f, 14.4f, 8.2f, 16.8f, 8.2f)
                curveTo(19.4f, 8.2f, 21.2f, 9.9f, 21.2f, 12f)
                curveTo(21.2f, 14.1f, 19.4f, 15.8f, 16.8f, 15.8f)
                curveTo(14.4f, 15.8f, 12.9f, 13.9f, 12f, 12f)
                curveTo(11.1f, 10.1f, 9.6f, 8.2f, 7.2f, 8.2f)
                close()
            }
        }
    }

    val RepeatOne: ImageVector by lazy {
        icon("RepeatOne") {
            path(stroke = SolidColor(Color.White), strokeLineWidth = 1.85f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(17f, 4.5f); lineTo(20f, 7.5f); lineTo(17f, 10.5f)
                moveTo(4f, 12f); verticalLineTo(9.5f); quadTo(4f, 7.5f, 6.5f, 7.5f); lineTo(20f, 7.5f)
                moveTo(7f, 19.5f); lineTo(4f, 16.5f); lineTo(7f, 13.5f)
                moveTo(20f, 12f); verticalLineTo(14.5f); quadTo(20f, 16.5f, 17.5f, 16.5f); lineTo(4f, 16.5f)
                moveTo(11.3f, 10.6f); lineTo(12.3f, 9.8f); lineTo(12.3f, 14.4f)
            }
        }
    }

    val LyricsBubbleOutline: ImageVector by lazy {
        icon("LyricsBubbleOutline") {
            path(stroke = SolidColor(Color.White), strokeLineWidth = 1.85f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(6f, 4.8f)
                horizontalLineTo(18f)
                quadTo(20f, 4.8f, 20f, 6.8f)
                verticalLineTo(14.8f)
                quadTo(20f, 16.8f, 18f, 16.8f)
                horizontalLineTo(11.2f)
                lineTo(7.2f, 20f)
                verticalLineTo(16.8f)
                horizontalLineTo(6f)
                quadTo(4f, 16.8f, 4f, 14.8f)
                verticalLineTo(6.8f)
                quadTo(4f, 4.8f, 6f, 4.8f)
                close()
                // Minimal quote marks inside bubble
                moveTo(9.5f, 9.4f); lineTo(9.5f, 11.4f); lineTo(8.7f, 12.6f)
                moveTo(14.2f, 9.4f); lineTo(14.2f, 11.4f); lineTo(13.4f, 12.6f)
            }
        }
    }

    val LyricsBubbleFilled: ImageVector by lazy {
        icon("LyricsBubbleFilled") {
            path(fill = SolidColor(Color.White)) {
                moveTo(6f, 4.5f)
                horizontalLineTo(18f)
                quadTo(20.2f, 4.5f, 20.2f, 6.7f)
                verticalLineTo(14.9f)
                quadTo(20.2f, 17.1f, 18f, 17.1f)
                horizontalLineTo(11.3f)
                lineTo(7f, 20.3f)
                verticalLineTo(17.1f)
                horizontalLineTo(6f)
                quadTo(3.8f, 17.1f, 3.8f, 14.9f)
                verticalLineTo(6.7f)
                quadTo(3.8f, 4.5f, 6f, 4.5f)
                close()
            }
        }
    }

    val QueueList: ImageVector by lazy {
        icon("QueueList") {
            path(fill = SolidColor(Color.White)) {
                moveTo(4.2f, 6.1f); arcToRelative(1.1f, 1.1f, 0f, true, false, 2.2f, 0f); arcToRelative(1.1f, 1.1f, 0f, true, false, -2.2f, 0f)
                moveTo(4.2f, 12f); arcToRelative(1.1f, 1.1f, 0f, true, false, 2.2f, 0f); arcToRelative(1.1f, 1.1f, 0f, true, false, -2.2f, 0f)
                moveTo(4.2f, 17.9f); arcToRelative(1.1f, 1.1f, 0f, true, false, 2.2f, 0f); arcToRelative(1.1f, 1.1f, 0f, true, false, -2.2f, 0f)
            }
            path(stroke = SolidColor(Color.White), strokeLineWidth = 2.1f, strokeLineCap = StrokeCap.Round) {
                moveTo(9f, 6.1f); lineTo(19.5f, 6.1f)
                moveTo(9f, 12f); lineTo(19.5f, 12f)
                moveTo(9f, 17.9f); lineTo(19.5f, 17.9f)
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
