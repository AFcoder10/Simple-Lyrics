package com.lyrq.player.ui.nowplaying

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.Crossfade
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lyrq.player.core.AppContainer
import com.lyrq.player.core.LyricsData
import com.lyrq.player.core.QueueTrack
import com.lyrq.player.core.StreamInfo
import com.lyrq.player.core.Track
import com.lyrq.player.core.extractVibrantAccent
import com.lyrq.player.data.ArtworkRepository
import com.lyrq.player.data.LyricsRepository
import com.lyrq.player.data.MotionArtworkSource
import com.lyrq.player.data.SettingsStore
import com.lyrq.player.playback.QueueState
import com.lyrq.player.playback.RepeatMode
import com.lyrq.player.ui.AppIcons
import com.lyrq.player.ui.ArtworkCache
import com.lyrq.player.ui.ArtworkImage
import com.lyrq.player.ui.LayoutTokens
import com.lyrq.player.ui.pressScale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 3-mode Now Playing screen (`ARTWORK` default / `LYRICS` / `QUEUE`):
 * - Opens straight into Artwork mode showing static cover, Apple 3:4 live HLS video,
 *   or Spotify 9:16 Canvas depending on song fetch.
 * - `LYRICS` preserves Lyrq's iconic large 136.dp artwork header & untouched LyricsView.
 * - Only `QUEUE` shrinks the artwork into the compact 48.dp header for maximum list space.
 * - Apple Music-style pull-down & system-back exit directly from ANY mode back to MiniPlayerPill
 *   using critically damped springs and unwarped static-anchor dissolve for live HLS / Canvas.
 * - Zero text drop shadows behind song title or artist name in all scenarios.
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun NowPlayingScreen(
    track: Track,
    queueState: QueueState,
    activeStream: StreamInfo?,
    isPlaying: Boolean,
    durationMs: Long,
    positionProvider: () -> Long,
    onTogglePlay: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onSeekCommit: (Long) -> Unit,
    onPlayTracks: (List<Track>, Int) -> Unit,
    onJumpToQueueIndex: (Int) -> Unit,
    onMoveQueueItem: (Int, Int) -> Unit,
    onRemoveQueueItem: (Int) -> Unit,
    onClearQueue: () -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    onSetAutoRadio: (Boolean) -> Unit,
    onMoreClick: (Track) -> Unit,
    onDismiss: () -> Unit,
    outerSharedScope: SharedTransitionScope? = null,
    outerVisibilityScope: AnimatedVisibilityScope? = null,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val bgStyle by SettingsStore.backgroundStyle.collectAsStateWithLifecycle()
    val blurIntensity by SettingsStore.blurIntensity.collectAsStateWithLifecycle()
    val animSpeed by SettingsStore.blurAnimationSpeed.collectAsStateWithLifecycle()
    val grainIntensity by SettingsStore.grainIntensity.collectAsStateWithLifecycle()
    val staticVibrancy by SettingsStore.staticVibrancy.collectAsStateWithLifecycle()
    val staticContrast by SettingsStore.staticContrast.collectAsStateWithLifecycle()
    val performanceMode by SettingsStore.performanceModeEnabled.collectAsStateWithLifecycle()
    val motionArtworkSource by SettingsStore.motionArtworkSource.collectAsStateWithLifecycle()
    val showBgInFullScreen by SettingsStore.showBackgroundInFullScreenArtwork.collectAsStateWithLifecycle()
    val upNextEnabled by SettingsStore.upNextEnabled.collectAsStateWithLifecycle()
    val adaptiveAccentEnabled by SettingsStore.adaptiveAccentEnabled.collectAsStateWithLifecycle()
    val colorBloomEnabled by SettingsStore.colorBloomEnabled.collectAsStateWithLifecycle()
    val colorBloomIntensity by SettingsStore.colorBloomIntensity.collectAsStateWithLifecycle()
    val colorBloomSpeed by SettingsStore.colorBloomSpeed.collectAsStateWithLifecycle()
    val fontSizeSp by SettingsStore.lyricsFontSize.collectAsStateWithLifecycle()
    val romanization by SettingsStore.romanizationEnabled.collectAsStateWithLifecycle()
    val hapticEnabled by SettingsStore.hapticLyricsEnabled.collectAsStateWithLifecycle()
    val hapticIntensity by SettingsStore.hapticIntensity.collectAsStateWithLifecycle()
    val wordToWordHaptics by SettingsStore.wordToWordHapticsEnabled.collectAsStateWithLifecycle()

    val likedKeys by AppContainer.library.likedKeys.collectAsStateWithLifecycle()
    val historyTracks by AppContainer.library.history.collectAsStateWithLifecycle()
    val isLiked = track.stableKey in likedKeys

    var mode by remember { mutableStateOf(NowPlayingMode.ARTWORK) }
    var showHistoryInQueue by remember { mutableStateOf(false) }

    var artworkBmp by remember(track.stableKey) {
        mutableStateOf(track.artworkUrl?.let(ArtworkCache::get))
    }
    var tallArtworkUrl by remember(track.stableKey) { mutableStateOf<String?>(null) }
    var canvasArtworkUrl by remember(track.stableKey) { mutableStateOf<String?>(null) }
    var accentColor by remember(track.stableKey) { mutableStateOf<Color?>(null) }

    var lyricsData by remember(track.stableKey) { mutableStateOf<LyricsData?>(null) }
    var lyricsLoading by remember(track.stableKey) { mutableStateOf(true) }
    var lyricsError by remember(track.stableKey) { mutableStateOf<String?>(null) }

    var seekPreviewMs by remember { mutableStateOf<Long?>(null) }
    val dragDismissY = remember { Animatable(0f) }

    val currentPosMs = rememberUpdatedState(positionProvider)
    val effectivePosProvider: () -> Long = remember {
        { (seekPreviewMs ?: currentPosMs.value()).coerceAtLeast(0L) }
    }

    val fluidEase = remember { CubicBezierEasing(0.32f, 0f, 0.22f, 1f) }
    val artShape = remember { RoundedCornerShape(12.dp) }
    val artCompactShape = remember { RoundedCornerShape(8.dp) }

    val hasPrevious = queueState.items.isNotEmpty()
    val hasNext = queueState.currentIndex < queueState.items.lastIndex ||
        queueState.repeatMode == RepeatMode.ALL ||
        (queueState.autoRadioEnabled && queueState.items.isNotEmpty())

    // Pre-fetch next track artwork for PortraitUpNextOverlay in Lyrics mode
    val nextQueueTrack = remember(queueState.items, queueState.currentIndex) {
        queueState.items.getOrNull(queueState.currentIndex + 1)?.let { next ->
            QueueTrack(
                id = (queueState.currentIndex + 1).toLong(),
                title = next.title,
                artist = next.artist,
            )
        }
    }
    var nextTrackBmp by remember(nextQueueTrack?.title, nextQueueTrack?.artist) { mutableStateOf<Bitmap?>(null) }
    var showUpNextOutro by remember(track.stableKey) { mutableStateOf(false) }

    LaunchedEffect(nextQueueTrack?.title, nextQueueTrack?.artist) {
        val nxt = queueState.items.getOrNull(queueState.currentIndex + 1) ?: return@LaunchedEffect
        val url = nxt.artworkUrl ?: return@LaunchedEffect
        nextTrackBmp = ArtworkCache.load(url)
    }

    LaunchedEffect(track.stableKey, durationMs, upNextEnabled, nextQueueTrack) {
        if (!upNextEnabled || nextQueueTrack == null || durationMs <= 20_000L) {
            showUpNextOutro = false
            return@LaunchedEffect
        }
        while (true) {
            val remainingMs = durationMs - currentPosMs.value()
            showUpNextOutro = remainingMs in 2_000L..15_000L
            delay(450L)
        }
    }

    // Fetch hi-res static artwork + Apple animated / Spotify Canvas video URLs
    LaunchedEffect(track.stableKey) {
        val fallbackUrl = track.artworkUrl
        if (artworkBmp == null && !fallbackUrl.isNullOrBlank()) {
            val bmp = ArtworkCache.load(fallbackUrl)
            if (bmp != null) {
                artworkBmp = bmp
                accentColor = extractVibrantAccent(bmp)
            }
        } else if (artworkBmp != null) {
            accentColor = extractVibrantAccent(artworkBmp)
        }

        val cached = ArtworkRepository.getCachedInstant(context, track.title, track.artist)
        if (cached != null) {
            cached.largeBytes?.let { bytes ->
                withContext(Dispatchers.Default) { BitmapFactory.decodeByteArray(bytes, 0, bytes.size) }?.let { bmp ->
                    artworkBmp = bmp
                    accentColor = extractVibrantAccent(bmp)
                }
            }
            tallArtworkUrl = cached.tallMasterUrl
            canvasArtworkUrl = cached.canvasUrl
        }

        val fetched = ArtworkRepository.fetchArtwork(
            context = context,
            songName = track.title,
            artistName = track.artist,
            albumName = track.album.ifBlank { null },
            durationMs = durationMs.takeIf { it > 0L },
            explicit = track.explicit,
            onAnimatedArtworkResolved = { tall, _ -> tallArtworkUrl = tall },
            onCanvasResolved = { canvas, _ -> canvasArtworkUrl = canvas },
        )
        if (fetched != null) {
            fetched.largeBytes?.let { bytes ->
                withContext(Dispatchers.Default) { BitmapFactory.decodeByteArray(bytes, 0, bytes.size) }?.let { bmp ->
                    artworkBmp = bmp
                    accentColor = extractVibrantAccent(bmp)
                }
            }
            if (!fetched.tallMasterUrl.isNullOrBlank()) tallArtworkUrl = fetched.tallMasterUrl
            if (!fetched.canvasUrl.isNullOrBlank()) canvasArtworkUrl = fetched.canvasUrl
        }
    }

    // Fetch word-synced TTML lyrics
    LaunchedEffect(track.stableKey) {
        lyricsLoading = true
        lyricsError = null
        val loaded = LyricsRepository.fetchLyrics(
            context = context,
            songName = track.title,
            artistName = track.artist,
            albumName = track.album.ifBlank { null },
            durationMs = durationMs.takeIf { it > 0L },
            explicit = track.explicit,
            onLyricsUpdate = { updated ->
                lyricsData = updated
                lyricsLoading = false
            },
        )
        lyricsData = loaded.takeIf { !it.isEmpty }
        lyricsError = if (loaded.isEmpty) "Lyrics not found" else null
        lyricsLoading = false
    }

    val (activeVideoUrl, activeIsCanvas) = remember(motionArtworkSource, tallArtworkUrl, canvasArtworkUrl) {
        val apple = tallArtworkUrl?.takeIf { it.isNotBlank() }
        val canvas = canvasArtworkUrl?.takeIf { it.isNotBlank() }
        when (motionArtworkSource) {
            MotionArtworkSource.APPLE_FIRST -> if (apple != null) apple to false else canvas to (canvas != null)
            MotionArtworkSource.CANVAS_FIRST -> if (canvas != null) canvas to true else apple to false
            MotionArtworkSource.APPLE_ONLY -> apple to false
            MotionArtworkSource.CANVAS_ONLY -> canvas to (canvas != null)
            MotionArtworkSource.OFF -> null to false
        }
    }
    val isLive = motionArtworkSource != MotionArtworkSource.OFF && !performanceMode && !activeVideoUrl.isNullOrBlank()

    LaunchedEffect(activeVideoUrl, motionArtworkSource, performanceMode) {
        val url = if (motionArtworkSource != MotionArtworkSource.OFF && !performanceMode) activeVideoUrl else null
        AnimatedArtworkPreloader.preload(context, url)
    }

    DisposableEffect(Unit) {
        onDispose { AnimatedArtworkPreloader.release() }
    }

    // Outer reveal keeps TextureView unwarped while artwork glides smoothly to/from MiniPlayerPill
    val outerLiveReveal = if (outerVisibilityScope != null) {
        val v by outerVisibilityScope.transition.animateFloat(
            transitionSpec = {
                if (targetState == EnterExitState.Visible) {
                    tween(durationMillis = 280, delayMillis = 140, easing = fluidEase)
                } else {
                    tween(durationMillis = 140, easing = fluidEase)
                }
            },
            label = "np_outer_live_reveal",
        ) { state -> if (state == EnterExitState.Visible) 1f else 0f }
        v
    } else {
        1f
    }

    // Apple Music behavior: Back exits Now Playing straight back to the app from ANY mode.
    BackHandler(onBack = onDismiss)

    val appliedAccent = if (adaptiveAccentEnabled) accentColor else null
    val artImg = remember(artworkBmp) { artworkBmp?.asImageBitmap() }
    val blurredBackdropBmp = remember(artworkBmp) {
        artworkBmp?.let { blurBitmapFast(it, targetW = 64, targetH = 64, radius = 8, passes = 2)?.asImageBitmap() }
    }
    val reflectionState = remember { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(activeVideoUrl) { reflectionState.value = null }

    val liveScrimAlpha by animateFloatAsState(
        targetValue = if (mode == NowPlayingMode.ARTWORK && isLive && !showBgInFullScreen) 1f else 0f,
        animationSpec = tween(360, easing = fluidEase),
        label = "np_live_scrim",
    )

    val currentOnDismiss by rememberUpdatedState(onDismiss)
    val currentOnNext by rememberUpdatedState(onNext)
    val currentOnPrevious by rememberUpdatedState(onPrevious)

    // Reusable Apple Music pull-to-dismiss gesture with velocity handoff & smooth spring snapback.
    fun Modifier.pullToDismiss(): Modifier = this.pointerInput(Unit) {
        val tracker = VelocityTracker()
        detectVerticalDragGestures(
            onDragStart = { tracker.resetTracking() },
            onVerticalDrag = { change, delta ->
                val next = (dragDismissY.value + delta).coerceAtLeast(0f)
                if (next > 0f || delta > 0f) {
                    change.consume()
                    tracker.addPosition(change.uptimeMillis, change.position)
                    scope.launch { dragDismissY.snapTo(next) }
                }
            },
            onDragEnd = {
                val vy = tracker.calculateVelocity().y
                if (dragDismissY.value > 150f || vy > 650f) {
                    currentOnDismiss()
                } else {
                    scope.launch {
                        dragDismissY.animateTo(
                            targetValue = 0f,
                            animationSpec = spring(dampingRatio = 0.86f, stiffness = 420f),
                        )
                    }
                }
            },
            onDragCancel = {
                scope.launch {
                    dragDismissY.animateTo(
                        targetValue = 0f,
                        animationSpec = spring(dampingRatio = 0.86f, stiffness = 420f),
                    )
                }
            },
        )
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .graphicsLayer {
                val dy = dragDismissY.value.coerceAtLeast(0f)
                val progress = (dy / (size.height * 0.45f)).coerceIn(0f, 1f)
                translationY = dy
                val sheetScale = 1f - progress * 0.055f
                scaleX = sheetScale
                scaleY = sheetScale
                val cornerPx = (progress * 28.dp.toPx())
                if (cornerPx > 0.5f) {
                    shape = RoundedCornerShape(cornerPx)
                    clip = true
                }
            }
            .background(Color(0xFF07070A)),
    ) {
        val screenW = maxWidth
        val screenH = maxHeight
        val liveVideoHeight = screenW * (4f / 3f)
        val liveFadeHeight = (screenW * 0.56f).coerceIn(180.dp, 260.dp)
        val reflectionTop = (liveVideoHeight - liveFadeHeight - 24.dp).coerceIn(0.dp, screenH)

        // 1. Continuous GPU ambient background layer (Lyrq's untouched renderer)
        BackgroundLayer(
            artwork = artworkBmp,
            style = bgStyle,
            blurIntensity = blurIntensity,
            animationSpeed = animSpeed,
            grainIntensity = grainIntensity,
            staticVibrancy = staticVibrancy,
            staticContrast = staticContrast,
            performanceMode = performanceMode,
            isPlaying = isPlaying,
            colorBloomEnabled = colorBloomEnabled,
            bloomColor = accentColor,
            bloomIntensity = colorBloomIntensity,
            bloomSpeed = colorBloomSpeed,
            modifier = Modifier.fillMaxSize(),
        )

        // Inner SharedTransitionLayout morphing hero <-> 136.dp Lyrics cover <-> 48.dp Queue cover
        SharedTransitionLayout(modifier = Modifier.fillMaxSize()) {
            AnimatedContent(
                targetState = mode,
                transitionSpec = {
                    fadeIn(tween(240, easing = fluidEase)) togetherWith
                        fadeOut(tween(180, easing = fluidEase))
                },
                label = "np_mode_morph",
            ) { currentMode ->
                val innerLiveReveal by transition.animateFloat(
                    transitionSpec = {
                        if (targetState == EnterExitState.Visible) {
                            tween(durationMillis = 280, delayMillis = 120, easing = fluidEase)
                        } else {
                            tween(durationMillis = 140, easing = fluidEase)
                        }
                    },
                    label = "np_inner_live_reveal",
                ) { state -> if (state == EnterExitState.Visible) 1f else 0f }

                val effectiveLiveReveal = (outerLiveReveal * innerLiveReveal).coerceIn(0f, 1f)

                val outerClipShape = if (currentMode == NowPlayingMode.QUEUE) artCompactShape else artShape
                val outerArtSharedMod = if (outerSharedScope != null && outerVisibilityScope != null) {
                    with(outerSharedScope) {
                        Modifier.sharedBounds(
                            sharedContentState = rememberSharedContentState(key = "np_album_art"),
                            animatedVisibilityScope = outerVisibilityScope,
                            boundsTransform = { _, _ ->
                                spring(
                                    dampingRatio = 0.88f,
                                    stiffness = Spring.StiffnessMediumLow,
                                    visibilityThreshold = Rect(0.5f, 0.5f, 0.5f, 0.5f),
                                )
                            },
                            resizeMode = SharedTransitionScope.ResizeMode.ScaleToBounds(ContentScale.Crop, Alignment.Center),
                            clipInOverlayDuringTransition = OverlayClip(outerClipShape),
                        )
                    }
                } else {
                    Modifier
                }

                val innerArtSharedMod = with(this@SharedTransitionLayout) {
                    Modifier.sharedBounds(
                        sharedContentState = rememberSharedContentState(key = "mode_album_art"),
                        animatedVisibilityScope = this@AnimatedContent,
                        boundsTransform = { _, _ ->
                            spring(
                                dampingRatio = 0.88f,
                                stiffness = Spring.StiffnessMediumLow,
                                visibilityThreshold = Rect(0.5f, 0.5f, 0.5f, 0.5f),
                            )
                        },
                        resizeMode = SharedTransitionScope.ResizeMode.ScaleToBounds(ContentScale.Crop, Alignment.Center),
                        clipInOverlayDuringTransition = OverlayClip(outerClipShape),
                    )
                }

                Box(modifier = Modifier.fillMaxSize()) {
                    when (currentMode) {
                        NowPlayingMode.ARTWORK -> {
                            // Live HLS / Spotify Canvas layer behind metadata + dock
                            if (isLive) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .background(Color(0xFF0A0A0A).copy(alpha = liveScrimAlpha * effectiveLiveReveal))
                                        .graphicsLayer { alpha = effectiveLiveReveal },
                                ) {
                                    if (activeIsCanvas) {
                                        AnimatedArtworkPlayer(
                                            url = activeVideoUrl!!,
                                            isPlaying = isPlaying,
                                            centerCrop = true,
                                            placeholder = {
                                                if (artImg != null) {
                                                    Image(bitmap = artImg, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                                                }
                                            },
                                            modifier = Modifier.fillMaxSize(),
                                        )
                                        // Ultra-subtle lower edge tint only for dock legibility (no harsh band behind title/artist)
                                        Box(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .background(
                                                    Brush.verticalGradient(
                                                        0.0f to Color.Transparent,
                                                        0.78f to Color.Transparent,
                                                        1.0f to Color(0x55000000),
                                                    ),
                                                ),
                                        )
                                    } else {
                                        // Apple 3:4 live HLS + S-curve mask + blurred reflection (from Lyrq)
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height((screenH - reflectionTop).coerceAtLeast(1.dp))
                                                .align(Alignment.BottomCenter)
                                                .clipToBounds(),
                                        ) {
                                            if (!showBgInFullScreen && blurredBackdropBmp != null) {
                                                Image(
                                                    bitmap = blurredBackdropBmp,
                                                    contentDescription = null,
                                                    contentScale = ContentScale.Crop,
                                                    filterQuality = FilterQuality.Medium,
                                                    modifier = Modifier.fillMaxSize().graphicsLayer { scaleX = 1.15f; scaleY = 1.15f },
                                                )
                                            }
                                            reflectionState.value?.let { refl ->
                                                val reflImg = remember(refl) { refl.asImageBitmap() }
                                                Image(
                                                    bitmap = reflImg,
                                                    contentDescription = null,
                                                    contentScale = ContentScale.Crop,
                                                    filterQuality = FilterQuality.Medium,
                                                    alpha = 0.88f,
                                                    modifier = Modifier.fillMaxSize().graphicsLayer { scaleX = 1.08f; scaleY = -1.08f },
                                                )
                                            }
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxSize()
                                                    .background(
                                                        Brush.verticalGradient(
                                                            0.0f to Color.Transparent,
                                                            0.70f to Color(0x18000000),
                                                            1.0f to Color(0x42000000),
                                                        ),
                                                    ),
                                            )
                                        }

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
                                            AnimatedArtworkPlayer(
                                                url = activeVideoUrl!!,
                                                isPlaying = isPlaying,
                                                onReflectionFrame = { reflectionState.value = it },
                                                placeholder = {
                                                    if (artImg != null) {
                                                        Image(bitmap = artImg, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                                                    }
                                                },
                                                modifier = Modifier.fillMaxSize().graphicsLayer { scaleX = 1.03f; scaleY = 1.03f },
                                            )
                                        }
                                    }
                                }

                                // Always-composed unwarped static anchor (eliminates 1-frame pop-in on open/switch).
                                Box(
                                    modifier = (
                                        if (activeIsCanvas) Modifier.fillMaxSize()
                                        else Modifier.fillMaxWidth().aspectRatio(3f / 4f).align(Alignment.TopCenter)
                                        )
                                        .then(outerArtSharedMod)
                                        .then(innerArtSharedMod)
                                        .graphicsLayer { alpha = (1f - effectiveLiveReveal).coerceIn(0f, 1f) },
                                ) {
                                    if (artImg != null) {
                                        Image(bitmap = artImg, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                                    }
                                }
                            }

                            var swipeX by remember { mutableFloatStateOf(0f) }
                            Column(modifier = Modifier.fillMaxSize()) {
                                // Subtle Apple Music sheet grabber pill at top
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .statusBarsPadding()
                                        .pullToDismiss()
                                        .padding(top = 8.dp, bottom = 4.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    SheetGrabber()
                                }

                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxWidth()
                                        .pullToDismiss()
                                        .pointerInput(Unit) {
                                            detectHorizontalDragGestures(
                                                onHorizontalDrag = { _, delta -> swipeX += delta },
                                                onDragEnd = {
                                                    when {
                                                        swipeX < -120f -> currentOnNext()
                                                        swipeX > 120f -> currentOnPrevious()
                                                    }
                                                    swipeX = 0f
                                                },
                                                onDragCancel = { swipeX = 0f },
                                            )
                                        },
                                    contentAlignment = Alignment.Center,
                                ) {
                                    if (!isLive) {
                                        val scale by animateFloatAsState(
                                            targetValue = if (isPlaying) 1f else 0.90f,
                                            animationSpec = spring(dampingRatio = 0.84f, stiffness = Spring.StiffnessMediumLow),
                                            label = "static_hero_scale",
                                        )
                                        val cardSize = (screenW - 52.dp).coerceAtMost(380.dp)
                                        Box(
                                            modifier = Modifier
                                                .size(cardSize)
                                                .graphicsLayer { scaleX = scale; scaleY = scale }
                                                .then(outerArtSharedMod)
                                                .then(innerArtSharedMod)
                                                .shadow(
                                                    elevation = if (isPlaying) 22.dp else 10.dp,
                                                    shape = artShape,
                                                    clip = false,
                                                )
                                                .clip(artShape)
                                                .background(Color.White.copy(alpha = 0.08f)),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Crossfade(
                                                targetState = artImg,
                                                animationSpec = tween(380, easing = fluidEase),
                                                label = "hero_art_fade",
                                            ) { bmp ->
                                                if (bmp != null) {
                                                    Image(
                                                        bitmap = bmp,
                                                        contentDescription = track.title,
                                                        contentScale = ContentScale.Crop,
                                                        modifier = Modifier.fillMaxSize(),
                                                    )
                                                } else {
                                                    Text("♪", color = Color.White.copy(alpha = 0.25f), fontSize = 64.sp)
                                                }
                                            }
                                        }
                                    }
                                }

                                // Metadata row: Title/Artist left (ZERO text shadow!) + Star + ••• right
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 26.dp)
                                        .padding(bottom = 14.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            Box(modifier = Modifier.weight(1f, fill = false)) {
                                                FadingMarqueeText(
                                                    text = track.title,
                                                    style = TextStyle(
                                                        fontFamily = DisplayFont,
                                                        fontSize = 21.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        color = Color.White,
                                                    ),
                                                )
                                            }
                                            if (track.explicit) ExplicitBadge()
                                        }
                                        FadingMarqueeText(
                                            text = track.artist,
                                            style = TextStyle(
                                                fontFamily = InterFont,
                                                fontSize = 17.sp,
                                                fontWeight = FontWeight.Medium,
                                                color = Color.White.copy(alpha = 0.72f),
                                            ),
                                        )
                                    }

                                    CircularActionButton(
                                        onClick = { AppContainer.library.toggleLike(track) },
                                        contentDescription = if (isLiked) "Remove favorite" else "Favorite",
                                    ) {
                                        Icon(
                                            imageVector = if (isLiked) AppIcons.StarFilled else AppIcons.StarOutline,
                                            contentDescription = null,
                                            tint = Color.White,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }

                                    CircularActionButton(
                                        onClick = { onMoreClick(track) },
                                        contentDescription = "More options",
                                    ) {
                                        Icon(
                                            imageVector = AppIcons.MoreHoriz,
                                            contentDescription = null,
                                            tint = Color.White,
                                            modifier = Modifier.size(19.dp),
                                        )
                                    }
                                }

                                Spacer(Modifier.navigationBarsPadding().height(216.dp))
                            }
                        }

                        NowPlayingMode.LYRICS -> {
                            Column(modifier = Modifier.fillMaxSize()) {
                                // Pull-down dismiss grabber + LARGE 136.dp Lyrq artwork header (NOT shrunk!)
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .statusBarsPadding()
                                        .pullToDismiss(),
                                ) {
                                    Box(
                                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 2.dp),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        SheetGrabber()
                                    }
                                    LyricsTrackHeader(
                                        track = track,
                                        artwork = artworkBmp,
                                        isLiked = isLiked,
                                        artShape = artShape,
                                        artworkModifier = outerArtSharedMod.then(innerArtSharedMod),
                                        onArtworkClick = { mode = NowPlayingMode.ARTWORK },
                                        onToggleLike = { AppContainer.library.toggleLike(track) },
                                        onMoreClick = { onMoreClick(track) },
                                    )
                                }

                                // Untouched Lyrq LyricsView (zero edits to lyrics animations!)
                                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                                    LyricsView(
                                        trackKey = track.stableKey,
                                        lyricsData = lyricsData,
                                        positionProvider = effectivePosProvider,
                                        isLoading = lyricsLoading,
                                        errorMessage = lyricsError,
                                        controlsVisible = false,
                                        alwaysFadeBottom = true,
                                        topFadeExtraDp = if (showUpNextOutro) 92.dp else 0.dp,
                                        accentColor = appliedAccent,
                                        fontSizeSp = fontSizeSp,
                                        romanizationEnabled = romanization,
                                        performanceMode = performanceMode,
                                        hapticEnabled = hapticEnabled,
                                        hapticIntensity = hapticIntensity,
                                        wordToWordHapticsEnabled = wordToWordHaptics,
                                        onSeekMs = onSeekCommit,
                                        onLyricsInteraction = {},
                                    )

                                    PortraitUpNextOverlay(
                                        nextTrack = nextQueueTrack,
                                        artwork = nextTrackBmp,
                                        visible = showUpNextOutro,
                                        onClick = { onJumpToQueueIndex(queueState.currentIndex + 1) },
                                        accentColor = appliedAccent,
                                        modifier = Modifier.align(Alignment.TopCenter),
                                    )
                                }

                                Spacer(Modifier.navigationBarsPadding().height(216.dp))
                            }
                        }

                        NowPlayingMode.QUEUE -> {
                            Column(modifier = Modifier.fillMaxSize()) {
                                // Pull-down dismiss grabber + compact 48.dp header ONLY in Queue mode
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .statusBarsPadding()
                                        .pullToDismiss(),
                                ) {
                                    Box(
                                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 2.dp),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        SheetGrabber()
                                    }
                                    CompactTrackHeader(
                                        track = track,
                                        artwork = artworkBmp,
                                        isLiked = isLiked,
                                        artShape = artCompactShape,
                                        artworkModifier = outerArtSharedMod.then(innerArtSharedMod),
                                        onArtworkClick = { mode = NowPlayingMode.ARTWORK },
                                        onToggleLike = { AppContainer.library.toggleLike(track) },
                                        onMoreClick = { onMoreClick(track) },
                                    )
                                }

                                // 3 equal wide rounded pills: Shuffle, Repeat, Infinity/Autoplay
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 24.dp, vertical = 10.dp),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                                ) {
                                    QueuePillToggle(
                                        active = queueState.shuffleEnabled,
                                        onClick = onToggleShuffle,
                                        contentDescription = "Shuffle",
                                        modifier = Modifier.weight(1f),
                                    ) { tint ->
                                        Icon(AppIcons.Shuffle, contentDescription = null, tint = tint, modifier = Modifier.size(21.dp))
                                    }

                                    QueuePillToggle(
                                        active = queueState.repeatMode != RepeatMode.OFF,
                                        onClick = onCycleRepeat,
                                        contentDescription = "Repeat",
                                        modifier = Modifier.weight(1f),
                                    ) { tint ->
                                        Icon(
                                            if (queueState.repeatMode == RepeatMode.ONE) AppIcons.RepeatOne else AppIcons.Repeat,
                                            contentDescription = null,
                                            tint = tint,
                                            modifier = Modifier.size(21.dp),
                                        )
                                    }

                                    QueuePillToggle(
                                        active = queueState.autoRadioEnabled,
                                        onClick = { onSetAutoRadio(!queueState.autoRadioEnabled) },
                                        contentDescription = "Autoplay",
                                        modifier = Modifier.weight(1f),
                                    ) { tint ->
                                        Icon(AppIcons.Infinity, contentDescription = null, tint = tint, modifier = Modifier.size(22.dp))
                                    }
                                }

                                // Section header: Up Next / History toggle + Clear
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 24.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            text = "Up Next",
                                            fontFamily = DisplayFont,
                                            fontSize = 16.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = if (!showHistoryInQueue) Color.White else Color.White.copy(alpha = 0.45f),
                                            modifier = Modifier.clickable { showHistoryInQueue = false },
                                        )
                                        Text(
                                            text = "History",
                                            fontFamily = DisplayFont,
                                            fontSize = 16.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = if (showHistoryInQueue) Color.White else Color.White.copy(alpha = 0.45f),
                                            modifier = Modifier.clickable { showHistoryInQueue = true },
                                        )
                                    }
                                    if (!showHistoryInQueue) {
                                        val upcomingCount = (queueState.items.size - (queueState.currentIndex + 1)).coerceAtLeast(0)
                                        Text(
                                            text = "Clear",
                                            fontFamily = InterFont,
                                            fontSize = 15.sp,
                                            fontWeight = FontWeight.Medium,
                                            color = if (upcomingCount > 0 || !queueState.isEmpty) Color.White.copy(alpha = 0.78f) else Color.White.copy(alpha = 0.30f),
                                            modifier = Modifier.clickable(enabled = !queueState.isEmpty) { onClearQueue() },
                                        )
                                    }
                                }

                                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                                    if (showHistoryInQueue) {
                                        if (historyTracks.isEmpty()) {
                                            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                                Text(
                                                    "No listening history yet",
                                                    fontFamily = InterFont,
                                                    fontSize = 16.sp,
                                                    fontWeight = FontWeight.Medium,
                                                    color = Color.White.copy(alpha = 0.50f),
                                                )
                                            }
                                        } else {
                                            LazyColumn(
                                                modifier = Modifier.fillMaxSize(),
                                                contentPadding = PaddingValues(top = 4.dp, bottom = 12.dp),
                                            ) {
                                                items(historyTracks, key = { "hist_${it.stableKey}" }) { histTrack ->
                                                    CompactQueueRow(
                                                        track = histTrack,
                                                        onClick = { onPlayTracks(listOf(histTrack), 0) },
                                                        showReorder = false,
                                                        canMoveUp = false,
                                                        canMoveDown = false,
                                                        onMoveUp = {},
                                                        onMoveDown = {},
                                                        onRemove = {},
                                                    )
                                                }
                                            }
                                        }
                                    } else {
                                        val upcomingStart = (queueState.currentIndex + 1).coerceAtLeast(0)
                                        val upcoming = if (upcomingStart < queueState.items.size) {
                                            queueState.items.subList(upcomingStart, queueState.items.size)
                                        } else {
                                            emptyList()
                                        }

                                        if (upcoming.isEmpty()) {
                                            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                                Text(
                                                    "There's no music in the queue",
                                                    fontFamily = InterFont,
                                                    fontSize = 16.sp,
                                                    fontWeight = FontWeight.Medium,
                                                    color = Color.White.copy(alpha = 0.50f),
                                                )
                                            }
                                        } else {
                                            LazyColumn(
                                                modifier = Modifier.fillMaxSize(),
                                                contentPadding = PaddingValues(top = 4.dp, bottom = 12.dp),
                                            ) {
                                                itemsIndexed(upcoming, key = { offset, t -> "${upcomingStart + offset}_${t.stableKey}" }) { offset, qTrack ->
                                                    val realIdx = upcomingStart + offset
                                                    CompactQueueRow(
                                                        track = qTrack,
                                                        onClick = { onJumpToQueueIndex(realIdx) },
                                                        showReorder = true,
                                                        canMoveUp = realIdx > upcomingStart,
                                                        canMoveDown = realIdx < queueState.items.lastIndex,
                                                        onMoveUp = { onMoveQueueItem(realIdx, realIdx - 1) },
                                                        onMoveDown = { onMoveQueueItem(realIdx, realIdx + 1) },
                                                        onRemove = { onRemoveQueueItem(realIdx) },
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }

                                Spacer(Modifier.navigationBarsPadding().height(216.dp))
                            }
                        }
                    }
                }
            }
        }

        // Shared pinned bottom controls dock across ALL 3 modes (zero flicker, no shadow band behind title/artist!)
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth(),
        ) {
            PlayerControlsDock(
                mode = mode,
                positionProvider = effectivePosProvider,
                durationMs = durationMs,
                isPlaying = isPlaying,
                qualityBadge = activeStream?.qualityBadge,
                hasPrevious = hasPrevious,
                hasNext = hasNext,
                onPlayPause = onTogglePlay,
                onNext = onNext,
                onPrevious = onPrevious,
                onSeekPreview = { seekPreviewMs = it },
                onSeekCommit = { seekMs ->
                    seekPreviewMs = null
                    onSeekCommit(seekMs)
                },
                onToggleLyrics = {
                    mode = if (mode == NowPlayingMode.LYRICS) NowPlayingMode.ARTWORK else NowPlayingMode.LYRICS
                },
                onToggleQueue = {
                    mode = if (mode == NowPlayingMode.QUEUE) NowPlayingMode.ARTWORK else NowPlayingMode.QUEUE
                },
            )
        }
    }
}

