package com.lyrq.player.ui.nowplaying

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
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
import com.lyrq.player.ui.pressScale
import kotlin.math.abs

enum class NowPlayingMode {
    ARTWORK,
    LYRICS,
    QUEUE,
}

/**
 * Shared controls dock matching the uploaded reference controls UI ONLY:
 * - Thin sleek capsule scrubber (zero thumb, spring height expansion on drag)
 * - Elapsed | waveform + quality badge pill | negative remaining (tabular numerals)
 * - Centered double-chevron transport row (Prev / morphing Play-Pause / Next)
 * - Bottom 2-button bar: Lyrics bubble (left) & Queue list (right)
 *   (NO cast button; lyrics-provider switch button temporarily removed).
 */
@Composable
fun PlayerControlsDock(
    mode: NowPlayingMode,
    positionProvider: () -> Long,
    durationMs: Long,
    isPlaying: Boolean,
    qualityBadge: String?,
    hasPrevious: Boolean,
    hasNext: Boolean,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onSeekPreview: (Long?) -> Unit,
    onSeekCommit: (Long) -> Unit,
    onToggleLyrics: () -> Unit,
    onToggleQueue: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            // Absorb taps/drags inside the controls area so they never seek a lyric line underneath.
            .pointerInput(Unit) { detectTapGestures { } }
            .navigationBarsPadding()
            .padding(start = 26.dp, end = 26.dp, top = 8.dp, bottom = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        DockScrubber(
            positionProvider = positionProvider,
            durationMs = durationMs,
            qualityBadge = qualityBadge,
            onSeekPreview = onSeekPreview,
            onSeekCommit = onSeekCommit,
        )

        Spacer(Modifier.height(14.dp))

        // Centered transport row matching reference proportions
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(68.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            DoubleChevronButton(
                isNext = false,
                enabled = hasPrevious,
                onClick = onPrevious,
            )
            DockPlayPauseButton(
                isPlaying = isPlaying,
                onClick = onPlayPause,
            )
            DoubleChevronButton(
                isNext = true,
                enabled = hasNext,
                onClick = onNext,
            )
        }

        Spacer(Modifier.height(10.dp))

        // Bottom 2-button mode bar: Lyrics (left) & Queue (right) — NO cast button!
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .padding(horizontal = 24.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            ModeToggleButton(
                active = mode == NowPlayingMode.LYRICS,
                onClick = onToggleLyrics,
            ) { tint, active ->
                LyricsBubbleGlyph(color = tint, filled = active, modifier = Modifier.size(22.dp))
            }

            ModeToggleButton(
                active = mode == NowPlayingMode.QUEUE,
                onClick = onToggleQueue,
            ) { tint, _ ->
                QueueListGlyph(color = tint, modifier = Modifier.size(22.dp))
            }
        }
    }
}

