package com.lyrq.player.ui

import android.view.View
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.roundToInt

/**
 * Live blur toggle (ON by default; user can disable in Settings -> Appearance).
 * Uses pure Compose 1.8 GraphicsLayer + native Android 12+ RenderEffect.createBlurEffect
 * (zero third-party blur AAR bugs on API 31).
 */
object GlassPrefs {
    private val _liveBlurEnabled = MutableStateFlow(true)
    val liveBlurEnabled: StateFlow<Boolean> = _liveBlurEnabled.asStateFlow()

    fun setLiveBlurEnabled(enabled: Boolean) {
        _liveBlurEnabled.value = enabled
    }
}

val LocalLiveBlurEnabled = compositionLocalOf { true }

@Stable
class AppBackdrop(val layer: GraphicsLayer) {
    var sourceOrigin: Offset = Offset.Zero
    var sourceSize: IntSize = IntSize.Zero

    /** Read strictly inside draw phase of glass surfaces -> zero recomposition on scroll. */
    val version = mutableIntStateOf(0)

    @Volatile
    private var tickPending = false

    fun scheduleTick(view: View) {
        if (tickPending) return
        tickPending = true
        view.post {
            tickPending = false
            version.intValue = version.intValue + 1
        }
    }
}

@Composable
fun rememberAppBackdrop(): AppBackdrop {
    val layer = rememberGraphicsLayer()
    return remember(layer) { AppBackdrop(layer) }
}

/**
 * Records scrolling screen content (plus opaque OLED black backing) into [backdrop].
 * Place on a sibling behind floating glass chrome (headers, mini-player, bottom nav).
 */
fun Modifier.backdropSource(backdrop: AppBackdrop): Modifier = composed {
    val view = LocalView.current
    this
        .onGloballyPositioned { coords ->
            backdrop.sourceOrigin = coords.positionInRoot()
            backdrop.sourceSize = coords.size
        }
        .drawWithContent {
            val w = size.width.roundToInt()
            val h = size.height.roundToInt()
            if (w > 0 && h > 0) {
                backdrop.layer.record(size = IntSize(w, h)) {
                    // Opaque backing is critical so BlurEffect blurs dark pixels instead of transparency.
                    drawRect(PlayerColors.Bg)
                    this@drawWithContent.drawContent()
                }
                drawLayer(backdrop.layer)
                backdrop.scheduleTick(view)
            } else {
                drawContent()
            }
        }
}

/**
 * Real live hardware-blurred glass pill for Mini-Player, Bottom Nav Pill, Search Orb, and Circle Buttons.
 * Samples [backdrop] with edge padding so bright artwork outside the pill blends smoothly into the blur.
 */
fun Modifier.liveGlassPill(
    backdrop: AppBackdrop,
    shape: Shape,
    blurEnabled: Boolean = true,
    tintAlpha: Float = 0.44f,
    blurRadiusDp: Float = 20f,
): Modifier = composed {
    val rimBrush = remember {
        Brush.verticalGradient(
            colors = listOf(PlayerColors.RimLight, PlayerColors.RimSoft, PlayerColors.RimSoft),
        )
    }
    if (!blurEnabled) {
        return@composed this
            .clip(shape)
            .background(Color(0xFF141416).copy(alpha = 0.92f))
            .border(width = 0.75.dp, brush = rimBrush, shape = shape)
    }

    val blurLayer = rememberGraphicsLayer()
    val density = LocalDensity.current
    val blurPx = remember(density, blurRadiusDp) { with(density) { blurRadiusDp.dp.toPx() }.coerceAtLeast(1f) }
    val blurEffect = remember(blurPx) { BlurEffect(blurPx, blurPx, TileMode.CLAMP) }
    val pad = remember(blurPx) { blurPx.roundToInt().coerceIn(4, 64) }
    var selfOrigin by remember { mutableStateOf(Offset.Zero) }

    this
        .clip(shape)
        .onGloballyPositioned { coords -> selfOrigin = coords.positionInRoot() }
        .drawWithContent {
            // Read tick in draw phase only -> redraws glass on every scroll/frame without recomposing!
            @Suppress("UNUSED_VARIABLE")
            val tick = backdrop.version.intValue
            val w = size.width.roundToInt()
            val h = size.height.roundToInt()
            if (w > 0 && h > 0 && backdrop.sourceSize.width > 0 && backdrop.sourceSize.height > 0) {
                val dx = selfOrigin.x - backdrop.sourceOrigin.x
                val dy = selfOrigin.y - backdrop.sourceOrigin.y
                blurLayer.renderEffect = blurEffect
                blurLayer.record(size = IntSize(w + pad * 2, h + pad * 2)) {
                    drawRect(PlayerColors.Bg)
                    translate(left = -(dx - pad), top = -(dy - pad)) {
                        drawLayer(backdrop.layer)
                    }
                }
                translate(left = -pad.toFloat(), top = -pad.toFloat()) {
                    drawLayer(blurLayer)
                }
            }
            drawRect(Color(0xFF141416).copy(alpha = tintAlpha))
            drawContent()
        }
        .border(width = 0.75.dp, brush = rimBrush, shape = shape)
}

/**
 * Progressive live hardware-blurred top header bar for scrolling Home / Search / Library screens.
 */
fun Modifier.liveGlassHeader(
    backdrop: AppBackdrop,
    blurEnabled: Boolean = true,
    scrollFraction: Float = 1f,
): Modifier = composed {
    val f = scrollFraction.coerceIn(0f, 1f)
    if (f <= 0.01f) return@composed this

    val fill = Color(0xFF000000)
    val fadeScrim = Brush.verticalGradient(
        colors = listOf(
            fill.copy(alpha = 0.80f * f),
            fill.copy(alpha = 0.56f * f),
            fill.copy(alpha = 0.0f),
        ),
    )
    if (!blurEnabled) {
        return@composed this.background(fadeScrim)
    }

    val blurLayer = rememberGraphicsLayer()
    val density = LocalDensity.current
    val maxBlurPx = remember(density) { with(density) { 22.dp.toPx() }.coerceAtLeast(1f) }
    val blurPx = (maxBlurPx * f).coerceAtLeast(1f)
    val pad = blurPx.roundToInt().coerceIn(4, 56)
    var selfOrigin by remember { mutableStateOf(Offset.Zero) }

    this
        .onGloballyPositioned { coords -> selfOrigin = coords.positionInRoot() }
        .drawWithContent {
            @Suppress("UNUSED_VARIABLE")
            val tick = backdrop.version.intValue
            val w = size.width.roundToInt()
            val h = size.height.roundToInt()
            if (w > 0 && h > 0 && backdrop.sourceSize.width > 0 && backdrop.sourceSize.height > 0) {
                val dx = selfOrigin.x - backdrop.sourceOrigin.x
                val dy = selfOrigin.y - backdrop.sourceOrigin.y
                blurLayer.renderEffect = BlurEffect(blurPx, blurPx, TileMode.CLAMP)
                blurLayer.record(size = IntSize(w + pad * 2, h + pad * 2)) {
                    drawRect(PlayerColors.Bg)
                    translate(left = -(dx - pad), top = -(dy - pad)) {
                        drawLayer(backdrop.layer)
                    }
                }
                blurLayer.alpha = f
                translate(left = -pad.toFloat(), top = -pad.toFloat()) {
                    drawLayer(blurLayer)
                }
            }
            drawRect(fadeScrim)
            drawContent()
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