@Composable
private fun SheetGrabber() {
    Box(
        modifier = Modifier
            .size(width = 36.dp, height = 4.dp)
            .clip(CircleShape)
            .background(Color.White.copy(alpha = 0.28f)),
    )
}

/**
 * Large 136.dp artwork header for `LYRICS` mode (matches Lyrq's iconic lyrics header proportions).
 * Zero text shadow; Star + ••• pinned cleanly top-right so long titles never collide.
 */
@Composable
private fun LyricsTrackHeader(
    track: Track,
    artwork: Bitmap?,
    isLiked: Boolean,
    artShape: RoundedCornerShape,
    artworkModifier: Modifier,
    onArtworkClick: () -> Unit,
    onToggleLike: () -> Unit,
    onMoreClick: () -> Unit,
) {
    val artImg = remember(artwork) { artwork?.asImageBitmap() }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(
            modifier = Modifier
                .size(136.dp)
                .then(artworkModifier)
                .clip(artShape)
                .background(Color.White.copy(alpha = 0.10f))
                .clickable(onClick = onArtworkClick),
            contentAlignment = Alignment.Center,
        ) {
            Crossfade(targetState = artImg, animationSpec = tween(320), label = "lyrics_hdr_art") { bmp ->
                if (bmp != null) {
                    Image(bitmap = bmp, contentDescription = track.title, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                } else {
                    Text("♪", color = Color.White.copy(alpha = 0.35f), fontSize = 32.sp)
                }
            }
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .height(136.dp),
            verticalArrangement = Arrangement.SpaceBetween,
        ) {
            // Top-right action buttons (zero collision with title/artist)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CircularActionButton(onClick = onToggleLike, contentDescription = if (isLiked) "Remove favorite" else "Favorite") {
                    Icon(
                        imageVector = if (isLiked) AppIcons.StarFilled else AppIcons.StarOutline,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(18.dp),
                    )
                }
                CircularActionButton(onClick = onMoreClick, contentDescription = "More options") {
                    Icon(
                        imageVector = AppIcons.MoreHoriz,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(19.dp),
                    )
                }
            }

            // Crisp title + artist (NO shadow!)
            Column(
                modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Box(modifier = Modifier.weight(1f, fill = false)) {
                        FadingMarqueeText(
                            text = track.title,
                            style = TextStyle(
                                fontFamily = DisplayFont,
                                fontSize = 21.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.White,
                            ),
                        )
                    }
                    if (track.explicit) ExplicitBadge()
                }
                FadingMarqueeText(
                    text = track.artist,
                    style = TextStyle(
                        fontFamily = InterFont,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Medium,
                        color = Color.White.copy(alpha = 0.70f),
                    ),
                )
            }
        }
    }
}

