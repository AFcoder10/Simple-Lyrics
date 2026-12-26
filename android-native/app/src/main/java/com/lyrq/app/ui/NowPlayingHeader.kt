package com.lyrq.app.ui

import android.graphics.Bitmap
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.Crossfade
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lyrq.app.core.MediaState
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.cos
import kotlin.math.sin

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun NowPlayingHeader(
    mediaState: MediaState,
    artwork: Bitmap?,
    squareVideoUrl: String? = null,
    animatedArtworkEnabled: Boolean = false,
    hideArtworkSlot: Boolean = false,
    onArtworkClick: () -> Unit,
    onSettingsClick: () -> Unit,
    onRotateClick: () -> Unit = {},
    onNext: () -> Unit = {},
    onPrevious: () -> Unit = {},
    sharedTransitionScope: SharedTransitionScope? = null,
    animatedVisibilityScope: AnimatedVisibilityScope? = null,
    modifier: Modifier = Modifier,
) {
    val imageBitmap = remember(artwork) { artwork?.asImageBitmap() }
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val currentOnNext by rememberUpdatedState(onNext)
    val currentOnPrevious by rememberUpdatedState(onPrevious)
    val swipeOffsetPx = remember { Animatable(0f) }

    val artworkSharedMod = if (sharedTransitionScope != null && animatedVisibilityScope != null) {
        with(sharedTransitionScope) {
            Modifier.sharedBounds(
                sharedContentState = rememberSharedContentState(key = "album_art"),
                animatedVisibilityScope = animatedVisibilityScope,
                boundsTransform = { _, _ -> tween(durationMillis = 480) },
                resizeMode = SharedTransitionScope.ResizeMode.ScaleToBounds(ContentScale.Crop, Alignment.Center),
            )
        }
    } else {
        Modifier
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 10.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer { translationX = swipeOffsetPx.value },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // Artwork thumbnail slot (136dp + 6dp curve; ALWAYS keeps sharedBounds for FullScreen expand/shrink)
            Box(
                modifier = Modifier
                    .size(136.dp)
                    .then(artworkSharedMod)
                    .pointerInput(mediaState.isEmpty) {
                        if (mediaState.isEmpty) return@pointerInput
                        var totalDrag = 0f
                        detectHorizontalDragGestures(
                            onDragStart = { totalDrag = 0f },
                            onHorizontalDrag = { change, dragAmount ->
                                change.consume()
                                totalDrag += dragAmount
                                val visual = (totalDrag * 0.32f).coerceIn(-68f, 68f)
                                scope.launch { swipeOffsetPx.snapTo(visual) }
                            },
                            onDragEnd = {
                                when {
                                    totalDrag < -110f -> {
                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        currentOnNext()
                                    }
                                    totalDrag > 110f -> {
                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        currentOnPrevious()
                                    }
                                }
                                scope.launch {
                                    swipeOffsetPx.animateTo(
                                        targetValue = 0f,
                                        animationSpec = spring(dampingRatio = 0.68f, stiffness = 420f),
                                    )
                                }
                            },
                            onDragCancel = {
                                scope.launch {
                                    swipeOffsetPx.animateTo(
                                        targetValue = 0f,
                                        animationSpec = spring(dampingRatio = 0.68f, stiffness = 420f),
                                    )
                                }
                            },
                        )
                    }
                    .clip(RoundedCornerShape(6.dp))
                    .background(if (hideArtworkSlot) Color.Transparent else Color.White.copy(alpha = 0.1f))
                    .clickable(enabled = !mediaState.isEmpty, onClick = onArtworkClick),
                contentAlignment = Alignment.Center,
            ) {
                if (!hideArtworkSlot) {
                    val staticContent: @Composable () -> Unit = {
                        Crossfade(
                            targetState = imageBitmap,
                            animationSpec = tween(durationMillis = 520),
                            label = "header_art_fade",
                        ) { bmp ->
                            if (bmp != null) {
                                Image(
                                    bitmap = bmp,
                                    contentDescription = null,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize(),
                                )
                            } else {
                                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                    Text(
                                        text = "♪",
                                        color = Color.White.copy(alpha = 0.35f),
                                        fontSize = 26.sp,
                                    )
                                }
                            }
                        }
                    }

                    if (animatedArtworkEnabled && !squareVideoUrl.isNullOrBlank()) {
                        SquareAnimatedArtworkPlayer(
                            url = squareVideoUrl,
                            isPlaying = mediaState.isPlaying,
                            placeholder = staticContent,
                        )
                    } else {
                        staticContent()
                    }
                }
            }

            Spacer(modifier = Modifier.width(14.dp))

            // Title + Artist use the full width freed up by moving the gear icon to the top-right corner
            AnimatedContent(
                targetState = mediaState.trackKey,
                transitionSpec = { fadeIn() togetherWith fadeOut() },
                modifier = Modifier.weight(1f),
                label = "header_track",
            ) { _ ->
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    FadingMarqueeText(
                        text = if (mediaState.isEmpty) "Lyrq" else mediaState.title,
                        style = TextStyle(
                            fontFamily = DisplayFont,
                            color = Color.White,
                            fontSize = 22.sp,
                            fontWeight = FontWeight.Bold,
                        ),
                    )
                    if (!mediaState.isEmpty && mediaState.artist.isNotBlank()) {
                        FadingMarqueeText(
                            text = mediaState.artist,
                            style = TextStyle(
                                fontFamily = InterFont,
                                color = Color.White.copy(alpha = 0.65f),
                                fontSize = 17.sp,
                                fontWeight = FontWeight.Medium,
                            ),
                        )
                    }
                }
            }
        }

        // Rotate + Settings soft glass buttons (44dp touch targets, 36dp visual circles)
        Row(
            modifier = Modifier.align(Alignment.TopEnd),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clickable(onClick = onRotateClick),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(Color(0x2E000000))
                        .border(0.8.dp, Color(0x16FFFFFF), CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    RotateScreenIcon(
                        color = Color.White.copy(alpha = 0.78f),
                        toPortrait = false,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clickable(onClick = onSettingsClick),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(Color(0x2E000000))
                        .border(0.8.dp, Color(0x16FFFFFF), CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    GearIcon(
                        color = Color.White.copy(alpha = 0.78f),
                        modifier = Modifier.size(19.dp),
                    )
                }
            }
        }
    }
}

