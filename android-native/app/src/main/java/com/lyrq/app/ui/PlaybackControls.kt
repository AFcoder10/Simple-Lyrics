package com.lyrq.app.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeEffect
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

// Soft, delicate pure-GPU glass palette (subtle translucent fill + whisper-thin border).
private val GlassTintColor = Color(0x2E000000)
private val GlassSheenColor = Color(0x0BFFFFFF)
private val GlassBorderColor = Color(0x16FFFFFF)

private val SeekRestHeightDp = 14.0f
private val SeekDragHeightDp = 21.0f

@Composable
fun PlaybackControls(
    positionProvider: () -> Long,
    durationMs: Long,
    isPlaying: Boolean,
    visible: Boolean,
    activeProviderLabel: String? = null,
    onInteraction: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onSeekCommit: (Long) -> Unit,
    onLyricsSwitchClick: (() -> Unit)? = null,
    onResyncClick: (() -> Boolean)? = null,
    accentColor: Color? = null,
    hazeState: HazeState? = null,
    liquidGlassEnabled: Boolean = false,
    parallaxState: ParallaxState? = null,
    compact: Boolean = false,
    modifier: Modifier = Modifier,
) {
    AnimatedVisibility(
        visible = visible,
        enter = if (compact) {
            fadeIn(tween(340, easing = CubicBezierEasing(0.32f, 0f, 0.22f, 1f)))
        } else {
            fadeIn(tween(240)) + slideInVertically(tween(300)) { it / 5 }
        },
        exit = if (compact) {
            fadeOut(tween(300, easing = CubicBezierEasing(0.32f, 0f, 0.22f, 1f)))
        } else {
            fadeOut(tween(220)) + slideOutVertically(tween(240)) { it / 6 }
        },
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                // Absorb all taps/drags inside the visible controls area so they NEVER
                // pass through to accidentally seek a lyric line underneath.
                .pointerInput(Unit) {
                    detectTapGestures { onInteraction() }
                }
                .let { if (compact) it else it.navigationBarsPadding() }
                .padding(
                    start = if (compact) 8.dp else 22.dp,
                    end = if (compact) 8.dp else 22.dp,
                    top = if (compact) 8.dp else 16.dp,
                    bottom = if (compact) 2.dp else 22.dp,
                ),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            LiquidGlassSeekBar(
                positionProvider = positionProvider,
                durationMs = durationMs,
                activeProviderLabel = activeProviderLabel,
                onInteraction = onInteraction,
                onSeekCommit = onSeekCommit,
                accentColor = accentColor,
                compact = compact,
            )

            Spacer(modifier = Modifier.height(if (compact) 8.dp else 14.dp))

            val hasSideActions = onLyricsSwitchClick != null || onResyncClick != null
            val pillHeight = if (compact) 50.dp else 64.dp
            val sideBtnSize = if (compact) 38.dp else 44.dp
            val skipBtnSize = if (compact) 42.dp else 56.dp
            val skipIconSize = if (compact) 24.dp else 32.dp
            val ppBtnSize = if (compact) 48.dp else 64.dp
            val ppIconSize = if (compact) 29.dp else 38.dp

            val useLiquidGlass = liquidGlassEnabled && hazeState != null
            val pillShape = remember { RoundedCornerShape(percent = 50) }
            val hazeStyle = remember {
                HazeStyle(
                    backgroundColor = Color(0xFF0A0A0A),
                    tint = HazeTint(Color(0x28000000)),
                    blurRadius = 22.dp,
                    noiseFactor = 0.04f,
                )
            }

            // Apple-style Liquid Glass pill: live GPU backdrop blur (Haze 1.6.10, API 31+)
            // layered with inner lens refraction ring, whisper dispersion fringe, and tilt specular.
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(pillHeight)
                    .then(
                        if (useLiquidGlass) {
                            Modifier
                                .clip(pillShape)
                                .hazeEffect(state = hazeState!!, style = hazeStyle)
                                .drawBehind {
                                    val r = CornerRadius(size.height * 0.5f, size.height * 0.5f)
                                    val strokePx = 0.85.dp.toPx()
                                    val half = strokePx * 0.5f
                                    val innerInset = 1.6.dp.toPx()
                                    val innerR = CornerRadius(
                                        ((size.height - innerInset * 2f) * 0.5f).coerceAtLeast(0f),
                                        ((size.height - innerInset * 2f) * 0.5f).coerceAtLeast(0f),
                                    )
                                    // 1. Subtle curved lens body lift (top brighter, center clear, soft bottom bounce)
                                    drawRoundRect(
                                        brush = Brush.verticalGradient(
                                            0.0f to Color(0x1EFFFFFF),
                                            0.38f to Color(0x06FFFFFF),
                                            0.72f to Color(0x02FFFFFF),
                                            1.0f to Color(0x12FFFFFF),
                                        ),
                                        size = size,
                                        cornerRadius = r,
                                    )
                                    // 2. Tilt-driven moving specular caustic along the upper bevel (zero recomposition!)
                                    val tilt = parallaxState?.tiltX?.floatValue?.coerceIn(-1f, 1f) ?: 0f
                                    val specCenterX = size.width * (0.5f + tilt * 0.30f)
                                    drawRoundRect(
                                        brush = Brush.radialGradient(
                                            colors = listOf(
                                                Color(0x28FFFFFF),
                                                Color(0x0AFFFFFF),
                                                Color.Transparent,
                                            ),
                                            center = Offset(specCenterX, size.height * 0.08f),
                                            radius = size.width * 0.42f,
                                        ),
                                        size = size,
                                        cornerRadius = r,
                                    )
                                    // 3. Inner SDF-style refraction compression ring
                                    drawRoundRect(
                                        brush = Brush.verticalGradient(
                                            0.0f to Color(0x24FFFFFF),
                                            0.45f to Color(0x05FFFFFF),
                                            1.0f to Color(0x16FFFFFF),
                                        ),
                                        topLeft = Offset(innerInset, innerInset),
                                        size = Size(
                                            (size.width - innerInset * 2f).coerceAtLeast(0f),
                                            (size.height - innerInset * 2f).coerceAtLeast(0f),
                                        ),
                                        cornerRadius = innerR,
                                        style = Stroke(width = 1.0.dp.toPx()),
                                    )
                                    // 4. Whisper-thin chromatic dispersion fringe on the outer bevel
                                    drawRoundRect(
                                        brush = Brush.linearGradient(
                                            0.0f to Color(0x2278EAFF),
                                            0.5f to Color.Transparent,
                                            1.0f to Color(0x22D69CFF),
                                        ),
                                        topLeft = Offset(half, half),
                                        size = Size(
                                            (size.width - strokePx).coerceAtLeast(0f),
                                            (size.height - strokePx).coerceAtLeast(0f),
                                        ),
                                        cornerRadius = CornerRadius(
                                            ((size.height - strokePx) * 0.5f).coerceAtLeast(0f),
                                            ((size.height - strokePx) * 0.5f).coerceAtLeast(0f),
                                        ),
                                        style = Stroke(width = strokePx),
                                    )
                                    // 5. Refined hairline outer grazing rim
                                    drawRoundRect(
                                        brush = Brush.verticalGradient(
                                            0.0f to Color(0x36FFFFFF),
                                            0.5f to Color(0x0FFFFFFF),
                                            1.0f to Color(0x22FFFFFF),
                                        ),
                                        topLeft = Offset(half, half),
                                        size = Size(
                                            (size.width - strokePx).coerceAtLeast(0f),
                                            (size.height - strokePx).coerceAtLeast(0f),
                                        ),
                                        cornerRadius = CornerRadius(
                                            ((size.height - strokePx) * 0.5f).coerceAtLeast(0f),
                                            ((size.height - strokePx) * 0.5f).coerceAtLeast(0f),
                                        ),
                                        style = Stroke(width = strokePx),
                                    )
                                }
                        } else {
                            Modifier.drawBehind {
                                val strokePx = 0.85.dp.toPx()
                                val half = strokePx * 0.5f
                                val r = CornerRadius(size.height * 0.5f, size.height * 0.5f)
                                drawRoundRect(color = GlassTintColor, size = size, cornerRadius = r)
                                drawRoundRect(color = GlassSheenColor, size = size, cornerRadius = r)
                                drawRoundRect(
                                    color = GlassBorderColor,
                                    topLeft = Offset(half, half),
                                    size = Size((size.width - strokePx).coerceAtLeast(0f), (size.height - strokePx).coerceAtLeast(0f)),
                                    cornerRadius = CornerRadius((size.height - strokePx) * 0.5f, (size.height - strokePx) * 0.5f),
                                    style = Stroke(width = strokePx),
                                )
                            }
                        },
                    )
                    .padding(horizontal = if (compact) 8.dp else 12.dp),
                contentAlignment = Alignment.Center,
            ) {
                if (hasSideActions) {
                    if (onLyricsSwitchClick != null) {
                        PillIconButton(
                            onClick = {
                                onInteraction()
                                onLyricsSwitchClick()
                            },
                            buttonSize = sideBtnSize,
                            modifier = Modifier.align(Alignment.CenterStart),
                        ) {
                            SwapGlyph()
                        }
                    }

                    Row(
                        modifier = Modifier.align(Alignment.Center),
                        horizontalArrangement = Arrangement.spacedBy(if (compact) 2.dp else 4.dp, Alignment.CenterHorizontally),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        TransportButton(isNext = false, buttonSize = skipBtnSize, iconSize = skipIconSize) {
                            onInteraction()
                            onPrevious()
                        }
                        PlayPauseButton(isPlaying = isPlaying, buttonSize = ppBtnSize, iconSize = ppIconSize) {
                            onInteraction()
                            onPlayPause()
                        }
                        TransportButton(isNext = true, buttonSize = skipBtnSize, iconSize = skipIconSize) {
                            onInteraction()
                            onNext()
                        }
                    }

                    if (onResyncClick != null) {
                        ResyncPillButton(
                            onClick = {
                                onInteraction()
                                onResyncClick()
                            },
                            buttonSize = sideBtnSize,
                            modifier = Modifier.align(Alignment.CenterEnd),
                        )
                    }
                } else {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterHorizontally),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        TransportButton(isNext = false, buttonSize = skipBtnSize, iconSize = skipIconSize) {
                            onInteraction()
                            onPrevious()
                        }
                        PlayPauseButton(isPlaying = isPlaying, buttonSize = ppBtnSize, iconSize = ppIconSize) {
                            onInteraction()
                            onPlayPause()
                        }
                        TransportButton(isNext = true, buttonSize = skipBtnSize, iconSize = skipIconSize) {
                            onInteraction()
                            onNext()
                        }
                    }
                }
            }

            if (!compact) Spacer(modifier = Modifier.height(6.dp))
        }
    }
}

