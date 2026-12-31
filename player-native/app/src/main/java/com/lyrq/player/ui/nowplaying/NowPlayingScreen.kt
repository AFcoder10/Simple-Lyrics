package com.lyrq.player.ui.nowplaying

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lyrq.player.core.AppContainer
import com.lyrq.player.core.LyricsData
import com.lyrq.player.core.MediaState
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Full-bleed Now Playing screen adapted from Lyrq (`android-native/` untouched).
 * Reads `ExoPlayer.currentPosition` directly via [positionProvider] — zero drift,
 * zero MediaSession polling lag, zero per-player offset needed.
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
    onJumpToQueueIndex: (Int) -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    onOpenQueue: () -> Unit,
    onDismiss: () -> Unit,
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
    val animatedArtworkEnabled by SettingsStore.animatedArtworkEnabled.collectAsStateWithLifecycle()
    val motionArtworkSource by SettingsStore.motionArtworkSource.collectAsStateWithLifecycle()
    val showBgInFullScreen by SettingsStore.showBackgroundInFullScreenArtwork.collectAsStateWithLifecycle()
    val upNextEnabled by SettingsStore.upNextEnabled.collectAsStateWithLifecycle()
    val adaptiveAccentEnabled by SettingsStore.adaptiveAccentEnabled.collectAsStateWithLifecycle()
    val colorBloomEnabled by SettingsStore.colorBloomEnabled.collectAsStateWithLifecycle()
    val colorBloomIntensity by SettingsStore.colorBloomIntensity.collectAsStateWithLifecycle()
    val colorBloomSpeed by SettingsStore.colorBloomSpeed.collectAsStateWithLifecycle()
    val providerOrder by SettingsStore.providerOrder.collectAsStateWithLifecycle()
    val fontSizeSp by SettingsStore.lyricsFontSize.collectAsStateWithLifecycle()
    val romanization by SettingsStore.romanizationEnabled.collectAsStateWithLifecycle()
    val hapticEnabled by SettingsStore.hapticLyricsEnabled.collectAsStateWithLifecycle()
    val hapticIntensity by SettingsStore.hapticIntensity.collectAsStateWithLifecycle()
    val wordToWordHaptics by SettingsStore.wordToWordHapticsEnabled.collectAsStateWithLifecycle()

    var artworkBmp by remember(track.stableKey) {
        mutableStateOf(track.artworkUrl?.let(ArtworkCache::get))
    }
    var tallArtworkUrl by remember(track.stableKey) { mutableStateOf<String?>(null) }
    var squareArtworkUrl by remember(track.stableKey) { mutableStateOf<String?>(null) }
    var canvasArtworkUrl by remember(track.stableKey) { mutableStateOf<String?>(null) }
    var accentColor by remember(track.stableKey) { mutableStateOf<Color?>(null) }

    var lyricsData by remember(track.stableKey) { mutableStateOf<LyricsData?>(null) }
    var lyricsLoading by remember(track.stableKey) { mutableStateOf(true) }
    var lyricsError by remember(track.stableKey) { mutableStateOf<String?>(null) }

    var showFullScreenArtwork by remember { mutableStateOf(false) }
    var isLandscape by remember { mutableStateOf(false) }
    var showLyricsSwitch by remember { mutableStateOf(false) }
    var switchingProviderId by remember { mutableStateOf<String?>(null) }
    var switchStatusMsg by remember { mutableStateOf<String?>(null) }
    var controlsVisible by remember { mutableStateOf(true) }
    var interactionTick by remember { mutableIntStateOf(0) }
    var seekPreviewMs by remember { mutableStateOf<Long?>(null) }

    val currentPosMs = rememberUpdatedState(positionProvider)
    val effectivePosProvider: () -> Long = remember {
        { (seekPreviewMs ?: currentPosMs.value()).coerceAtLeast(0L) }
    }

    val mediaState = remember(track, queueState, durationMs, isPlaying, artworkBmp) {
        MediaState(
            title = track.title,
            artist = track.artist,
            album = track.album,
            explicit = track.explicit,
            positionMs = currentPosMs.value(),
            durationMs = durationMs,
            isPlaying = isPlaying,
            isAdvancing = isPlaying,
            albumArt = artworkBmp,
            packageName = "com.lyrq.player",
            canSeek = true,
            queue = queueState.items.mapIndexed { idx, t ->
                QueueTrack(
                    id = idx.toLong(),
                    title = t.title,
                    artist = t.artist,
                    isCurrent = idx == queueState.currentIndex,
                )
            },
        )
    }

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

    // Fetch next track's cached thumbnail once so PortraitUpNextOverlay is crisp
    LaunchedEffect(nextQueueTrack?.title, nextQueueTrack?.artist) {
        val nxt = queueState.items.getOrNull(queueState.currentIndex + 1) ?: return@LaunchedEffect
        val url = nxt.artworkUrl ?: return@LaunchedEffect
        nextTrackBmp = ArtworkCache.load(url)
    }

    // Track final 15s -> 2s outro window for Up Next overlay (lightweight 500 ms poll)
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
            squareArtworkUrl = cached.squareMasterUrl
            canvasArtworkUrl = cached.canvasUrl
        }

        val fetched = ArtworkRepository.fetchArtwork(
            context = context,
            songName = track.title,
            artistName = track.artist,
            albumName = track.album.ifBlank { null },
            durationMs = durationMs.takeIf { it > 0L },
            explicit = track.explicit,
            onAnimatedArtworkResolved = { tall, square ->
                tallArtworkUrl = tall
                squareArtworkUrl = square
            },
            onCanvasResolved = { canvas, _ ->
                canvasArtworkUrl = canvas
            },
        )
        if (fetched != null) {
            fetched.largeBytes?.let { bytes ->
                withContext(Dispatchers.Default) { BitmapFactory.decodeByteArray(bytes, 0, bytes.size) }?.let { bmp ->
                    artworkBmp = bmp
                    accentColor = extractVibrantAccent(bmp)
                }
            }
            if (!fetched.tallMasterUrl.isNullOrBlank()) tallArtworkUrl = fetched.tallMasterUrl
            if (!fetched.squareMasterUrl.isNullOrBlank()) squareArtworkUrl = fetched.squareMasterUrl
            if (!fetched.canvasUrl.isNullOrBlank()) canvasArtworkUrl = fetched.canvasUrl
        }
    }

    // Fetch word-synced TTML lyrics passing complete metadata for maximum accuracy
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

    // Motion artwork source selection (mirrors Lyrq exact priority rules)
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

    LaunchedEffect(activeVideoUrl, motionArtworkSource, performanceMode, isLandscape) {
        val url = if (!isLandscape && motionArtworkSource != MotionArtworkSource.OFF && !performanceMode) activeVideoUrl else null
        AnimatedArtworkPreloader.preload(context, url)
    }

    DisposableEffect(Unit) {
        onDispose { AnimatedArtworkPreloader.release() }
    }

    // Auto-hide controls after 5s of idle playback
    LaunchedEffect(controlsVisible, interactionTick, isPlaying) {
        if (controlsVisible && isPlaying) {
            delay(5_000L)
            controlsVisible = false
        }
    }

    BackHandler {
        when {
            showFullScreenArtwork -> showFullScreenArtwork = false
            isLandscape -> isLandscape = false
            else -> onDismiss()
        }
    }

    val likedKeys by AppContainer.library.likedKeys.collectAsStateWithLifecycle()
    val downloadedKeys by AppContainer.library.downloadedKeys.collectAsStateWithLifecycle()
    val dlProgress by AppContainer.downloadManager.progress.collectAsStateWithLifecycle()
    val isLiked = track.stableKey in likedKeys
    val isDownloaded = track.stableKey in downloadedKeys
    val isDownloading = track.stableKey in dlProgress

    val appliedAccent = if (adaptiveAccentEnabled) accentColor else null

    Box(modifier = Modifier.fillMaxSize().background(Color(0xFF07070A))) {
        // 1. Live GPU Background Layer (shared continuously across portrait, landscape, and full-screen art)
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

        if (isLandscape) {
            // Split-pane landscape mode
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .padding(horizontal = 24.dp, vertical = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(24.dp),
            ) {
                Column(
                    modifier = Modifier.weight(0.42f).fillMaxHeight(),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    val artImg = remember(artworkBmp) { artworkBmp?.asImageBitmap() }
                    Box(
                        modifier = Modifier
                            .size(210.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color.White.copy(alpha = 0.08f))
                            .clickable {
                                controlsVisible = !controlsVisible
                                interactionTick++
                            },
                    ) {
                        Crossfade(targetState = artImg, animationSpec = tween(380), label = "land_art") { bmp ->
                            if (bmp != null) {
                                Image(bitmap = bmp, contentDescription = track.title, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                            }
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    Text(track.title, fontFamily = DisplayFont, fontWeight = FontWeight.Bold, fontSize = 18.sp, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(track.artist, fontFamily = InterFont, fontSize = 14.sp, color = Color.White.copy(alpha = 0.65f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Spacer(Modifier.height(10.dp))
                    PlaybackControls(
                        positionProvider = effectivePosProvider,
                        durationMs = durationMs,
                        isPlaying = isPlaying,
                        visible = controlsVisible,
                        activeProviderLabel = lyricsData?.sourceProvider,
                        onInteraction = { interactionTick++ },
                        onPlayPause = onTogglePlay,
                        onNext = onNext,
                        onPrevious = onPrevious,
                        onSeekCommit = { seekMs ->
                            seekPreviewMs = null
                            onSeekCommit(seekMs)
                        },
                        onLyricsSwitchClick = { showLyricsSwitch = true },
                        accentColor = appliedAccent,
                        compact = true,
                    )
                }
                Box(modifier = Modifier.weight(0.58f).fillMaxHeight()) {
                    LyricsView(
                        trackKey = track.stableKey,
                        lyricsData = lyricsData,
                        positionProvider = effectivePosProvider,
                        isLoading = lyricsLoading,
                        errorMessage = lyricsError,
                        controlsVisible = false,
                        alwaysFadeBottom = true,
                        accentColor = appliedAccent,
                        fontSizeSp = (fontSizeSp - 4f).coerceAtLeast(22f),
                        romanizationEnabled = romanization,
                        performanceMode = performanceMode,
                        hapticEnabled = hapticEnabled,
                        hapticIntensity = hapticIntensity,
                        wordToWordHapticsEnabled = wordToWordHaptics,
                        onSeekMs = onSeekCommit,
                        onLyricsInteraction = {
                            controlsVisible = true
                            interactionTick++
                        },
                    )
                }
            }
            // Exit landscape button
            IconButton(
                onClick = { isLandscape = false },
                modifier = Modifier.align(Alignment.TopEnd).statusBarsPadding().padding(12.dp),
            ) {
                Icon(AppIcons.Close, contentDescription = "Exit landscape", tint = Color.White)
            }
        } else {
            // Portrait full-bleed SharedTransitionLayout morphing Header <-> FullScreenArtwork
            SharedTransitionLayout(modifier = Modifier.fillMaxSize()) {
                AnimatedContent(
                    targetState = showFullScreenArtwork,
                    transitionSpec = {
                        fadeIn(tween(380, easing = CubicBezierEasing(0.32f, 0f, 0.22f, 1f))) togetherWith
                            fadeOut(tween(300, easing = CubicBezierEasing(0.32f, 0f, 0.22f, 1f)))
                    },
                    label = "np_fs_morph",
                ) { isFullScreen ->
                    if (isFullScreen) {
                        FullScreenArtwork(
                            mediaState = mediaState,
                            artwork = artworkBmp,
                            tallVideoUrl = activeVideoUrl,
                            positionProvider = effectivePosProvider,
                            animatedEnabled = motionArtworkSource != MotionArtworkSource.OFF && !performanceMode,
                            showBgInFullScreen = showBgInFullScreen,
                            onDismiss = { showFullScreenArtwork = false },
                            onPlayPause = onTogglePlay,
                            onNext = onNext,
                            onPrevious = onPrevious,
                            onSeekPreviewStart = {},
                            onSeekPreview = { seekPreviewMs = it },
                            onSeekCommit = { seekMs ->
                                seekPreviewMs = null
                                onSeekCommit(seekMs)
                            },
                            sharedTransitionScope = this@SharedTransitionLayout,
                            animatedVisibilityScope = this@AnimatedContent,
                            isCanvas = activeIsCanvas,
                            accentColor = appliedAccent,
                        )
                    } else {
                        Box(modifier = Modifier.fillMaxSize()) {
                            Column(modifier = Modifier.fillMaxSize()) {
                                NowPlayingHeader(
                                    mediaState = mediaState,
                                    artwork = artworkBmp,
                                    squareVideoUrl = squareArtworkUrl,
                                    animatedArtworkEnabled = animatedArtworkEnabled && !performanceMode,
                                    onArtworkClick = { showFullScreenArtwork = true },
                                    onSettingsClick = onOpenQueue,
                                    onRotateClick = { isLandscape = true },
                                    onNext = onNext,
                                    onPrevious = onPrevious,
                                    sharedTransitionScope = this@SharedTransitionLayout,
                                    animatedVisibilityScope = this@AnimatedContent,
                                )

                                // Main Lyrics Canvas (0 ms drift direct ExoPlayer clock!)
                                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                                    LyricsView(
                                        trackKey = track.stableKey,
                                        lyricsData = lyricsData,
                                        positionProvider = effectivePosProvider,
                                        isLoading = lyricsLoading,
                                        errorMessage = lyricsError,
                                        controlsVisible = controlsVisible,
                                        topFadeExtraDp = if (showUpNextOutro) 58.dp else 0.dp,
                                        accentColor = appliedAccent,
                                        fontSizeSp = fontSizeSp,
                                        romanizationEnabled = romanization,
                                        performanceMode = performanceMode,
                                        hapticEnabled = hapticEnabled,
                                        hapticIntensity = hapticIntensity,
                                        wordToWordHapticsEnabled = wordToWordHaptics,
                                        onSeekMs = onSeekCommit,
                                        onLyricsInteraction = {
                                            controlsVisible = true
                                            interactionTick++
                                        },
                                    )

                                    // Portrait Up Next outro overlay (final 15s -> 2s, never pushes lyrics down)
                                    PortraitUpNextOverlay(
                                        nextTrack = nextQueueTrack,
                                        artwork = nextTrackBmp,
                                        visible = showUpNextOutro,
                                        onClick = { onJumpToQueueIndex(queueState.currentIndex + 1) },
                                        accentColor = appliedAccent,
                                        modifier = Modifier.align(Alignment.TopCenter),
                                    )
                                }
                            }

                            // Bottom controls bar with sleek LiquidGlassSeekBar, quality badge, Shuffle/Repeat/Queue/Collapse
                            Column(
                                modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth(),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                AnimatedVisibility(visible = controlsVisible, enter = fadeIn(tween(220)), exit = fadeOut(tween(180))) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 24.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        // Collapse back to Home/Search/Library
                                        IconButton(
                                            onClick = onDismiss,
                                            modifier = Modifier.size(34.dp).clip(CircleShape).background(Color(0x2E000000)),
                                        ) {
                                            Icon(AppIcons.ChevronDown, contentDescription = "Minimize", tint = Color.White.copy(alpha = 0.85f), modifier = Modifier.size(18.dp))
                                        }

                                        // Winning source + audio quality badge pill
                                        activeStream?.let { s ->
                                            Text(
                                                text = "${s.sourceName} • ${s.qualityBadge}",
                                                fontFamily = InterFont,
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = Color.White.copy(alpha = 0.9f),
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier
                                                    .clip(CircleShape)
                                                    .background(Color(0x36000000))
                                                    .border(0.7.dp, Color(0x20FFFFFF), CircleShape)
                                                    .padding(horizontal = 12.dp, vertical = 5.dp),
                                            )
                                        }

                                        // Quick Like / Download / Shuffle / Repeat toggle pills
                                        Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                            IconButton(
                                                onClick = { AppContainer.library.toggleLike(track); interactionTick++ },
                                                modifier = Modifier.size(34.dp).clip(CircleShape).background(Color(0x2E000000)),
                                            ) {
                                                Icon(
                                                    if (isLiked) AppIcons.HeartFilled else AppIcons.HeartOutline,
                                                    contentDescription = if (isLiked) "Unlike" else "Like",
                                                    tint = if (isLiked) Color(0xFFFA2D48) else Color.White.copy(alpha = 0.78f),
                                                    modifier = Modifier.size(16.dp),
                                                )
                                            }
                                            IconButton(
                                                onClick = {
                                                    if (isDownloaded) AppContainer.downloadManager.remove(track.stableKey)
                                                    else if (!isDownloading) AppContainer.downloadManager.download(track)
                                                    interactionTick++
                                                },
                                                modifier = Modifier.size(34.dp).clip(CircleShape).background(Color(0x2E000000)),
                                            ) {
                                                Icon(
                                                    if (isDownloaded) AppIcons.Check else AppIcons.Download,
                                                    contentDescription = "Download offline",
                                                    tint = when {
                                                        isDownloaded -> Color(0xFF4ADE80)
                                                        isDownloading -> Color(0xFFFA2D48)
                                                        else -> Color.White.copy(alpha = 0.78f)
                                                    },
                                                    modifier = Modifier.size(16.dp),
                                                )
                                            }
                                            IconButton(
                                                onClick = { onToggleShuffle(); interactionTick++ },
                                                modifier = Modifier.size(34.dp).clip(CircleShape).background(Color(0x2E000000)),
                                            ) {
                                                Icon(
                                                    AppIcons.Shuffle,
                                                    contentDescription = "Shuffle",
                                                    tint = if (queueState.shuffleEnabled) Color(0xFFFA2D48) else Color.White.copy(alpha = 0.72f),
                                                    modifier = Modifier.size(16.dp),
                                                )
                                            }
                                            IconButton(
                                                onClick = { onCycleRepeat(); interactionTick++ },
                                                modifier = Modifier.size(34.dp).clip(CircleShape).background(Color(0x2E000000)),
                                            ) {
                                                Box(contentAlignment = Alignment.Center) {
                                                    Icon(
                                                        AppIcons.Repeat,
                                                        contentDescription = "Repeat",
                                                        tint = if (queueState.repeatMode != RepeatMode.OFF) Color(0xFFFA2D48) else Color.White.copy(alpha = 0.72f),
                                                        modifier = Modifier.size(16.dp),
                                                    )
                                                    if (queueState.repeatMode == RepeatMode.ONE) {
                                                        Text("1", fontSize = 7.sp, fontWeight = FontWeight.Bold, color = Color(0xFFFA2D48), modifier = Modifier.align(Alignment.TopEnd))
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }

                                PlaybackControls(
                                    positionProvider = effectivePosProvider,
                                    durationMs = durationMs,
                                    isPlaying = isPlaying,
                                    visible = controlsVisible,
                                    activeProviderLabel = lyricsData?.sourceProvider,
                                    onInteraction = { interactionTick++ },
                                    onPlayPause = onTogglePlay,
                                    onNext = onNext,
                                    onPrevious = onPrevious,
                                    onSeekCommit = { seekMs ->
                                        seekPreviewMs = null
                                        onSeekCommit(seekMs)
                                    },
                                    onLyricsSwitchClick = { showLyricsSwitch = true },
                                    accentColor = appliedAccent,
                                )
                            }

                            // Subtle bottom vignette while controls are hidden
                            if (!controlsVisible) {
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.BottomCenter)
                                        .fillMaxWidth()
                                        .height(64.dp)
                                        .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.25f)))),
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    // Lyrics Source Switcher Sheet
    if (showLyricsSwitch) {
        LyricsSourceSheet(
            providerOrder = providerOrder,
            activeProviderLabel = lyricsData?.sourceProvider,
            activeTimingType = lyricsData?.timingType,
            loadingProviderId = switchingProviderId,
            statusMessage = switchStatusMsg,
            onSelectProvider = { providerId ->
                switchingProviderId = providerId
                switchStatusMsg = null
                scope.launch {
                    val result = LyricsRepository.fetchFromProvider(
                        context = context,
                        songName = track.title,
                        artistName = track.artist,
                        providerId = providerId,
                        albumName = track.album.ifBlank { null },
                        durationMs = durationMs.takeIf { it > 0L },
                        explicit = track.explicit,
                    )
                    switchingProviderId = null
                    if (result != null && !result.isEmpty) {
                        lyricsData = result
                        lyricsError = null
                        showLyricsSwitch = false
                    } else {
                        switchStatusMsg = "No lyrics found on that provider."
                    }
                }
            },
            onSelectAuto = {
                switchingProviderId = "auto"
                switchStatusMsg = null
                scope.launch {
                    LyricsRepository.clearSongLyricsAndPin(context, track.title, track.artist)
                    val loaded = LyricsRepository.fetchLyrics(
                        context = context,
                        songName = track.title,
                        artistName = track.artist,
                        albumName = track.album.ifBlank { null },
                        durationMs = durationMs.takeIf { it > 0L },
                        explicit = track.explicit,
                    )
                    switchingProviderId = null
                    lyricsData = loaded.takeIf { !it.isEmpty }
                    lyricsError = if (loaded.isEmpty) "Lyrics not found" else null
                    showLyricsSwitch = false
                }
            },
            onDismiss = {
                showLyricsSwitch = false
                switchStatusMsg = null
            },
        )
    }
}
