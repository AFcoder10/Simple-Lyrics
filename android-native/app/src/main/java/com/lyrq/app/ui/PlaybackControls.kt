package com.lyrq.app.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import kotlin.math.cos
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun PlaybackControls(
    positionMs: Long,
    durationMs: Long,
    isPlaying: Boolean,
    visible: Boolean,
    onInteraction: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onSeekPreviewStart: () -> Unit,
    onSeekPreview: (Long) -> Unit,
    onSeekCommit: (Long) -> Unit,
    onLyricsSwitchClick: (() -> Unit)? = null,
    onQueueClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(260)),
        exit = fadeOut(tween(320)),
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
                .padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            SeekBar(
                positionMs = positionMs,
                durationMs = durationMs,
                onInteraction = onInteraction,
                onSeekPreviewStart = onSeekPreviewStart,
                onSeekPreview = onSeekPreview,
                onSeekCommit = onSeekCommit,
            )

            Spacer(modifier = Modifier.height(14.dp))

            Box(modifier = Modifier.fillMaxWidth()) {
                if (onLyricsSwitchClick != null) {
                    LyricsSwitchButton(
                        onClick = {
                            onInteraction()
                            onLyricsSwitchClick()
                        },
                        modifier = Modifier.align(Alignment.CenterStart),
                    )
                }

                Row(
                    modifier = Modifier.align(Alignment.Center),
                    horizontalArrangement = Arrangement.spacedBy(40.dp, Alignment.CenterHorizontally),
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

                if (onQueueClick != null) {
                    QueueButton(
                        onClick = {
                            onInteraction()
                            onQueueClick()
                        },
                        modifier = Modifier.align(Alignment.CenterEnd),
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))
        }
    }
}

@Composable
private fun SeekBar(
    positionMs: Long,
    durationMs: Long,
    onInteraction: () -> Unit,
    onSeekPreviewStart: () -> Unit,
    onSeekPreview: (Long) -> Unit,
    onSeekCommit: (Long) -> Unit,
) {
    val currentDuration by rememberUpdatedState(durationMs)
    val currentPosition by rememberUpdatedState(positionMs)
    val currentOnInteraction by rememberUpdatedState(onInteraction)
    val currentOnPreviewStart by rememberUpdatedState(onSeekPreviewStart)
    val currentOnPreview by rememberUpdatedState(onSeekPreview)
    val currentOnCommit by rememberUpdatedState(onSeekCommit)

    var isDragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(0f) }
    var trackWidthPx by remember { mutableFloatStateOf(1f) }

    val hasDuration = durationMs > 0L
    val liveFraction = if (hasDuration) {
        (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }
    val shownFraction = if (isDragging) dragFraction else liveFraction
    val shownPosMs = if (isDragging) (dragFraction * durationMs).toLong() else positionMs

    val trackHeight by animateDpAsState(
        targetValue = if (isDragging) 13.dp else 8.5.dp,
        animationSpec = tween(180),
        label = "track_height",
    )

    Column(modifier = Modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(42.dp)
                .onSizeChanged { trackWidthPx = it.width.toFloat().coerceAtLeast(1f) }
                .pointerInput(Unit) {
                    detectTapGestures { offset ->
                        val dur = currentDuration
                        if (dur <= 0L) return@detectTapGestures
                        currentOnInteraction()
                        val target = ((offset.x / trackWidthPx).coerceIn(0f, 1f) * dur).toLong()
                        currentOnCommit(target)
                    }
                }
                .pointerInput(Unit) {
                    detectHorizontalDragGestures(
                        onDragStart = { offset ->
                            val dur = currentDuration
                            if (dur <= 0L) return@detectHorizontalDragGestures
                            currentOnInteraction()
                            isDragging = true
                            dragFraction = (offset.x / trackWidthPx).coerceIn(0f, 1f)
                            currentOnPreviewStart()
                            currentOnPreview((dragFraction * dur).toLong())
                        },
                        onHorizontalDrag = { change, _ ->
                            val dur = currentDuration
                            if (dur <= 0L) return@detectHorizontalDragGestures
                            change.consume()
                            currentOnInteraction()
                            dragFraction = (change.position.x / trackWidthPx).coerceIn(0f, 1f)
                            currentOnPreview((dragFraction * dur).toLong())
                        },
                        onDragEnd = {
                            if (!isDragging) return@detectHorizontalDragGestures
                            currentOnInteraction()
                            val target = (dragFraction * currentDuration).toLong()
                            isDragging = false
                            currentOnCommit(target)
                        },
                        onDragCancel = {
                            if (!isDragging) return@detectHorizontalDragGestures
                            isDragging = false
                            currentOnCommit(currentPosition)
                        },
                    )
                },
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(trackHeight)
                    .clip(RoundedCornerShape(50))
                    .background(Color.White.copy(alpha = 0.16f)),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(shownFraction)
                        .fillMaxHeight()
                        .background(Color.White),
                )
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = formatTime(shownPosMs),
                fontFamily = DisplayFont,
                color = Color.White.copy(alpha = if (isDragging) 0.90f else 0.50f),
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
            )
            Text(
                text = formatTime(durationMs),
                fontFamily = DisplayFont,
                color = Color.White.copy(alpha = if (isDragging) 0.75f else 0.50f),
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
            )
        }
    }
}