@Composable
private fun LiquidGlassSeekBar(
    positionProvider: () -> Long,
    durationMs: Long,
    activeProviderLabel: String?,
    onInteraction: () -> Unit,
    onSeekCommit: (Long) -> Unit,
    accentColor: Color? = null,
    compact: Boolean = false,
) {
    val currentPosState = rememberUpdatedState(positionProvider)
    val currentDuration by rememberUpdatedState(durationMs.coerceAtLeast(0L))
    val currentOnInteraction by rememberUpdatedState(onInteraction)
    val currentOnCommit by rememberUpdatedState(onSeekCommit)
    val haptics = LocalHapticFeedback.current

    var isDragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(0f) }

    val restH = if (compact) 11.0f else SeekRestHeightDp
    val dragH = if (compact) 17.0f else SeekDragHeightDp
    val thicknessDp = remember(compact) { Animatable(restH) }
    LaunchedEffect(isDragging, compact) {
        thicknessDp.animateTo(
            targetValue = if (isDragging) dragH else restH,
            animationSpec = spring(
                dampingRatio = if (isDragging) 0.50f else 0.58f,
                stiffness = if (isDragging) 420f else 320f,
            ),
        )
    }

    // Read live playback position inside derivedStateOf so timestamp Text only recomposes once/sec.
    val elapsedText by remember {
        derivedStateOf {
            val ms = if (isDragging) {
                (dragFraction * currentDuration).toLong()
            } else {
                currentPosState.value()
            }
            formatTime(ms)
        }
    }
    val durationText = remember(durationMs) { formatTime(durationMs) }

    Column(modifier = Modifier.fillMaxWidth()) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(if (compact) 34.dp else 46.dp)
                // Custom tap detector (matches spicylyrics/mobile) so animating controls never cancel taps.
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        var tapped = false
                        while (true) {
                            val change = awaitPointerEvent().changes
                                .firstOrNull { it.id == down.id } ?: break
                            if (change.isConsumed || abs(change.position.x - down.position.x) > viewConfiguration.touchSlop) {
                                break
                            }
                            if (!change.pressed) {
                                tapped = true
                                break
                            }
                        }
                        val dur = currentDuration
                        if (tapped && dur > 0L && size.width > 0) {
                            currentOnInteraction()
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            val target = ((down.position.x / size.width).coerceIn(0f, 1f) * dur).toLong()
                            currentOnCommit(target)
                        }
                    }
                }
                // Local-only drag preview: keeps lyrics completely calm until release.
                .pointerInput(Unit) {
                    detectHorizontalDragGestures(
                        onDragStart = { offset ->
                            if (currentDuration <= 0L || size.width <= 0) return@detectHorizontalDragGestures
                            currentOnInteraction()
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            isDragging = true
                            dragFraction = (offset.x / size.width).coerceIn(0f, 1f)
                        },
                        onHorizontalDrag = { change, _ ->
                            if (!isDragging || size.width <= 0) return@detectHorizontalDragGestures
                            change.consume()
                            currentOnInteraction()
                            dragFraction = (change.position.x / size.width).coerceIn(0f, 1f)
                        },
                        onDragEnd = {
                            if (!isDragging) return@detectHorizontalDragGestures
                            currentOnInteraction()
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            val target = (dragFraction * currentDuration).toLong()
                            isDragging = false
                            currentOnCommit(target)
                        },
                        onDragCancel = {
                            isDragging = false
                        },
                    )
                },
        ) {
            val barH = thicknessDp.value.dp.toPx().coerceAtLeast(2f)
            val top = (size.height - barH) * 0.5f
            val r = CornerRadius(barH * 0.5f, barH * 0.5f)
            val barSize = Size(size.width, barH)
            val barOffset = Offset(0f, top)

            // Clean normal glass track (exact same tint + sheen + 1dp border as the pill below)
            drawRoundRect(color = GlassTintColor, topLeft = barOffset, size = barSize, cornerRadius = r)
            drawRoundRect(color = GlassSheenColor, topLeft = barOffset, size = barSize, cornerRadius = r)

            // Rounded progress fill read directly in Draw phase -> zero recomposition!
            val dur = currentDuration
            val progress = when {
                isDragging -> dragFraction
                dur > 0L -> (currentPosState.value().toFloat() / dur.toFloat()).coerceIn(0f, 1f)
                else -> 0f
            }
            if (progress > 0.001f) {
                val capsule = Path().apply {
                    addRoundRect(RoundRect(0f, top, size.width, top + barH, r))
                }
                val fillW = (size.width * progress).coerceAtLeast(barH * 0.2f)
                val fillTint = if (accentColor != null) {
                    lerp(Color.White, accentColor, 0.55f)
                } else {
                    Color.White
                }
                clipPath(capsule) {
                    drawRect(
                        color = fillTint.copy(alpha = if (isDragging) 1f else 0.92f),
                        topLeft = barOffset,
                        size = Size(fillW, barH),
                    )
                }
            }

            // Soft 0.85dp glass border matching the pill below
            val strokePx = 0.85.dp.toPx()
            val halfStroke = strokePx * 0.5f
            drawRoundRect(
                color = GlassBorderColor,
                topLeft = Offset(halfStroke, top + halfStroke),
                size = Size((size.width - strokePx).coerceAtLeast(0f), (barH - strokePx).coerceAtLeast(0f)),
                cornerRadius = CornerRadius((barH - strokePx) * 0.5f, (barH - strokePx) * 0.5f),
                style = Stroke(width = strokePx),
            )
        }

        val timeStyle = TextStyle(
            fontFamily = DisplayFont,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            fontFeatureSettings = "tnum",
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = elapsedText,
                style = timeStyle,
                color = Color.White.copy(alpha = if (isDragging) 0.96f else 0.56f),
                maxLines = 1,
                modifier = Modifier.widthIn(min = 38.dp),
            )

            if (!activeProviderLabel.isNullOrBlank()) {
                Text(
                    text = activeProviderLabel,
                    fontFamily = InterFont,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Medium,
                    color = Color.White.copy(alpha = if (isDragging) 0.25f else 0.42f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 10.dp),
                )
            } else {
                Spacer(modifier = Modifier.weight(1f))
            }

            Text(
                text = durationText,
                style = timeStyle,
                color = Color.White.copy(alpha = if (isDragging) 0.80f else 0.56f),
                textAlign = TextAlign.End,
                maxLines = 1,
                modifier = Modifier.widthIn(min = 38.dp),
            )
        }
    }
}

