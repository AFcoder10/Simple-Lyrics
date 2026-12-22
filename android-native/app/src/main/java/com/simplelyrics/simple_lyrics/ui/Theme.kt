package com.simplelyrics.simple_lyrics.ui

import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import com.simplelyrics.simple_lyrics.R

val InterFont = FontFamily(
    Font(R.font.inter_light, FontWeight.Light),
    Font(R.font.inter_regular, FontWeight.Normal),
    Font(R.font.inter_medium, FontWeight.Medium),
    Font(R.font.inter_semibold, FontWeight.SemiBold),
    Font(R.font.inter_bold, FontWeight.Bold),
)

val DisplayFont = FontFamily(
    Font(R.font.display_regular, FontWeight.Normal),
    Font(R.font.display_bold, FontWeight.Bold),
    Font(R.font.display_heavy, FontWeight.ExtraBold),
    Font(R.font.display_heavy, FontWeight.Black),
)

val HeavyFont = FontFamily(
    Font(R.font.display_heavy, FontWeight.Normal),
    Font(R.font.display_heavy, FontWeight.Bold),
    Font(R.font.display_heavy, FontWeight.Black),
)
