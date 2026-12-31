package com.lyrq.player.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lyrq.player.R

/**
 * Pure monochrome OLED design tokens inspired by BitChord.
 * Artwork is the hero color; all UI chrome stays strictly obsidian, neutral zinc, and pure white.
 */
object PlayerColors {
    val Bg = Color(0xFF000000)
    val Surface = Color(0xFF0D0D0F)
    val SurfaceElevated = Color(0xFF1C1C1E)
    val SurfaceGrouped = Color(0xFF141416)
    val SurfaceGlass = Color(0x7A141416)
    val Outline = Color(0xFF2C2C2E)
    val Hairline = Color(0x1AFFFFFF)
    val RimLight = Color(0x2EFFFFFF)
    val RimSoft = Color(0x10FFFFFF)
    val Primary = Color(0xFFFFFFFF)
    val OnPrimary = Color(0xFF000000)
    // Kept as semantic alias for monochrome minimalism (no loud red in UI chrome)
    val Accent = Color(0xFFFFFFFF)
    val TextPrimary = Color(0xFFFFFFFF)
    val TextSecondary = Color(0xFF8E8E93)
    val TextMuted = Color(0xFF636366)
    val Error = Color(0xFFFF453A)
}

object LayoutTokens {
    val PageGutter = 20.dp
    val SectionGap = 28.dp
    val RowArtSize = 52.dp
    val RowArtRadius = 8.dp
    val CardArtRadius = 10.dp
    val ShelfCardWidth = 152.dp
    val PillHeight = 36.dp
    val CircleBtnSize = 38.dp
}

val InterFontFamily = FontFamily(
    Font(R.font.inter_light, FontWeight.Light),
    Font(R.font.inter_regular, FontWeight.Normal),
    Font(R.font.inter_medium, FontWeight.Medium),
    Font(R.font.inter_semibold, FontWeight.SemiBold),
    Font(R.font.inter_bold, FontWeight.Bold),
)

val DisplayFontFamily = FontFamily(
    Font(R.font.display_regular, FontWeight.Normal),
    Font(R.font.display_bold, FontWeight.Bold),
    Font(R.font.display_heavy, FontWeight.ExtraBold),
)

private val PlayerColorScheme = darkColorScheme(
    background = PlayerColors.Bg,
    surface = PlayerColors.Surface,
    surfaceVariant = PlayerColors.SurfaceElevated,
    primary = PlayerColors.Primary,
    onPrimary = PlayerColors.OnPrimary,
    secondary = PlayerColors.TextSecondary,
    onSecondary = PlayerColors.Bg,
    outline = PlayerColors.Outline,
    outlineVariant = PlayerColors.Hairline,
    onBackground = PlayerColors.TextPrimary,
    onSurface = PlayerColors.TextPrimary,
    onSurfaceVariant = PlayerColors.TextSecondary,
    error = PlayerColors.Error,
)

private val PlayerTypography = Typography(
    headlineLarge = TextStyle(
        fontFamily = DisplayFontFamily,
        fontWeight = FontWeight.ExtraBold,
        fontSize = 32.sp,
        lineHeight = 36.sp,
        letterSpacing = (-0.6).sp,
    ),
    headlineMedium = TextStyle(
        fontFamily = DisplayFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 24.sp,
        lineHeight = 28.sp,
        letterSpacing = (-0.4).sp,
    ),
    titleLarge = TextStyle(
        fontFamily = DisplayFontFamily,
        fontWeight = FontWeight.Bold,
        fontSize = 21.sp,
        lineHeight = 25.sp,
        letterSpacing = (-0.35).sp,
    ),
    titleMedium = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 15.sp,
        lineHeight = 20.sp,
        letterSpacing = (-0.15).sp,
    ),
    titleSmall = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 13.5.sp,
        lineHeight = 18.sp,
        letterSpacing = (-0.1).sp,
    ),
    bodyLarge = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 21.sp,
    ),
    bodyMedium = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 13.sp,
        lineHeight = 18.sp,
    ),
    bodySmall = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.Normal,
        fontSize = 11.5.sp,
        lineHeight = 15.sp,
        fontFeatureSettings = "tnum",
    ),
    labelMedium = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.SemiBold,
        fontSize = 12.5.sp,
        lineHeight = 16.sp,
    ),
    labelSmall = TextStyle(
        fontFamily = InterFontFamily,
        fontWeight = FontWeight.Medium,
        fontSize = 10.sp,
        lineHeight = 13.sp,
    ),
)

@Composable
fun LyrqPlayerTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = PlayerColorScheme,
        typography = PlayerTypography,
        content = content,
    )
}

fun formatDurationMs(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val min = totalSec / 60L
    val sec = totalSec % 60L
    return "%d:%02d".format(min, sec)
}