@Composable
private fun DockScrubber(
    positionProvider: () -> Long,
    durationMs: Long,
    qualityBadge: String?,
    onSeekPreview: (Long?) -> Unit,
    onSeekCommit: (Long) -> Unit,
) {
    val currentPosState = rememberUpdatedState(positionProvider)
    val currentDuration by rememberUpdatedState(durationMs.coerceAtLeast(0L))
    val currentOnPreview by rememberUpdatedState(onSeekPreview)
    val currentOnCommit by rememberUpdatedState(onSeekCommit)
    val haptics = LocalHapticFeedback.current

    var isDragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(0f) }

    val thicknessDp = remember { Animatable(6f) }
    LaunchedEffect(isDragging) {
        thicknessDp.animateTo(
            targetValue = if (isDragging) 11f else 6f,
            animationSpec = spring(
                dampingRatio = if (isDragging) 0.58f else 0.72f,
                stiffness = if (isDragging) 460f else 360f,
            ),
        )
    }

    val elapsedText by remember {
        derivedStateOf {
            val ms = if (isDragging) (dragFraction * currentDuration).toLong() else currentPosState.value()
            formatClock(ms)
        }
    }
    val remainingText by remember {
        derivedStateOf {
            val dur = currentDuration
            if (dur <= 0L) return@derivedStateOf "-0:00"
            val pos = if (isDragging) (dragFraction * dur).toLong() else currentPosState.value()
            "-" + formatClock((dur - pos).coerceAtLeast(0L))
        }
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(30.dp)
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        var tapped = false
                        while (true) {
                            val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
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
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            currentOnCommit(((down.position.x / size.width).coerceIn(0f, 1f) * dur).toLong())
                        }
                    }
                }
                .pointerInput(Unit) {
                    detectHorizontalDragGestures(
                        onDragStart = { offset ->
                            if (currentDuration <= 0L || size.width <= 0) return@detectHorizontalDragGestures
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            isDragging = true
                            val frac = (offset.x / size.width).coerceIn(0f, 1f)
                            dragFraction = frac
                            currentOnPreview((frac * currentDuration).toLong())
                        },
                        onHorizontalDrag = { change, _ ->
                            if (!isDragging || size.width <= 0) return@detectHorizontalDragGestures
                            change.consume()
                            val frac = (change.position.x / size.width).coerceIn(0f, 1f)
                            dragFraction = frac
                            currentOnPreview((frac * currentDuration).toLong())
                        },
                        onDragEnd = {
                            if (!isDragging) return@detectHorizontalDragGestures
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            val target = (dragFraction * currentDuration).toLong()
                            isDragging = false
                            currentOnPreview(null)
                            currentOnCommit(target)
                        },
                        onDragCancel = {
                            isDragging = false
                            currentOnPreview(null)
                        },
                    )
                },
        ) {
            val barH = thicknessDp.value.dp.toPx().coerceAtLeast(2f)
            val top = (size.height - barH) * 0.5f
            val r = CornerRadius(barH * 0.5f, barH * 0.5f)
            drawRoundRect(
                color = Color.White.copy(alpha = 0.22f),
                topLeft = Offset(0f, top),
                size = Size(size.width, barH),
                cornerRadius = r,
            )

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
                clipPath(capsule) {
                    drawRect(
                        color = Color.White.copy(alpha = if (isDragging) 1f else 0.78f),
                        topLeft = Offset(0f, top),
                        size = Size((size.width * progress).coerceAtLeast(barH * 0.5f), barH),
                    )
                }
            }
        }

        val timeStyle = TextStyle(
            fontFamily = InterFont,
            fontSize = 11.5.sp,
            fontWeight = FontWeight.Medium,
            fontFeatureSettings = "tnum",
        )

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 2.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = elapsedText,
                style = timeStyle,
                color = Color.White.copy(alpha = if (isDragging) 0.96f else 0.55f),
                maxLines = 1,
                modifier = Modifier.widthIn(min = 42.dp),
            )

            if (!qualityBadge.isNullOrBlank()) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .background(Color.White.copy(alpha = 0.14f))
                        .padding(horizontal = 9.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    WaveformMiniGlyph(
                        color = Color.White.copy(alpha = 0.85f),
                        modifier = Modifier.size(width = 14.dp, height = 10.dp),
                    )
                    Text(
                        text = qualityBadge,
                        fontFamily = InterFont,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color.White.copy(alpha = 0.90f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            } else {
                Spacer(Modifier.weight(1f))
            }

            Text(
                text = remainingText,
                style = timeStyle,
                color = Color.White.copy(alpha = if (isDragging) 0.92f else 0.55f),
                textAlign = TextAlign.End,
                maxLines = 1,
                modifier = Modifier.widthIn(min = 42.dp),
            )
        }
    }
}