@Composable
private fun PlayPauseButton(
    isPlaying: Boolean,
    onClick: () -> Unit,
) {
    // CRITICAL: use rememberUpdatedState + pointerInput(Unit) so 120fps recompositions
    // never restart the gesture coroutine and cancel taps!
    val currentOnClick by rememberUpdatedState(onClick)
    var pressed by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.88f else 1f,
        animationSpec = tween(180, easing = Easing { t -> 0.5f * (1f - cos(Math.PI * t).toFloat()) }),
        label = "pp_scale",
    )

    Box(
        modifier = Modifier
            .size(56.dp)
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
                    onTap = { currentOnClick() },
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        AnimatedContent(
            targetState = isPlaying,
            transitionSpec = {
                (fadeIn(tween(220)) + scaleIn(initialScale = 0.8f, animationSpec = tween(220))) togetherWith
                    (fadeOut(tween(180)) + scaleOut(targetScale = 0.8f, animationSpec = tween(180)))
            },
            label = "pp_icon",
        ) { playing ->
            Canvas(modifier = Modifier.size(40.dp)) {
                val w = size.width
                val h = size.height
                if (playing) {
                    val barW = w * 0.25f
                    val radius = CornerRadius(w * 0.1f, w * 0.1f)
                    drawRoundRect(
                        color = Color.White,
                        topLeft = Offset(w * 0.15f, h * 0.1f),
                        size = Size(barW, h * 0.8f),
                        cornerRadius = radius,
                    )
                    drawRoundRect(
                        color = Color.White,
                        topLeft = Offset(w * 0.85f - barW, h * 0.1f),
                        size = Size(barW, h * 0.8f),
                        cornerRadius = radius,
                    )
                } else {
                    val path = Path().apply {
                        moveTo(w * 0.25f, h * 0.15f)
                        lineTo(w * 0.85f, h * 0.5f)
                        lineTo(w * 0.25f, h * 0.85f)
                        close()
                    }
                    drawPath(path, Color.White)
                    drawPath(
                        path,
                        Color.White,
                        style = Stroke(width = w * 0.12f, join = StrokeJoin.Round),
                    )
                }
            }
        }
    }
}

