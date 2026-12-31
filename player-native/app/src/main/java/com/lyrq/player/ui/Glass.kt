package com.lyrq.player.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.ExperimentalHazeApi
import dev.chrisbanes.haze.HazeInputScale
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeEffect
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Live blur toggle (ON by default; user can disable in Settings -> Appearance).
 * Uses Haze 1.3.1 hardware RenderEffect (API 31+) at 0.33x input scale, matching BitChord.
 */
object GlassPrefs {
    private val _liveBlurEnabled = MutableStateFlow(true)
    val liveBlurEnabled: StateFlow<Boolean> = _liveBlurEnabled.asStateFlow()

    fun setLiveBlurEnabled(enabled: Boolean) {
        _liveBlurEnabled.value = enabled
    }
}

val LocalLiveBlurEnabled = compositionLocalOf { true }

/**
 * BitChord-calibrated live blurred glass modifier for floating pills, nav bar, and mini-player.
 * Samples backdrop at 0.33x resolution so scrolling at 60 fps stays silky on SM-M315F.
 */
@OptIn(ExperimentalHazeApi::class)
fun Modifier.liveGlassPill(
    hazeState: HazeState,
    shape: Shape,
    blurEnabled: Boolean = true,
    tintAlpha: Float = 0.50f,
    blurRadiusDp: Float = 26f,
): Modifier {
    val rimBrush = Brush.verticalGradient(
        colors = listOf(PlayerColors.RimLight, PlayerColors.RimSoft, PlayerColors.RimSoft),
    )
    val fill = Color(0xFF141416)
    val base = if (blurEnabled) {
        val style = HazeStyle(
            backgroundColor = Color(0xFF0A0A0C),
            tints = listOf(HazeTint(fill.copy(alpha = tintAlpha))),
            blurRadius = blurRadiusDp.dp,
            noiseFactor = 0.02f,
            fallbackTint = HazeTint(fill.copy(alpha = 0.88f)),
        )
        this
            .clip(shape)
            .hazeEffect(state = hazeState, style = style) {
                inputScale = HazeInputScale.Fixed(0.33f)
            }
    } else {
        this
            .clip(shape)
            .background(fill.copy(alpha = 0.92f))
    }
    return base.border(width = 0.75.dp, brush = rimBrush, shape = shape)
}

/**
 * Progressive live blurred glass header bar for scrolling Home/Search/Library/Settings screens.
 */
@OptIn(ExperimentalHazeApi::class)
fun Modifier.liveGlassHeader(
    hazeState: HazeState,
    blurEnabled: Boolean = true,
    scrollFraction: Float = 1f,
): Modifier {
    val f = scrollFraction.coerceIn(0f, 1f)
    if (f <= 0.01f) return this
    val fill = Color(0xFF000000)
    val fadeScrim = Brush.verticalGradient(
        colors = listOf(
            fill.copy(alpha = 0.88f * f),
            fill.copy(alpha = 0.68f * f),
            fill.copy(alpha = 0.0f),
        ),
    )
    return if (blurEnabled) {
        val style = HazeStyle(
            backgroundColor = Color.Transparent,
            tints = listOf(HazeTint(fill.copy(alpha = 0.42f * f))),
            blurRadius = (24f * f).coerceAtLeast(1f).dp,
            noiseFactor = 0f,
            fallbackTint = HazeTint(fill.copy(alpha = 0.88f * f)),
        )
        this
            .hazeEffect(state = hazeState, style = style) {
                inputScale = HazeInputScale.Fixed(0.33f)
            }
            .background(fadeScrim)
    } else {
        this.background(fadeScrim)
    }
}

/** Subtle 0.5dp white rim border so dark album artwork never melts into pure #000000 OLED black. */
fun Modifier.thumbnailBorder(shape: Shape): Modifier =
    this.border(width = 0.5.dp, color = Color.White.copy(alpha = 0.11f), shape = shape)

/** Apple-style instant press-down tactile feedback (scale 0.965, 100 ms ease). */
fun Modifier.pressScale(
    interactionSource: MutableInteractionSource,
    targetScale: Float = 0.965f,
): Modifier = composed {
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) targetScale else 1f,
        animationSpec = tween(durationMillis = if (pressed) 80 else 160),
        label = "press_scale",
    )
    graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}