/**
 * Apple Music-style morphing Play <-> Pause button:
 * Single continuous path morph (zero crossfade flash) + spring release bounce.
 */
@Composable
private fun PlayPauseButton(
    isPlaying: Boolean,
    buttonSize: androidx.compose.ui.unit.Dp = 64.dp,
    iconSize: androidx.compose.ui.unit.Dp = 38.dp,
    onClick: () -> Unit,
) {
    val currentOnClick by rememberUpdatedState(onClick)
    val haptics = LocalHapticFeedback.current
    var pressed by remember { mutableStateOf(false) }

    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.86f else 1f,
        animationSpec = if (pressed) {
            tween(110)
        } else {
            spring(dampingRatio = 0.48f, stiffness = 460f)
        },
        label = "pp_scale",
    )
    // 0f = Play triangle, 1f = Pause bars
    val morph by animateFloatAsState(
        targetValue = if (isPlaying) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.68f, stiffness = 380f),
        label = "pp_morph",
    )

    Box(
        modifier = Modifier
            .size(buttonSize)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .pointerInput(Unit) {
                detectTapGestures(
                    onPress = {
                        pressed = true
                        tryAwaitRelease()
                        pressed = false
                    },
                    onTap = {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        currentOnClick()
                    },
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.size(iconSize)) {
            val w = size.width
            val h = size.height
            val m = morph.coerceIn(0f, 1f)
            val stroke = Stroke(width = w * 0.095f, join = StrokeJoin.Round, cap = StrokeCap.Round)

            fun lerp(a: Float, b: Float) = a + (b - a) * m

            // Left half morphs smoothly from left trapezoid of Play -> left Pause bar
            val leftPath = Path().apply {
                moveTo(w * lerp(0.24f, 0.19f), h * lerp(0.17f, 0.15f))
                lineTo(w * lerp(0.54f, 0.39f), h * lerp(0.335f, 0.15f))
                lineTo(w * lerp(0.54f, 0.39f), h * lerp(0.665f, 0.85f))
                lineTo(w * lerp(0.24f, 0.19f), h * lerp(0.83f, 0.85f))
                close()
            }
            // Right half morphs smoothly from right tip of Play -> right Pause bar
            val rightPath = Path().apply {
                moveTo(w * lerp(0.54f, 0.61f), h * lerp(0.335f, 0.15f))
                lineTo(w * lerp(0.84f, 0.81f), h * lerp(0.50f, 0.15f))
                lineTo(w * lerp(0.84f, 0.81f), h * lerp(0.50f, 0.85f))
                lineTo(w * lerp(0.54f, 0.61f), h * lerp(0.665f, 0.85f))
                close()
            }
            drawPath(leftPath, Color.White)
            drawPath(leftPath, Color.White, style = stroke)
            drawPath(rightPath, Color.White)
            drawPath(rightPath, Color.White, style = stroke)
        }
    }
}

