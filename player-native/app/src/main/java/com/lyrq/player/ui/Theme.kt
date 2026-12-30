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
import androidx.compose.ui.unit.sp
import com.lyrq.player.R

object PlayerColors {
    val Bg = Color(0xFF07070A)
    val Surface = Color(0xFF121218)
    val SurfaceElevated = Color(0xFF1B1B24)
    val SurfaceGlass = Color(0xE616161E)
    val Hairline = Color(0x1FFFFFFF)
    val Accent = Color(0xFFFA2D48)
    val TextPrimary = Color.White
    val TextSecondary = Color(0xB3FFFFFF)
    val TextMuted = Color(0x73FFFFFF)
    val Error = Color(0xFFFF6B6B)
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
    primary = PlayerColors.Accent,
    onPrimary = Color.White,
    onBackground = PlayerColors.TextPrimary,
    onSurface = PlayerColors.TextPrimary,
    onSurfaceVariant = PlayerColors.TextSecondary,
    error = PlayerColors.Error,
)

private val PlayerTypography = Typography(
    headlineLarge = TextStyle(fontFamily = DisplayFontFamily, fontWeight = FontWeight.ExtraBold, fontSize = 30.sp, lineHeight = 34.sp, letterSpacing = (-0.5).sp),
    headlineMedium = TextStyle(fontFamily = DisplayFontFamily, fontWeight = FontWeight.Bold, fontSize = 22.sp, lineHeight = 26.sp, letterSpacing = (-0.3).sp),
    titleLarge = TextStyle(fontFamily = DisplayFontFamily, fontWeight = FontWeight.Bold, fontSize = 19.sp, lineHeight = 23.sp),
    titleMedium = TextStyle(fontFamily = InterFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, lineHeight = 20.sp),
    titleSmall = TextStyle(fontFamily = InterFontFamily, fontWeight = FontWeight.Medium, fontSize = 13.sp, lineHeight = 18.sp),
    bodyLarge = TextStyle(fontFamily = InterFontFamily, fontWeight = FontWeight.Normal, fontSize = 15.sp, lineHeight = 21.sp),
    bodyMedium = TextStyle(fontFamily = InterFontFamily, fontWeight = FontWeight.Normal, fontSize = 13.sp, lineHeight = 18.sp),
    bodySmall = TextStyle(fontFamily = InterFontFamily, fontWeight = FontWeight.Normal, fontSize = 11.sp, lineHeight = 15.sp),
    labelMedium = TextStyle(fontFamily = InterFontFamily, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, lineHeight = 16.sp),
    labelSmall = TextStyle(fontFamily = InterFontFamily, fontWeight = FontWeight.Medium, fontSize = 10.sp, lineHeight = 13.sp),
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
