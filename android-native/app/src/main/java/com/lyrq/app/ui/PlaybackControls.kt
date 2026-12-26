package com.lyrq.app.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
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
import androidx.compose.material3.Text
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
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

// Pure-GPU 3D Liquid Glass palette (zero backdrop blur passes -> zero frame drops on mid-range GPUs).
private val GlassBodyBrush = Brush.verticalGradient(
    0.0f to Color(0x522C2C36),
    0.48f to Color(0x66121218),
    1.0f to Color(0x5922222C),
)
private val GlassTopSpecBrush = Brush.verticalGradient(
    0.0f to Color.White.copy(alpha = 0.24f),
    0.45f to Color.White.copy(alpha = 0.05f),
    1.0f to Color.Transparent,
)
private val GlassBottomBounceBrush = Brush.verticalGradient(
    0.0f to Color.Transparent,
    0.55f to Color.White.copy(alpha = 0.04f),
    1.0f to Color.White.copy(alpha = 0.16f),
)
private val GlassOuterRimBrush = Brush.verticalGradient(
    0.0f to Color.White.copy(alpha = 0.50f),
    0.28f to Color.White.copy(alpha = 0.14f),
    0.62f to Color.White.copy(alpha = 0.07f),
    1.0f to Color.White.copy(alpha = 0.32f),
)
private val GlassInnerShadowBrush = Brush.verticalGradient(
    0.0f to Color.Black.copy(alpha = 0.32f),
    0.5f to Color.Black.copy(alpha = 0.08f),
    1.0f to Color.Black.copy(alpha = 0.26f),
)
private val FillGlossBrush = Brush.verticalGradient(
    0.0f to Color.White.copy(alpha = 0.45f),
    0.52f to Color.Transparent,
)