/**
 * Single-line text that scrolls smoothly in a seamless loop ONLY when wider than its container.
 * Uses draw-phase Offscreen DstIn fade: crisp left edge while resting, soft fades on both edges while moving.
 */
@Composable
internal fun FadingMarqueeText(
    text: String,
    style: TextStyle,
    centerWhenFits: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val textMeasurer = rememberTextMeasurer()
    var containerWidthPx by remember { mutableIntStateOf(0) }

    val layoutResult = remember(text, style, density) {
        textMeasurer.measure(
            text = AnnotatedString(text),
            style = style,
            maxLines = 1,
            softWrap = false,
        )
    }
    val textWidthPx = layoutResult.size.width
    val overflows = containerWidthPx > 0 && textWidthPx > containerWidthPx

    Box(
        modifier = modifier
            .fillMaxWidth()
            .onSizeChanged { containerWidthPx = it.width },
        contentAlignment = if (centerWhenFits && !overflows) Alignment.Center else Alignment.CenterStart,
    ) {
        if (!overflows) {
            Text(
                text = text,
                style = style,
                textAlign = if (centerWhenFits) TextAlign.Center else TextAlign.Start,
                maxLines = 1,
                softWrap = false,
            )
        } else {
            val gapPx = with(density) { 44.dp.toPx() }
            val cyclePx = textWidthPx + gapPx
            val velocityPxPerSec = with(density) { 32.dp.toPx() }
            val leftFadePx = with(density) { 14.dp.toPx() }
            val rightFadePx = with(density) { 26.dp.toPx() }
            val heightDp = with(density) { layoutResult.size.height.toDp() }
            val offset = remember(text, cyclePx) { Animatable(0f) }

            LaunchedEffect(text, cyclePx) {
                offset.snapTo(0f)
                val durationMs = ((cyclePx / velocityPxPerSec) * 1000f).toInt().coerceAtLeast(1000)
                while (true) {
                    delay(1600L)
                    offset.animateTo(
                        targetValue = cyclePx,
                        animationSpec = tween(durationMillis = durationMs, easing = LinearEasing),
                    )
                    offset.snapTo(0f)
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(heightDp)
                    .clipToBounds()
                    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                    .drawWithContent {
                        val shift = offset.value
                        translate(left = -shift) {
                            drawText(layoutResult)
                        }
                        translate(left = cyclePx - shift) {
                            drawText(layoutResult)
                        }

                        val w = size.width
                        if (w > 1f) {
                            val distFromRest = minOf(shift, (cyclePx - shift).coerceAtLeast(0f))
                            val activeLeft = distFromRest.coerceAtMost(leftFadePx).coerceAtMost(w * 0.25f)
                            val activeRight = rightFadePx.coerceAtMost(w * 0.35f)
                            val rightStop = (1f - activeRight / w).coerceIn(0f, 1f)
                            val fadeBrush = if (activeLeft >= 1f) {
                                val leftStop = (activeLeft / w).coerceIn(0f, rightStop)
                                Brush.horizontalGradient(
                                    0f to Color.Transparent,
                                    leftStop to Color.Black,
                                    rightStop to Color.Black,
                                    1f to Color.Transparent,
                                )
                            } else {
                                Brush.horizontalGradient(
                                    0f to Color.Black,
                                    rightStop to Color.Black,
                                    1f to Color.Transparent,
                                )
                            }
                            drawRect(brush = fadeBrush, blendMode = BlendMode.DstIn)
                        }
                    },
            )
        }
    }
}

@Composable
internal fun RotateScreenIcon(
    color: Color,
    toPortrait: Boolean,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val sw = size.minDimension * 0.11f
        val stroke = Stroke(width = sw, cap = StrokeCap.Round, join = StrokeJoin.Round)
        // Draw target orientation frame (landscape when in portrait, portrait when in landscape)
        if (toPortrait) {
            drawRoundRect(
                color = color,
                topLeft = Offset(w * 0.24f, h * 0.10f),
                size = androidx.compose.ui.geometry.Size(w * 0.52f, h * 0.80f),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(w * 0.12f, w * 0.12f),
                style = stroke,
            )
            drawLine(color, Offset(w * 0.42f, h * 0.76f), Offset(w * 0.58f, h * 0.76f), strokeWidth = sw, cap = StrokeCap.Round)
        } else {
            drawRoundRect(
                color = color,
                topLeft = Offset(w * 0.10f, h * 0.24f),
                size = androidx.compose.ui.geometry.Size(w * 0.80f, h * 0.52f),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(h * 0.12f, h * 0.12f),
                style = stroke,
            )
            drawLine(color, Offset(w * 0.76f, h * 0.42f), Offset(w * 0.76f, h * 0.58f), strokeWidth = sw, cap = StrokeCap.Round)
        }
    }
}

@Composable
internal fun GearIcon(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val cx = size.width / 2f
        val cy = size.height / 2f
        val rOuter = size.minDimension * 0.42f
        val rInner = size.minDimension * 0.28f
        val stroke = size.minDimension * 0.10f

        drawCircle(
            color = color,
            radius = rInner,
            center = Offset(cx, cy),
            style = Stroke(width = stroke),
        )
        for (i in 0 until 8) {
            val angle = (i * Math.PI / 4.0).toFloat()
            val start = Offset(
                cx + cos(angle) * (rInner + stroke * 0.35f),
                cy + sin(angle) * (rInner + stroke * 0.35f),
            )
            val end = Offset(cx + cos(angle) * rOuter, cy + sin(angle) * rOuter)
            drawLine(color = color, start = start, end = end, strokeWidth = stroke * 1.15f)
        }
    }
}