/**
 * Apple-style rounded double-chevron skip button with directional nudge + spring release bounce.
 */
@Composable
private fun TransportButton(
    isNext: Boolean,
    buttonSize: androidx.compose.ui.unit.Dp = 56.dp,
    iconSize: androidx.compose.ui.unit.Dp = 32.dp,
    onClick: () -> Unit,
) {
    val currentOnClick by rememberUpdatedState(onClick)
    val haptics = LocalHapticFeedback.current
    var pressed by remember { mutableStateOf(false) }

    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.88f else 1f,
        animationSpec = if (pressed) tween(100) else spring(dampingRatio = 0.46f, stiffness = 480f),
        label = "skip_scale",
    )
    val nudge by animateFloatAsState(
        targetValue = if (pressed) (if (isNext) 4.5f else -4.5f) else 0f,
        animationSpec = if (pressed) tween(100) else spring(dampingRatio = 0.48f, stiffness = 440f),
        label = "skip_nudge",
    )

    Box(
        modifier = Modifier
            .size(buttonSize)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                translationX = nudge.dp.toPx()
            }
            .pointerInput(Unit) {
                detectTapGestures(
                    onPress = {
                        pressed = true
                        tryAwaitRelease()
                        pressed = false
                    },
                    onTap = {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        currentOnClick()
                    },
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.size(iconSize)) {
            val w = size.width
            val h = size.height
            val stroke = Stroke(width = w * 0.09f, join = StrokeJoin.Round, cap = StrokeCap.Round)
            val barW = w * 0.105f
            val barR = CornerRadius(barW * 0.5f, barW * 0.5f)

            if (isNext) {
                val p1 = Path().apply {
                    moveTo(w * 0.09f, h * 0.21f)
                    lineTo(w * 0.45f, h * 0.5f)
                    lineTo(w * 0.09f, h * 0.79f)
                    close()
                }
                val p2 = Path().apply {
                    moveTo(w * 0.46f, h * 0.21f)
                    lineTo(w * 0.82f, h * 0.5f)
                    lineTo(w * 0.46f, h * 0.79f)
                    close()
                }
                drawPath(p1, Color.White)
                drawPath(p1, Color.White, style = stroke)
                drawPath(p2, Color.White)
                drawPath(p2, Color.White, style = stroke)
                drawRoundRect(
                    color = Color.White,
                    topLeft = Offset(w * 0.87f, h * 0.17f),
                    size = Size(barW, h * 0.66f),
                    cornerRadius = barR,
                )
            } else {
                drawRoundRect(
                    color = Color.White,
                    topLeft = Offset(w * 0.025f, h * 0.17f),
                    size = Size(barW, h * 0.66f),
                    cornerRadius = barR,
                )
                val p1 = Path().apply {
                    moveTo(w * 0.54f, h * 0.21f)
                    lineTo(w * 0.18f, h * 0.5f)
                    lineTo(w * 0.54f, h * 0.79f)
                    close()
                }
                val p2 = Path().apply {
                    moveTo(w * 0.91f, h * 0.21f)
                    lineTo(w * 0.55f, h * 0.5f)
                    lineTo(w * 0.91f, h * 0.79f)
                    close()
                }
                drawPath(p1, Color.White)
                drawPath(p1, Color.White, style = stroke)
                drawPath(p2, Color.White)
                drawPath(p2, Color.White, style = stroke)
            }
        }
    }
}