@Composable
private fun TransportButton(
    isNext: Boolean,
    onClick: () -> Unit,
) {
    val currentOnClick by rememberUpdatedState(onClick)
    var pressed by remember { mutableStateOf(false) }
    val stretch by animateFloatAsState(
        targetValue = if (pressed) 1.38f else 1f,
        animationSpec = tween(
            durationMillis = if (pressed) 160 else 360,
            easing = Easing { t -> 0.5f * (1f - cos(Math.PI * t).toFloat()) },
        ),
        label = "skip_stretch",
    )

    Box(
        modifier = Modifier
            .size(56.dp)
            .graphicsLayer {
                scaleX = stretch
                scaleY = 1f - ((stretch - 1f) * 0.22f)
            }
            .pointerInput(Unit) {
                detectTapGestures(
                    onPress = {
                        pressed = true
                        tryAwaitRelease()
                        pressed = false
                    },
                    onTap = { currentOnClick() },
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.size(32.dp)) {
            val w = size.width
            val h = size.height
            val stroke = Stroke(width = w * 0.08f, join = StrokeJoin.Round)
            val radius = CornerRadius(w * 0.05f, w * 0.05f)

            if (isNext) {
                val p1 = Path().apply {
                    moveTo(w * 0.1f, h * 0.2f)
                    lineTo(w * 0.45f, h * 0.5f)
                    lineTo(w * 0.1f, h * 0.8f)
                    close()
                }
                val p2 = Path().apply {
                    moveTo(w * 0.45f, h * 0.2f)
                    lineTo(w * 0.8f, h * 0.5f)
                    lineTo(w * 0.45f, h * 0.8f)
                    close()
                }
                drawPath(p1, Color.White)
                drawPath(p1, Color.White, style = stroke)
                drawPath(p2, Color.White)
                drawPath(p2, Color.White, style = stroke)
                drawRoundRect(
                    color = Color.White,
                    topLeft = Offset(w * 0.85f, h * 0.15f),
                    size = Size(w * 0.1f, h * 0.7f),
                    cornerRadius = radius,
                )
            } else {
                drawRoundRect(
                    color = Color.White,
                    topLeft = Offset(w * 0.05f, h * 0.15f),
                    size = Size(w * 0.1f, h * 0.7f),
                    cornerRadius = radius,
                )
                val p1 = Path().apply {
                    moveTo(w * 0.55f, h * 0.2f)
                    lineTo(w * 0.2f, h * 0.5f)
                    lineTo(w * 0.55f, h * 0.8f)
                    close()
                }
                val p2 = Path().apply {
                    moveTo(w * 0.9f, h * 0.2f)
                    lineTo(w * 0.55f, h * 0.5f)
                    lineTo(w * 0.9f, h * 0.8f)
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
private fun LyricsSwitchButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val currentOnClick by rememberUpdatedState(onClick)
    var pressed by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.86f else 1f,
        animationSpec = tween(160),
        label = "lyr_switch_scale",
    )

    Box(
        modifier = modifier
            .size(44.dp)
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
                    onTap = { currentOnClick() },
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.size(22.dp)) {
            val w = size.width
            val h = size.height
            val sw = h * 0.10f
            val c = Color.White.copy(alpha = 0.85f)
            // Top right-pointing swap arrow (→)
            drawLine(c, Offset(w * 0.14f, h * 0.32f), Offset(w * 0.84f, h * 0.32f), strokeWidth = sw)
            drawLine(c, Offset(w * 0.64f, h * 0.14f), Offset(w * 0.86f, h * 0.32f), strokeWidth = sw)
            drawLine(c, Offset(w * 0.64f, h * 0.50f), Offset(w * 0.86f, h * 0.32f), strokeWidth = sw)
            // Bottom left-pointing swap arrow (←)
            drawLine(c, Offset(w * 0.86f, h * 0.68f), Offset(w * 0.16f, h * 0.68f), strokeWidth = sw)
            drawLine(c, Offset(w * 0.36f, h * 0.50f), Offset(w * 0.14f, h * 0.68f), strokeWidth = sw)
            drawLine(c, Offset(w * 0.36f, h * 0.86f), Offset(w * 0.14f, h * 0.68f), strokeWidth = sw)
        }
    }
}

@Composable
private fun QueueButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val currentOnClick by rememberUpdatedState(onClick)
    var pressed by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.86f else 1f,
        animationSpec = tween(160),
        label = "queue_scale",
    )

    Box(
        modifier = modifier
            .size(44.dp)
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
                    onTap = { currentOnClick() },
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.size(22.dp)) {
            val w = size.width
            val h = size.height
            val sw = h * 0.11f
            val c = Color.White.copy(alpha = 0.82f)
            drawCircle(c, radius = sw * 0.55f, center = Offset(w * 0.12f, h * 0.24f))
            drawLine(c, Offset(w * 0.28f, h * 0.24f), Offset(w * 0.92f, h * 0.24f), strokeWidth = sw)
            drawCircle(c, radius = sw * 0.55f, center = Offset(w * 0.12f, h * 0.52f))
            drawLine(c, Offset(w * 0.28f, h * 0.52f), Offset(w * 0.92f, h * 0.52f), strokeWidth = sw)
            drawCircle(c, radius = sw * 0.55f, center = Offset(w * 0.12f, h * 0.80f))
            drawLine(c, Offset(w * 0.28f, h * 0.80f), Offset(w * 0.72f, h * 0.80f), strokeWidth = sw)
        }
    }
}

private fun formatTime(ms: Long): String {
    val totalSeconds = (ms / 1000L).coerceAtLeast(0L)
    val minutes = totalSeconds / 60L
    val seconds = totalSeconds % 60L
    return "$minutes:${seconds.toString().padStart(2, '0')}"
}