private val SeekRestHeightDp = 10.5f
private val SeekDragHeightDp = 17.5f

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
    onResyncClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(240)) + slideInVertically(tween(300)) { it / 5 },
        exit = fadeOut(tween(220)) + slideOutVertically(tween(240)) { it / 6 },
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
                .navigationBarsPadding()
                .padding(start = 22.dp, end = 22.dp, top = 16.dp, bottom = 22.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            LiquidGlassSeekBar(
                positionProvider = positionProvider,
                durationMs = durationMs,
                activeProviderLabel = activeProviderLabel,
                onInteraction = onInteraction,
                onSeekCommit = onSeekCommit,
            )

            Spacer(modifier = Modifier.height(14.dp))

            val hasSideActions = onLyricsSwitchClick != null || onResyncClick != null

            // Single unified pure-GPU 3D Liquid Glass pill container around all transport controls
            // (hugs Prev/Play/Next neatly on Full Screen Artwork; spans full row with side actions on Home).
            Box(
                modifier = Modifier
                    .then(if (hasSideActions) Modifier.fillMaxWidth() else Modifier)
                    .height(68.dp)
                    .drawBehind {
                        val h = size.height
                        val w = size.width
                        val r = CornerRadius(h * 0.5f, h * 0.5f)
                        val capsule = Path().apply {
                            addRoundRect(RoundRect(0f, 0f, w, h, r))
                        }

                        // Soft layered ambient + contact drop shadows so the glass pill floats in 3D
                        drawRoundRect(
                            color = Color.Black.copy(alpha = 0.12f),
                            topLeft = Offset(-3.dp.toPx(), 6.dp.toPx()),
                            size = Size(w + 6.dp.toPx(), h + 4.dp.toPx()),
                            cornerRadius = CornerRadius((h + 4.dp.toPx()) * 0.5f, (h + 4.dp.toPx()) * 0.5f),
                        )
                        drawRoundRect(
                            color = Color.Black.copy(alpha = 0.20f),
                            topLeft = Offset(0f, 3.dp.toPx()),
                            size = Size(w, h),
                            cornerRadius = r,
                        )

                        // Deep translucent frosted body
                        drawRoundRect(brush = GlassBodyBrush, size = size, cornerRadius = r)

                        // Curved top specular highlight + bottom caustic bounce clipped inside capsule
                        clipPath(capsule) {
                            val topBandH = h * 0.48f
                            drawRoundRect(
                                brush = GlassTopSpecBrush,
                                topLeft = Offset(2.dp.toPx(), 1.dp.toPx()),
                                size = Size((w - 4.dp.toPx()).coerceAtLeast(0f), topBandH),
                                cornerRadius = CornerRadius(topBandH * 0.5f, topBandH * 0.5f),
                            )
                            val botBandH = h * 0.34f
                            drawRoundRect(
                                brush = GlassBottomBounceBrush,
                                topLeft = Offset(3.dp.toPx(), h - botBandH - 1.dp.toPx()),
                                size = Size((w - 6.dp.toPx()).coerceAtLeast(0f), botBandH),
                                cornerRadius = CornerRadius(botBandH * 0.5f, botBandH * 0.5f),
                            )
                        }

                        // Dual beveled rim (inner shadow thickness + crisp bright outer specular rim)
                        val innerStroke = 0.9.dp.toPx()
                        val innerInset = 1.6.dp.toPx()
                        drawRoundRect(
                            brush = GlassInnerShadowBrush,
                            topLeft = Offset(innerInset, innerInset),
                            size = Size((w - innerInset * 2f).coerceAtLeast(0f), (h - innerInset * 2f).coerceAtLeast(0f)),
                            cornerRadius = CornerRadius((h - innerInset * 2f) * 0.5f, (h - innerInset * 2f) * 0.5f),
                            style = Stroke(width = innerStroke),
                        )
                        val outerStroke = 1.15.dp.toPx()
                        val halfOuter = outerStroke * 0.5f
                        drawRoundRect(
                            brush = GlassOuterRimBrush,
                            topLeft = Offset(halfOuter, halfOuter),
                            size = Size((w - outerStroke).coerceAtLeast(0f), (h - outerStroke).coerceAtLeast(0f)),
                            cornerRadius = CornerRadius((h - outerStroke) * 0.5f, (h - outerStroke) * 0.5f),
                            style = Stroke(width = outerStroke),
                        )
                    }
                    .padding(horizontal = if (hasSideActions) 12.dp else 22.dp),
                contentAlignment = Alignment.Center,
            ) {
                if (hasSideActions) {
                    if (onLyricsSwitchClick != null) {
                        PillIconButton(
                            onClick = {
                                onInteraction()
                                onLyricsSwitchClick()
                            },
                            modifier = Modifier.align(Alignment.CenterStart),
                        ) {
                            SwapGlyph()
                        }
                    }

                    Row(
                        modifier = Modifier.align(Alignment.Center),
                        horizontalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        TransportButton(isNext = false) {
                            onInteraction()
                            onPrevious()
                        }
                        PlayPauseButton(isPlaying = isPlaying) {
                            onInteraction()
                            onPlayPause()
                        }
                        TransportButton(isNext = true) {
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
                            modifier = Modifier.align(Alignment.CenterEnd),
                        )
                    }
                } else {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        TransportButton(isNext = false) {
                            onInteraction()
                            onPrevious()
                        }
                        PlayPauseButton(isPlaying = isPlaying) {
                            onInteraction()
                            onPlayPause()
                        }
                        TransportButton(isNext = true) {
                            onInteraction()
                            onNext()
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(6.dp))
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
) {
    val currentPosState = rememberUpdatedState(positionProvider)
    val currentDuration by rememberUpdatedState(durationMs.coerceAtLeast(0L))
    val currentOnInteraction by rememberUpdatedState(onInteraction)
    val currentOnCommit by rememberUpdatedState(onSeekCommit)
    val haptics = LocalHapticFeedback.current

    var isDragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(0f) }

    val thicknessDp = remember { Animatable(SeekRestHeightDp) }
    LaunchedEffect(isDragging) {
        thicknessDp.animateTo(
            targetValue = if (isDragging) SeekDragHeightDp else SeekRestHeightDp,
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

    val barStretch by animateFloatAsState(
        targetValue = if (isDragging) 1.012f else 1f,
        animationSpec = spring(dampingRatio = 0.58f, stiffness = 420f),
        label = "seek_bar_stretch",
    )

    Column(modifier = Modifier.fillMaxWidth()) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(42.dp)
                .graphicsLayer {
                    scaleX = barStretch
                }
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

            // Subtle 3D drop shadow + deep frosted Liquid Glass track
            drawRoundRect(
                color = Color.Black.copy(alpha = 0.22f),
                topLeft = Offset(0f, top + 2.dp.toPx()),
                size = barSize,
                cornerRadius = r,
            )
            drawRoundRect(brush = GlassBodyBrush, topLeft = barOffset, size = barSize, cornerRadius = r)
            drawRoundRect(brush = GlassTopSpecBrush, topLeft = barOffset, size = Size(size.width, barH * 0.55f), cornerRadius = r)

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
                clipPath(capsule) {
                    drawRect(
                        color = Color.White.copy(alpha = if (isDragging) 0.99f else 0.92f),
                        topLeft = barOffset,
                        size = Size(fillW, barH),
                    )
                    // Subtle liquid-glass top specular edge inside the filled region
                    drawRect(
                        brush = FillGlossBrush,
                        topLeft = barOffset,
                        size = Size(fillW, barH * 0.45f),
                    )
                }
            }

            // Crisp 1dp 3D beveled outer rim (top brighter, bottom bounce glow)
            val strokePx = 1.dp.toPx()
            val halfStroke = strokePx * 0.5f
            drawRoundRect(
                brush = GlassOuterRimBrush,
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
            .size(64.dp)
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
        Canvas(modifier = Modifier.size(38.dp)) {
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
            .size(56.dp)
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
        Canvas(modifier = Modifier.size(32.dp)) {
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
            .size(44.dp)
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
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val scope = rememberCoroutineScope()
    val spin = remember { Animatable(0f) }

    PillIconButton(
        onClick = {
            scope.launch {
                spin.snapTo(0f)
                spin.animateTo(360f, spring(dampingRatio = 0.72f, stiffness = 260f))
            }
            onClick()
        },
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