/**
 * Borderless icon button seated inside the unified Liquid Glass pill container.
 */
@Composable
private fun PillIconButton(
    onClick: () -> Unit,
    buttonSize: androidx.compose.ui.unit.Dp = 44.dp,
    modifier: Modifier = Modifier,
    extraRotationDeg: Float = 0f,
    content: @Composable () -> Unit,
) {
    val currentOnClick by rememberUpdatedState(onClick)
    val haptics = LocalHapticFeedback.current
    var pressed by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.82f else 1f,
        animationSpec = if (pressed) tween(100) else spring(dampingRatio = 0.48f, stiffness = 460f),
        label = "pill_icon_scale",
    )

    Box(
        modifier = modifier
            .size(buttonSize)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                rotationZ = extraRotationDeg
            }
            .pointerInput(Unit) {
                detectTapGestures(
                    onPress = {
                        pressed = true
                        tryAwaitRelease()
                        pressed = false
                    },
                    onTap = {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        currentOnClick()
                    },
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        content()
    }
}

@Composable
private fun SwapGlyph() {
    Canvas(modifier = Modifier.size(20.dp)) {
        val w = size.width
        val h = size.height
        val sw = h * 0.11f
        val c = Color.White.copy(alpha = 0.86f)
        drawLine(c, Offset(w * 0.14f, h * 0.32f), Offset(w * 0.82f, h * 0.32f), strokeWidth = sw, cap = StrokeCap.Round)
        drawLine(c, Offset(w * 0.62f, h * 0.14f), Offset(w * 0.84f, h * 0.32f), strokeWidth = sw, cap = StrokeCap.Round)
        drawLine(c, Offset(w * 0.62f, h * 0.50f), Offset(w * 0.84f, h * 0.32f), strokeWidth = sw, cap = StrokeCap.Round)
        drawLine(c, Offset(w * 0.86f, h * 0.68f), Offset(w * 0.18f, h * 0.68f), strokeWidth = sw, cap = StrokeCap.Round)
        drawLine(c, Offset(w * 0.38f, h * 0.50f), Offset(w * 0.16f, h * 0.68f), strokeWidth = sw, cap = StrokeCap.Round)
        drawLine(c, Offset(w * 0.38f, h * 0.86f), Offset(w * 0.16f, h * 0.68f), strokeWidth = sw, cap = StrokeCap.Round)
    }
}