@Composable
private fun DockPlayPauseButton(
    isPlaying: Boolean,
    onClick: () -> Unit,
) {
    val currentOnClick by rememberUpdatedState(onClick)
    val haptics = LocalHapticFeedback.current
    var pressed by remember { mutableStateOf(false) }

    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.86f else 1f,
        animationSpec = if (pressed) tween(100) else spring(dampingRatio = 0.50f, stiffness = 460f),
        label = "dock_pp_scale",
    )
    val morph by animateFloatAsState(
        targetValue = if (isPlaying) 1f else 0f,
        animationSpec = spring(dampingRatio = 0.70f, stiffness = 380f),
        label = "dock_pp_morph",
    )

    Box(
        modifier = Modifier
            .size(68.dp)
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
        Canvas(modifier = Modifier.size(44.dp)) {
            val w = size.width
            val h = size.height
            val m = morph.coerceIn(0f, 1f)
            val stroke = Stroke(width = w * 0.095f, join = StrokeJoin.Round, cap = StrokeCap.Round)
            fun lerp(a: Float, b: Float) = a + (b - a) * m

            val leftPath = Path().apply {
                moveTo(w * lerp(0.24f, 0.21f), h * lerp(0.16f, 0.14f))
                lineTo(w * lerp(0.54f, 0.39f), h * lerp(0.33f, 0.14f))
                lineTo(w * lerp(0.54f, 0.39f), h * lerp(0.67f, 0.86f))
                lineTo(w * lerp(0.24f, 0.21f), h * lerp(0.84f, 0.86f))
                close()
            }
            val rightPath = Path().apply {
                moveTo(w * lerp(0.54f, 0.61f), h * lerp(0.33f, 0.14f))
                lineTo(w * lerp(0.84f, 0.79f), h * lerp(0.50f, 0.14f))
                lineTo(w * lerp(0.84f, 0.79f), h * lerp(0.50f, 0.86f))
                lineTo(w * lerp(0.54f, 0.61f), h * lerp(0.67f, 0.86f))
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
 * Reference-style rounded double-triangle transport button (◄◄ / ►►), dimmed when unavailable.
 */
@Composable
private fun DoubleChevronButton(
    isNext: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    val currentOnClick by rememberUpdatedState(onClick)
    val haptics = LocalHapticFeedback.current
    var pressed by remember { mutableStateOf(false) }

    val scale by animateFloatAsState(
        targetValue = if (pressed && enabled) 0.88f else 1f,
        animationSpec = if (pressed) tween(100) else spring(dampingRatio = 0.48f, stiffness = 480f),
        label = "dock_skip_scale",
    )
    val nudge by animateFloatAsState(
        targetValue = if (pressed && enabled) (if (isNext) 4f else -4f) else 0f,
        animationSpec = if (pressed) tween(100) else spring(dampingRatio = 0.50f, stiffness = 440f),
        label = "dock_skip_nudge",
    )

    Box(
        modifier = Modifier
            .size(62.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                translationX = nudge.dp.toPx()
                alpha = if (enabled) 1f else 0.30f
            }
            .pointerInput(enabled) {
                if (!enabled) return@pointerInput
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
            val stroke = Stroke(width = w * 0.085f, join = StrokeJoin.Round, cap = StrokeCap.Round)
            if (isNext) {
                val p1 = Path().apply {
                    moveTo(w * 0.12f, h * 0.24f)
                    lineTo(w * 0.50f, h * 0.50f)
                    lineTo(w * 0.12f, h * 0.76f)
                    close()
                }
                val p2 = Path().apply {
                    moveTo(w * 0.51f, h * 0.24f)
                    lineTo(w * 0.89f, h * 0.50f)
                    lineTo(w * 0.51f, h * 0.76f)
                    close()
                }
                drawPath(p1, Color.White)
                drawPath(p1, Color.White, style = stroke)
                drawPath(p2, Color.White)
                drawPath(p2, Color.White, style = stroke)
            } else {
                val p1 = Path().apply {
                    moveTo(w * 0.49f, h * 0.24f)
                    lineTo(w * 0.11f, h * 0.50f)
                    lineTo(w * 0.49f, h * 0.76f)
                    close()
                }
                val p2 = Path().apply {
                    moveTo(w * 0.88f, h * 0.24f)
                    lineTo(w * 0.50f, h * 0.50f)
                    lineTo(w * 0.88f, h * 0.76f)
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

@Composable
private fun ModeToggleButton(
    active: Boolean,
    onClick: () -> Unit,
    icon: @Composable (tint: Color, active: Boolean) -> Unit,
) {
    val haptics = LocalHapticFeedback.current
    val interaction = remember { MutableInteractionSource() }
    val bgAlpha by animateFloatAsState(if (active) 0.72f else 0f, tween(180), label = "mode_pill_bg")
    val tint = if (active) Color(0xFF1A1A20) else Color.White.copy(alpha = 0.72f)

    Box(
        modifier = Modifier
            .size(width = 44.dp, height = 38.dp)
            .pressScale(interaction, 0.88f)
            .clip(RoundedCornerShape(10.dp))
            .background(Color.White.copy(alpha = bgAlpha))
            .clickable(interactionSource = interaction, indication = null) {
                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onClick()
            },
        contentAlignment = Alignment.Center,
    ) {
        icon(tint, active)
    }
}

@Composable
private fun LyricsBubbleGlyph(
    color: Color,
    filled: Boolean,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val sw = w * 0.088f
        val bubble = Path().apply {
            moveTo(w * 0.22f, h * 0.14f)
            lineTo(w * 0.78f, h * 0.14f)
            quadraticTo(w * 0.90f, h * 0.14f, w * 0.90f, h * 0.27f)
            lineTo(w * 0.90f, h * 0.65f)
            quadraticTo(w * 0.90f, h * 0.78f, w * 0.78f, h * 0.78f)
            lineTo(w * 0.45f, h * 0.78f)
            lineTo(w * 0.26f, h * 0.94f)
            lineTo(w * 0.26f, h * 0.78f)
            lineTo(w * 0.22f, h * 0.78f)
            quadraticTo(w * 0.10f, h * 0.78f, w * 0.10f, h * 0.65f)
            lineTo(w * 0.10f, h * 0.27f)
            quadraticTo(w * 0.10f, h * 0.14f, w * 0.22f, h * 0.14f)
            close()
        }
        val quoteColor = if (filled) Color.White else color
        if (filled) {
            drawPath(bubble, color = color)
        } else {
            drawPath(bubble, color = color, style = Stroke(width = sw, join = StrokeJoin.Round, cap = StrokeCap.Round))
        }
        // Two crisp quote marks inside the bubble
        val dotR = w * 0.055f
        listOf(0.39f, 0.61f).forEach { cx ->
            drawCircle(quoteColor, radius = dotR, center = Offset(w * cx, h * 0.41f))
            drawLine(
                color = quoteColor,
                start = Offset(w * (cx + 0.025f), h * 0.44f),
                end = Offset(w * (cx - 0.04f), h * 0.56f),
                strokeWidth = w * 0.06f,
                cap = StrokeCap.Round,
            )
        }
    }
}

@Composable
private fun QueueListGlyph(
    color: Color,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val sw = h * 0.095f
        val dotR = h * 0.065f
        listOf(0.24f, 0.50f, 0.76f).forEach { fy ->
            val y = h * fy
            drawCircle(color, radius = dotR, center = Offset(w * 0.14f, y))
            drawLine(
                color = color,
                start = Offset(w * 0.34f, y),
                end = Offset(w * 0.90f, y),
                strokeWidth = sw,
                cap = StrokeCap.Round,
            )
        }
    }
}

@Composable
private fun WaveformMiniGlyph(
    color: Color,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val sw = h * 0.13f
        val path1 = Path().apply {
            moveTo(0f, h * 0.56f)
            cubicTo(w * 0.28f, h * 0.05f, w * 0.65f, h * 0.98f, w, h * 0.38f)
        }
        val path2 = Path().apply {
            moveTo(0f, h * 0.34f)
            cubicTo(w * 0.35f, h * 0.95f, w * 0.70f, h * 0.06f, w, h * 0.62f)
        }
        drawPath(path1, color = color.copy(alpha = 0.85f), style = Stroke(width = sw, cap = StrokeCap.Round))
        drawPath(path2, color = color.copy(alpha = 0.55f), style = Stroke(width = sw * 0.8f, cap = StrokeCap.Round))
    }
}

private fun formatClock(ms: Long): String {
    val totalSeconds = (ms / 1000L).coerceAtLeast(0L)
    val minutes = totalSeconds / 60L
    val seconds = totalSeconds % 60L
    return "$minutes:${seconds.toString().padStart(2, '0')}"
}