/**
 * Compact 48.dp header used ONLY in `QUEUE` mode so upcoming tracks get maximum vertical space.
 */
@Composable
private fun CompactTrackHeader(
    track: Track,
    artwork: Bitmap?,
    isLiked: Boolean,
    artShape: RoundedCornerShape,
    artworkModifier: Modifier,
    onArtworkClick: () -> Unit,
    onToggleLike: () -> Unit,
    onMoreClick: () -> Unit,
) {
    val artImg = remember(artwork) { artwork?.asImageBitmap() }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 24.dp, end = 24.dp, top = 8.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            modifier = Modifier
                .size(48.dp)
                .then(artworkModifier)
                .clip(artShape)
                .background(Color.White.copy(alpha = 0.10f))
                .clickable(onClick = onArtworkClick),
            contentAlignment = Alignment.Center,
        ) {
            if (artImg != null) {
                Image(bitmap = artImg, contentDescription = track.title, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            } else {
                Text("♪", color = Color.White.copy(alpha = 0.35f), fontSize = 18.sp)
            }
        }

        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(modifier = Modifier.weight(1f, fill = false)) {
                    FadingMarqueeText(
                        text = track.title,
                        style = TextStyle(
                            fontFamily = DisplayFont,
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                        ),
                    )
                }
                if (track.explicit) ExplicitBadge()
            }
            FadingMarqueeText(
                text = track.artist,
                style = TextStyle(
                    fontFamily = InterFont,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Normal,
                    color = Color.White.copy(alpha = 0.65f),
                ),
            )
        }

        CircularActionButton(onClick = onToggleLike, contentDescription = if (isLiked) "Remove favorite" else "Favorite") {
            Icon(
                imageVector = if (isLiked) AppIcons.StarFilled else AppIcons.StarOutline,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(18.dp),
            )
        }

        CircularActionButton(onClick = onMoreClick, contentDescription = "More options") {
            Icon(
                imageVector = AppIcons.MoreHoriz,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(19.dp),
            )
        }
    }
}

