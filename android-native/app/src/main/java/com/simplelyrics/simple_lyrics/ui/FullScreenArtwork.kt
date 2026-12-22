package com.simplelyrics.simple_lyrics.ui

import android.graphics.Bitmap
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.simplelyrics.simple_lyrics.core.MediaState
import com.simplelyrics.simple_lyrics.data.SettingsStore

/**
 * Full-screen artwork modal matching Flutter's FullScreenArtwork:
 * - Static: centered rounded artwork card with shadow & calm pause scale
 * - Live: full-bleed 3:4 looping HLS video with smooth S-curve fade into a
 *   blurred ambient lower half, left-aligned metadata, and pause veil
 * - Pull-down to dismiss, horizontal swipe to skip, tap backdrop to dismiss
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun FullScreenArtwork(
    mediaState: MediaState,
    artwork: Bitmap?,
    tallVideoUrl: String?,
    positionMs: Long,
    animatedEnabled: Boolean,
    showBgInFullScreen: Boolean,
    onDismiss: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onSeekPreviewStart: () -> Unit,
    onSeekPreview: (Long) -> Unit,
    onSeekCommit: (Long) -> Unit,
    sharedTransitionScope: SharedTransitionScope? = null,
    animatedVisibilityScope: AnimatedVisibilityScope? = null,
) {
    val isLive = animatedEnabled && !tallVideoUrl.isNullOrBlank()
    val isPlaying = mediaState.isPlaying
    val imageBitmap = remember(artwork) { artwork?.asImageBitmap() }

    val currentOnDismiss by rememberUpdatedState(onDismiss)
    val currentOnNext by rememberUpdatedState(onNext)
    val currentOnPrevious by rememberUpdatedState(onPrevious)

    var dragY by remember { mutableFloatStateOf(0f) }
    var dragX by remember { mutableFloatStateOf(0f) }
    var reflectionBitmap by remember { mutableStateOf<Bitmap?>(null) }

    DisposableEffect(Unit) {
        SettingsStore.setFullScreenArtworkOpen(true)
        onDispose { SettingsStore.setFullScreenArtworkOpen(false) }
    }

    val cardScale by animateFloatAsState(
        targetValue = if (isLive) 1f else if (isPlaying) 1f else 0.88f,
        animationSpec = tween(420),
        label = "fs_card_scale",
    )
    val pauseVeilAlpha by animateFloatAsState(
        targetValue = if (isPlaying) 0.04f else 0.22f,
        animationSpec = tween(400),
        label = "fs_pause_veil",
    )
    val cardRadius by animateDpAsState(
        targetValue = if (isLive) 0.dp else 12.dp,
        animationSpec = tween(450),
        label = "fs_card_radius",
    )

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

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer {
                translationY = dragY.coerceAtLeast(0f)
                val progress = (dragY / (size.height * 0.5f)).coerceIn(0f, 1f)
                alpha = 1f - progress * 0.35f
            }
            .background(
                if (!isLive || showBgInFullScreen) {
                    Color.Black.copy(alpha = 0.16f)
                } else {
                    Color(0xFF0A0A0A)
                },
            ),
    ) {
        val screenW = maxWidth
        val screenH = maxHeight
        val cardSize = (screenW - 56.dp).coerceAtMost(360.dp)
        val liveVideoHeight = screenW * (4f / 3f)
        val liveFadeHeight = (screenW * 0.56f).coerceIn(180.dp, 260.dp)
        val reflectionTop = (liveVideoHeight - liveFadeHeight - 24.dp).coerceIn(0.dp, screenH)

        // 1. Live full-screen bottom reflection (1:1 Flutter AnimatedArtworkReflection match):
        //    blurred album-art glow underneath + mirrored bottom 72% live video strip
        //    positioned right from (liveVideoHeight - liveFadeHeight - 24.dp) to bottom.
        if (isLive && !showBgInFullScreen) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height((screenH - reflectionTop).coerceAtLeast(1.dp))
                    .align(Alignment.BottomCenter)
                    .clipToBounds(),
            ) {
                if (imageBitmap != null) {
                    Image(
                        bitmap = imageBitmap,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                scaleX = 1.25f
                                scaleY = 1.25f
                            }
                            .blur(46.dp, edgeTreatment = BlurredEdgeTreatment.Rectangle),
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    0.0f to Color(0x28000000),
                                    1.0f to Color(0x55000000),
                                ),
                            ),
                    )
                }

                val reflImg = remember(reflectionBitmap) { reflectionBitmap?.asImageBitmap() }
                if (reflImg != null) {
                    Image(
                        bitmap = reflImg,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        alpha = 0.68f,
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                scaleX = 1.08f
                                scaleY = -1.08f
                            }
                            .blur(24.dp, edgeTreatment = BlurredEdgeTreatment.Rectangle),
                    )
                }

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                0.0f to Color(0x00000000),
                                0.52f to Color(0x22000000),
                                1.0f to Color(0x52000000),
                            ),
                        ),
                )
            }
        }

        // 2. Artwork stage (live full-bleed 3:4 video <-> static centered card)
        if (isLive) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clipToBounds()
                    .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                    .drawWithContent {
                        drawContent()
                        val videoBottomPx = size.width * (4f / 3f)
                        val fadeHeightPx = (size.width * 0.56f).coerceIn(180.dp.toPx(), 260.dp.toPx())
                        val fadeStart = ((videoBottomPx - fadeHeightPx) / size.height).coerceIn(0f, 0.9f)
                        val fadeEnd = (videoBottomPx / size.height).coerceIn(fadeStart + 0.02f, 1f)
                        val span = fadeEnd - fadeStart

                        // Exact Flutter multi-stop S-curve fade
                        drawRect(
                            brush = Brush.verticalGradient(
                                0f to Color.Black,
                                fadeStart to Color.Black,
                                (fadeStart + span * 0.28f) to Color(0xD8000000),
                                (fadeStart + span * 0.58f) to Color(0x78000000),
                                (fadeStart + span * 0.82f) to Color(0x26000000),
                                fadeEnd to Color.Transparent,
                                1f to Color.Transparent,
                            ),
                            blendMode = BlendMode.DstIn,
                        )
                    },
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(3f / 4f)
                        .align(Alignment.TopCenter)
                        .graphicsLayer {
                            // Slight overscan prevents background rim peeking at side/top edges
                            scaleX = 1.03f
                            scaleY = 1.03f
                        }
                        .then(artworkSharedMod),
                ) {
                    AnimatedArtworkPlayer(
                        url = tallVideoUrl!!,
                        isPlaying = isPlaying,
                        onReflectionFrame = { frame -> reflectionBitmap = frame },
                        placeholder = {
                            if (imageBitmap != null) {
                                Image(
                                    bitmap = imageBitmap,
                                    contentDescription = null,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize(),
                                )
                            }
                        },
                    )
                }
            }

            // Calm pause veil
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = pauseVeilAlpha)),
            )
        } else {
            val effectiveCardSize = cardSize * cardScale
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(bottom = screenH * 0.22f),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .width(effectiveCardSize)
                        .height(effectiveCardSize)
                        .then(artworkSharedMod)
                        .shadow(
                            elevation = if (isPlaying) 24.dp else 12.dp,
                            shape = RoundedCornerShape(cardRadius),
                            clip = false,
                        )
                        .clip(RoundedCornerShape(cardRadius))
                        .background(Color.White.copy(alpha = 0.08f)),
                    contentAlignment = Alignment.Center,
                ) {
                    if (imageBitmap != null) {
                        Image(
                            bitmap = imageBitmap,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else {
                        Text(
                            text = "♪",
                            color = Color.White.copy(alpha = 0.25f),
                            fontSize = 64.sp,
                        )
                    }
                }
            }
        }

        // 3. Tap / Pull-Down Dismiss / Swipe-to-Skip gesture layer
        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    detectTapGestures { currentOnDismiss() }
                }
                .pointerInput(Unit) {
                    detectVerticalDragGestures(
                        onVerticalDrag = { change, delta ->
                            val next = (dragY + delta).coerceAtLeast(0f)
                            if (next > 0f) change.consume()
                            dragY = next
                        },
                        onDragEnd = {
                            if (dragY > 180f) {
                                currentOnDismiss()
                            } else {
                                dragY = 0f
                            }
                        },
                        onDragCancel = { dragY = 0f },
                    )
                }
                .pointerInput(Unit) {
                    detectHorizontalDragGestures(
                        onHorizontalDrag = { _, delta -> dragX += delta },
                        onDragEnd = {
                            when {
                                dragX < -120f -> currentOnNext()
                                dragX > 120f -> currentOnPrevious()
                            }
                            dragX = 0f
                        },
                        onDragCancel = { dragX = 0f },
                    )
                },
        )

        // 4. Metadata + Controls overlay
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.BottomCenter),
            horizontalAlignment = if (isLive) Alignment.Start else Alignment.CenterHorizontally,
        ) {
            AnimatedContent(
                targetState = "${mediaState.title}|${mediaState.artist}|$isLive",
                transitionSpec = {
                    (fadeIn(tween(260)) + slideInVertically { it / 6 }) togetherWith
                        (fadeOut(tween(200)) + slideOutVertically { -it / 8 })
                },
                label = "fs_meta",
            ) { _ ->
                val pad = if (isLive) 24.dp else 40.dp
                val align = if (isLive) TextAlign.Left else TextAlign.Center
                val shadow = if (isLive) {
                    Shadow(color = Color(0x66000000), offset = Offset(0f, 2f), blurRadius = 14f)
                } else {
                    null
                }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = pad),
                    horizontalAlignment = if (isLive) Alignment.Start else Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = mediaState.title,
                        style = TextStyle(
                            fontFamily = DisplayFont,
                            color = Color.White,
                            fontSize = if (isLive) 23.sp else 24.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = (-0.5).sp,
                            shadow = shadow,
                        ),
                        textAlign = align,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = mediaState.artist,
                        style = TextStyle(
                            fontFamily = InterFont,
                            color = Color.White.copy(alpha = if (isLive) 0.80f else 0.75f),
                            fontSize = if (isLive) 17.sp else 16.sp,
                            fontWeight = if (isLive) FontWeight.Medium else FontWeight.Normal,
                            shadow = shadow,
                        ),
                        textAlign = align,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            PlaybackControls(
                positionMs = positionMs,
                durationMs = mediaState.durationMs,
                isPlaying = isPlaying,
                visible = true,
                onInteraction = {},
                onPlayPause = onPlayPause,
                onNext = onNext,
                onPrevious = onPrevious,
                onSeekPreviewStart = onSeekPreviewStart,
                onSeekPreview = onSeekPreview,
                onSeekCommit = onSeekCommit,
            )
        }
    }
}