@Composable
private fun ResyncPillButton(
    onClick: () -> Boolean,
    buttonSize: androidx.compose.ui.unit.Dp = 44.dp,
    modifier: Modifier = Modifier,
) {
    val scope = rememberCoroutineScope()
    val spin = remember { Animatable(0f) }

    PillIconButton(
        onClick = {
            if (onClick()) {
                scope.launch {
                    spin.snapTo(0f)
                    spin.animateTo(360f, spring(dampingRatio = 0.72f, stiffness = 260f))
                }
            }
        },
        buttonSize = buttonSize,
        modifier = modifier,
        extraRotationDeg = spin.value,
    ) {
        Canvas(modifier = Modifier.size(18.dp)) {
            val w = size.width
            val h = size.height
            val sw = h * 0.115f
            val c = Color.White.copy(alpha = 0.90f)
            val pad = sw * 1.1f
            drawArc(
                color = c,
                startAngle = -35f,
                sweepAngle = 290f,
                useCenter = false,
                topLeft = Offset(pad, pad),
                size = Size(w - pad * 2f, h - pad * 2f),
                style = Stroke(width = sw, cap = StrokeCap.Round),
            )
            // Crisp clockwise arrowhead pointing down-right at the -35° arc tip
            val angle = -35.0 * PI / 180.0
            val r = (w - pad * 2f) * 0.5f
            val tipX = w * 0.5f + r * cos(angle).toFloat()
            val tipY = h * 0.5f + r * sin(angle).toFloat()
            drawLine(c, Offset(tipX - w * 0.18f, tipY + h * 0.04f), Offset(tipX + w * 0.02f, tipY + h * 0.04f), strokeWidth = sw, cap = StrokeCap.Round)
            drawLine(c, Offset(tipX + w * 0.02f, tipY - h * 0.18f), Offset(tipX + w * 0.02f, tipY + h * 0.04f), strokeWidth = sw, cap = StrokeCap.Round)
        }
    }
}

private fun formatTime(ms: Long): String {
    val totalSeconds = (ms / 1000L).coerceAtLeast(0L)
    val minutes = totalSeconds / 60L
    val seconds = totalSeconds % 60L
    return "$minutes:${seconds.toString().padStart(2, '0')}"
}