@Composable
private fun CircularActionButton(
    onClick: () -> Unit,
    contentDescription: String,
    content: @Composable () -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier = Modifier
            .size(36.dp)
            .pressScale(interaction, 0.86f)
            .clip(CircleShape)
            .background(Color.White.copy(alpha = 0.16f))
            .clickable(interactionSource = interaction, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        content()
    }
}

@Composable
private fun QueuePillToggle(
    active: Boolean,
    onClick: () -> Unit,
    contentDescription: String,
    modifier: Modifier = Modifier,
    icon: @Composable (tint: Color) -> Unit,
) {
    val interaction = remember { MutableInteractionSource() }
    val bgColor = if (active) Color.White.copy(alpha = 0.85f) else Color.White.copy(alpha = 0.14f)
    val tint = if (active) Color(0xFF141418) else Color.White
    Box(
        modifier = modifier
            .height(44.dp)
            .pressScale(interaction, 0.94f)
            .clip(CircleShape)
            .background(bgColor)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        icon(tint)
    }
}

@Composable
private fun ExplicitBadge() {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(3.dp))
            .background(Color.White.copy(alpha = 0.65f))
            .padding(horizontal = 4.dp, vertical = 1.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = "E",
            fontFamily = InterFont,
            fontSize = 9.sp,
            fontWeight = FontWeight.Bold,
            color = Color(0xFF1C1C1E),
        )
    }
}

