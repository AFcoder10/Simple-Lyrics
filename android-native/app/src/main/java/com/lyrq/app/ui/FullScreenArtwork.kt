package com.lyrq.app.ui

import android.graphics.Bitmap
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.Crossfade
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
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
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.graphics.FilterQuality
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
import com.lyrq.app.core.MediaState
import com.lyrq.app.data.SettingsStore
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource
import dev.chrisbanes.haze.rememberHazeState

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
    positionProvider: () -> Long,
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
    isCanvas: Boolean = false,
    accentColor: Color? = null,
    hazeState: HazeState? = null,
    liquidGlassEnabled: Boolean = false,
    parallaxState: ParallaxState? = null,
    onMotionError: (() -> Unit)? = null,
) {
    val fsHazeState = rememberHazeState()
    val effectiveHazeState = if (showBgInFullScreen && !isCanvas && hazeState != null) hazeState else fsHazeState
    val isLive = animatedEnabled && !tallVideoUrl.isNullOrBlank()
    val isPlaying = mediaState.isPlaying
    val imageBitmap = remember(artwork) { artwork?.asImageBitmap() }
    val blurredBackdropBitmap = remember(artwork) {
        artwork?.let { blurBitmapFast(it, targetW = 64, targetH = 64, radius = 8, passes = 2)?.asImageBitmap() }
    }

    val currentOnDismiss by rememberUpdatedState(onDismiss)
    val currentOnNext by rememberUpdatedState(onNext)
    val currentOnPrevious by rememberUpdatedState(onPrevious)

    var dragY by remember { mutableFloatStateOf(0f) }
    var dragX by remember { mutableFloatStateOf(0f) }
    val reflectionState = remember { mutableStateOf<Bitmap?>(null) }
    val fluidEase = remember { CubicBezierEasing(0.32f, 0f, 0.22f, 1f) }

    LaunchedEffect(tallVideoUrl) {
        reflectionState.value = null
    }

    val cardScale by animateFloatAsState(
        targetValue = if (isLive) 1f else if (isPlaying) 1f else 0.88f,
        animationSpec = tween(420, easing = fluidEase),
        label = "fs_card_scale",
    )
    val pauseVeilAlpha by animateFloatAsState(
        targetValue = if (isPlaying) (if (isCanvas && isLive) 0f else 0.04f) else 0.22f,
        animationSpec = tween(400, easing = fluidEase),
        label = "fs_pause_veil",
    )
    val cardRadius by animateDpAsState(
        targetValue = if (isLive) 0.dp else 12.dp,
        animationSpec = tween(440, easing = fluidEase),
        label = "fs_card_radius",
    )
    val liveScrimAlpha by animateFloatAsState(
        targetValue = if (!isLive || showBgInFullScreen) 0f else 1f,
        animationSpec = tween(460, easing = fluidEase),
        label = "fs_live_scrim",
    )

    // Keep live TextureView unwarped at native 3:4 geometry: dissolve it cleanly in on open
    // and out before the clean static artwork card glides back into NowPlayingHeader on close.
    val liveReveal = if (animatedVisibilityScope != null) {
        val v by animatedVisibilityScope.transition.animateFloat(
            transitionSpec = {
                if (targetState == EnterExitState.Visible) {
                    tween(durationMillis = 360, delayMillis = 120, easing = fluidEase)
                } else {
                    tween(durationMillis = 200, easing = fluidEase)
                }
            },
            label = "fs_live_reveal",
        ) { state ->
            if (state == EnterExitState.Visible) 1f else 0f
        }
        v
    } else {
        1f
    }

    val artworkSharedMod = if (sharedTransitionScope != null && animatedVisibilityScope != null) {
        with(sharedTransitionScope) {
            Modifier.sharedBounds(
                sharedContentState = rememberSharedContentState(key = "album_art"),
                animatedVisibilityScope = animatedVisibilityScope,
                boundsTransform = { _, _ -> tween(durationMillis = 440, easing = fluidEase) },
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
            .background(Color.Black.copy(alpha = 0.16f))
            .background(Color(0xFF0A0A0A).copy(alpha = liveScrimAlpha * liveReveal)),
    ) {
        val screenW = maxWidth
        val screenH = maxHeight
        val cardSize = (screenW - 32.dp).coerceAtMost(396.dp)
        val liveVideoHeight = screenW * (4f / 3f)
        val liveFadeHeight = (screenW * 0.56f).coerceIn(180.dp, 260.dp)
        val reflectionTop = (liveVideoHeight - liveFadeHeight - 24.dp).coerceIn(0.dp, screenH)

        if (isLive && isCanvas) {
            Box(modifier = Modifier.fillMaxSize().hazeSource(fsHazeState)) {
                // Static artwork anchor for sharedBounds (never warps TextureView!).
                // Fades cleanly into the full-bleed 9:16 Spotify Canvas with zero bottom effect.
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .then(artworkSharedMod)
                        .graphicsLayer { alpha = (1f - liveReveal).coerceIn(0f, 1f) },
                ) {
                    if (liveReveal < 0.99f) {
                        Crossfade(
                            targetState = imageBitmap,
                            animationSpec = tween(420),
                            label = "fs_canvas_anchor_fade",
                        ) { bmp ->
                            if (bmp != null) {
                                Image(
                                    bitmap = bmp,
                                    contentDescription = null,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize(),
                                )
                            }
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer { alpha = liveReveal },
                ) {
                    val activeUrl = tallVideoUrl
                    if (!activeUrl.isNullOrBlank()) {
                        AnimatedArtworkPlayer(
                            url = activeUrl,
                            isPlaying = isPlaying,
                            centerCrop = true,
                            onPlaybackError = onMotionError,
                            placeholder = {
                                Crossfade(
                                    targetState = imageBitmap,
                                    animationSpec = tween(420),
                                    label = "fs_canvas_placeholder_fade",
                                ) { bmp ->
                                    if (bmp != null) {
                                        Image(
                                            bitmap = bmp,
                                            contentDescription = null,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize(),
                                        )
                                    }
                                }
                            },
                            modifier = Modifier.fillMaxSize(),
                        )
                    }

                    if (pauseVeilAlpha > 0.001f) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(Color.Black.copy(alpha = pauseVeilAlpha)),
                        )
                    }
                }
            }
        } else if (isLive) {
                Box(modifier = Modifier.fillMaxSize().hazeSource(fsHazeState)) {
                    // Clean static artwork anchor for sharedBounds (never warps TextureView!).
                    // Only draw its bitmap while transitioning so steady live playback has zero overdraw.
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .aspectRatio(3f / 4f)
                            .align(Alignment.TopCenter)
                            .then(artworkSharedMod)
                            .graphicsLayer { alpha = (1f - liveReveal).coerceIn(0f, 1f) }
                            .clip(RoundedCornerShape(6.dp)),
                    ) {
                        if (liveReveal < 0.99f) {
                            Crossfade(
                                targetState = imageBitmap,
                                animationSpec = tween(420),
                                label = "fs_live_anchor_fade",
                            ) { bmp ->
                                if (bmp != null) {
                                    Image(
                                        bitmap = bmp,
                                        contentDescription = null,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize(),
                                    )
                                }
                            }
                        }
                    }

                    // 1. Live full-screen bottom reflection + 2. unwarped 3:4 video + S-curve mask.
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer { alpha = liveReveal },
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height((screenH - reflectionTop).coerceAtLeast(1.dp))
                                .align(Alignment.BottomCenter)
                                .clipToBounds(),
                        ) {
                            if (!showBgInFullScreen) {
                                Crossfade(
                                    targetState = blurredBackdropBitmap,
                                    animationSpec = tween(520),
                                    label = "fs_live_backdrop_fade",
                                ) { backdrop ->
                                    if (backdrop != null) {
                                        Image(
                                            bitmap = backdrop,
                                            contentDescription = null,
                                            contentScale = ContentScale.Crop,
                                            filterQuality = FilterQuality.Medium,
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .graphicsLayer {
                                                    scaleX = 1.15f
                                                    scaleY = 1.15f
                                                },
                                        )
                                    }
                                }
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

                            LiveReflectionFrame(reflectionState = reflectionState)

                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(
                                        Brush.verticalGradient(
                                            0.0f to Color(0x00000000),
                                            0.52f to Color(0x18000000),
                                            1.0f to Color(0x38000000),
                                        ),
                                    ),
                            )
                        }

                        // Restrict Offscreen + DstIn fade mask strictly to the 3:4 video box (not full screen).
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(3f / 4f)
                                .align(Alignment.TopCenter)
                                .clipToBounds()
                                .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
                                .drawWithContent {
                                    drawContent()
                                    val fadeHeightPx = (size.width * 0.56f).coerceIn(180.dp.toPx(), 260.dp.toPx())
                                    val fadeStart = ((size.height - fadeHeightPx) / size.height).coerceIn(0f, 0.9f)
                                    val span = 1f - fadeStart

                                    drawRect(
                                        brush = Brush.verticalGradient(
                                            0f to Color.Black,
                                            fadeStart to Color.Black,
                                            (fadeStart + span * 0.28f) to Color(0xD8000000),
                                            (fadeStart + span * 0.58f) to Color(0x78000000),
                                            (fadeStart + span * 0.82f) to Color(0x26000000),
                                            1f to Color.Transparent,
                                        ),
                                        blendMode = BlendMode.DstIn,
                                    )
                                },
                        ) {
                            val activeUrl = tallVideoUrl
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .graphicsLayer {
                                        scaleX = 1.03f
                                        scaleY = 1.03f
                                    },
                            ) {
                                if (!activeUrl.isNullOrBlank()) {
                                    AnimatedArtworkPlayer(
                                        url = activeUrl,
                                        isPlaying = isPlaying,
                                        onReflectionFrame = { frame -> reflectionState.value = frame },
                                        placeholder = {
                                            Crossfade(
                                                targetState = imageBitmap,
                                                animationSpec = tween(420),
                                                label = "fs_live_placeholder_fade",
                                            ) { bmp ->
                                                if (bmp != null) {
                                                    Image(
                                                        bitmap = bmp,
                                                        contentDescription = null,
                                                        contentScale = ContentScale.Crop,
                                                        modifier = Modifier.fillMaxSize(),
                                                    )
                                                }
                                            }
                                        },
                                    )
                                }
                            }
                        }

                        // Calm pause veil
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(Color.Black.copy(alpha = pauseVeilAlpha)),
                        )
                    }
                }
            } else {
                val effectiveCardSize = cardSize * cardScale
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .hazeSource(fsHazeState)
                        .padding(bottom = screenH * 0.20f),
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
                        Crossfade(
                            targetState = imageBitmap,
                            animationSpec = tween(460, easing = fluidEase),
                            label = "fs_static_art_fade",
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
                                        color = Color.White.copy(alpha = 0.25f),
                                        fontSize = 64.sp,
                                    )
                                }
                            }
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
                val pad = if (isLive) 24.dp else 32.dp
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
                    FadingMarqueeText(
                        text = mediaState.title,
                        style = TextStyle(
                            fontFamily = DisplayFont,
                            color = Color.White,
                            fontSize = if (isLive) 23.sp else 24.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = (-0.5).sp,
                            shadow = shadow,
                        ),
                        centerWhenFits = !isLive,
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    FadingMarqueeText(
                        text = mediaState.artist,
                        style = TextStyle(
                            fontFamily = InterFont,
                            color = Color.White.copy(alpha = if (isLive) 0.80f else 0.75f),
                            fontSize = if (isLive) 17.sp else 16.sp,
                            fontWeight = if (isLive) FontWeight.Medium else FontWeight.Normal,
                            shadow = shadow,
                        ),
                        centerWhenFits = !isLive,
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            PlaybackControls(
                positionProvider = positionProvider,
                durationMs = mediaState.durationMs,
                isPlaying = isPlaying,
                visible = true,
                onInteraction = {},
                onPlayPause = onPlayPause,
                onNext = onNext,
                onPrevious = onPrevious,
                onSeekCommit = onSeekCommit,
                accentColor = accentColor,
                hazeState = effectiveHazeState,
                liquidGlassEnabled = liquidGlassEnabled,
                parallaxState = parallaxState,
            )
        }
    }
}

/** Reads reflectionState in an isolated leaf scope so reflection updates never recompose FullScreenArtwork. */
@Composable
private fun LiveReflectionFrame(reflectionState: androidx.compose.runtime.State<Bitmap?>) {
    val bmp = reflectionState.value
    val reflImg = remember(bmp) { bmp?.asImageBitmap() } ?: return
    Image(
        bitmap = reflImg,
        contentDescription = null,
        contentScale = ContentScale.Crop,
        filterQuality = FilterQuality.Medium,
        alpha = 0.88f,
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer {
                scaleX = 1.08f
                scaleY = -1.08f
            },
    )
}