@Composable
private fun CompactQueueRow(
    track: Track,
    onClick: () -> Unit,
    showReorder: Boolean,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onRemove: () -> Unit,
) {
    val artShape = RoundedCornerShape(LayoutTokens.RowArtRadius)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(start = 24.dp, end = if (showReorder) 10.dp else 24.dp, top = 7.dp, bottom = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        ArtworkImage(
            url = track.artworkUrl,
            contentDescription = track.title,
            shape = artShape,
            modifier = Modifier.size(46.dp),
        )
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                track.title,
                fontFamily = InterFont,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                track.artist,
                fontFamily = InterFont,
                fontSize = 13.sp,
                color = Color.White.copy(alpha = 0.62f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (showReorder) {
            IconButton(onClick = onMoveUp, enabled = canMoveUp, modifier = Modifier.size(30.dp)) {
                Icon(AppIcons.ArrowUp, contentDescription = "Move up", tint = if (canMoveUp) Color.White.copy(alpha = 0.68f) else Color.White.copy(alpha = 0.16f), modifier = Modifier.size(16.dp))
            }
            IconButton(onClick = onMoveDown, enabled = canMoveDown, modifier = Modifier.size(30.dp)) {
                Icon(AppIcons.ArrowDown, contentDescription = "Move down", tint = if (canMoveDown) Color.White.copy(alpha = 0.68f) else Color.White.copy(alpha = 0.16f), modifier = Modifier.size(16.dp))
            }
            IconButton(onClick = onRemove, modifier = Modifier.size(30.dp)) {
                Icon(AppIcons.Close, contentDescription = "Remove", tint = Color.White.copy(alpha = 0.55f), modifier = Modifier.size(15.dp))
            }
        }
    }
}
