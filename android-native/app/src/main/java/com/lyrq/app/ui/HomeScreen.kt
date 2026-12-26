package com.lyrq.app.ui

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lyrq.app.core.LyricsData
import com.lyrq.app.core.MediaNotificationListener
import com.lyrq.app.core.MediaState
import com.lyrq.app.core.PlaybackClock
import com.lyrq.app.core.QueueTrack
import com.lyrq.app.data.ArtworkRepository
import com.lyrq.app.data.CacheManager
import com.lyrq.app.data.LyricsRepository
import com.lyrq.app.data.SettingsStore
import com.lyrq.app.data.TtmlParser
import com.lyrq.app.data.providers.LyricsProviderCatalog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun HomeScreen() {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()

    val mediaState by MediaNotificationListener.mediaState.collectAsStateWithLifecycle()

    val bgStyle by SettingsStore.backgroundStyle.collectAsStateWithLifecycle()
    val blurIntensity by SettingsStore.blurIntensity.collectAsStateWithLifecycle()
    val animSpeed by SettingsStore.blurAnimationSpeed.collectAsStateWithLifecycle()
    val grainIntensity by SettingsStore.grainIntensity.collectAsStateWithLifecycle()
    val staticVibrancy by SettingsStore.staticVibrancy.collectAsStateWithLifecycle()
    val staticContrast by SettingsStore.staticContrast.collectAsStateWithLifecycle()
    val parallaxEnabled by SettingsStore.parallaxEnabled.collectAsStateWithLifecycle()
    val parallaxStrength by SettingsStore.parallaxStrength.collectAsStateWithLifecycle()
    val keepScreenOn by SettingsStore.keepScreenOnEnabled.collectAsStateWithLifecycle()
    val performanceMode by SettingsStore.performanceModeEnabled.collectAsStateWithLifecycle()
    val animatedArtworkEnabled by SettingsStore.animatedArtworkEnabled.collectAsStateWithLifecycle()
    val showBgInFullScreen by SettingsStore.showBackgroundInFullScreenArtwork.collectAsStateWithLifecycle()
    val providerOrder by SettingsStore.providerOrder.collectAsStateWithLifecycle()
    val fontSizeSp by SettingsStore.lyricsFontSize.collectAsStateWithLifecycle()
    val romanization by SettingsStore.romanizationEnabled.collectAsStateWithLifecycle()
    val lyricsOffsetMs by SettingsStore.lyricsOffsetMs.collectAsStateWithLifecycle()
    val hapticEnabled by SettingsStore.hapticLyricsEnabled.collectAsStateWithLifecycle()
    val hapticIntensity by SettingsStore.hapticIntensity.collectAsStateWithLifecycle()
    val wordToWordHaptics by SettingsStore.wordToWordHapticsEnabled.collectAsStateWithLifecycle()

    val clock = remember { PlaybackClock() }
    var visualPosMs by remember { mutableLongStateOf(0L) }
    var useLyricsOffset by remember { mutableStateOf(true) }
    var lastResyncAtMs by remember { mutableLongStateOf(0L) }

    var lyricsData by remember { mutableStateOf<LyricsData?>(null) }
    var lyricsLoading by remember { mutableStateOf(false) }
    var lyricsError by remember { mutableStateOf<String?>(null) }

    var fetchedArtwork by remember { mutableStateOf<Bitmap?>(null) }
    var tallArtworkUrl by remember { mutableStateOf<String?>(null) }
    var squareArtworkUrl by remember { mutableStateOf<String?>(null) }
    var lastStableKey by remember { mutableStateOf("") }

    var controlsVisible by remember { mutableStateOf(true) }
    var interactionTick by remember { mutableIntStateOf(0) }
    var showFullScreenArtwork by remember { mutableStateOf(false) }
    var showSettings by remember { mutableStateOf(false) }
    var showLyricsSwitch by remember { mutableStateOf(false) }
    var switchingProviderId by remember { mutableStateOf<String?>(null) }
    var switchStatusMsg by remember { mutableStateOf<String?>(null) }
    var isAppStarted by remember { mutableStateOf(true) }
    val parallaxState = remember { ParallaxState() }
    val currentTrackKey by rememberUpdatedState(mediaState.trackKey)

    // Preload tall animated artwork paused in the background for instant full-screen open
    LaunchedEffect(tallArtworkUrl, animatedArtworkEnabled, performanceMode, mediaState.isEmpty) {
        val url = if (animatedArtworkEnabled && !performanceMode && !mediaState.isEmpty) {
            tallArtworkUrl
        } else {
            null
        }
        AnimatedArtworkPreloader.preload(context, url)
    }

    // Back press closes full-screen artwork or settings before exiting app
    BackHandler(enabled = showFullScreenArtwork || showSettings) {
        when {
            showSettings -> showSettings = false
            showFullScreenArtwork -> showFullScreenArtwork = false
        }
    }

    // Auto-hide playback controls after 3s of inactivity
    LaunchedEffect(interactionTick, controlsVisible) {
        if (!controlsVisible) return@LaunchedEffect
        delay(3000L)
        controlsVisible = false
    }

    fun registerInteraction() {
        controlsVisible = true
        interactionTick++
    }

    // Keep screen awake strictly while music is actively playing in the foreground
    DisposableEffect(keepScreenOn, mediaState.isPlaying, isAppStarted) {
        val window = (context as? Activity)?.window
        if (keepScreenOn && mediaState.isPlaying && isAppStarted) {
            window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        onDispose {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    // Refresh native state when app resumes; pause frame loops when stopped.
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> {
                    isAppStarted = true
                    visualPosMs = clock.positionMs
                }
                Lifecycle.Event.ON_RESUME -> {
                    MediaNotificationListener.refreshState()
                }
                Lifecycle.Event.ON_PAUSE -> {
                    AnimatedArtworkPreloader.preload(context, null)
                }
                Lifecycle.Event.ON_STOP -> {
                    isAppStarted = false
                }
                else -> {}
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // Sync PlaybackClock ONLY when authoritative playback timing/track fields change.
    // Ignores async album-art and queue updates so stale positionMs never yanks the clock back.
    LaunchedEffect(
        mediaState.isEmpty,
        mediaState.trackKey,
        mediaState.positionMs,
        mediaState.positionUpdatedAtMs,
        mediaState.isAdvancing,
        mediaState.playbackRate,
        mediaState.durationMs,
    ) {
        if (mediaState.isEmpty) {
            clock.reset()
            visualPosMs = 0L
            lyricsData = null
            lyricsError = null
            lyricsLoading = false
            fetchedArtwork = null
            tallArtworkUrl = null
            squareArtworkUrl = null
            lastStableKey = ""
            showFullScreenArtwork = false
            return@LaunchedEffect
        }

        val stable = hasStableIdentity(mediaState)
        val songChanged = stable && mediaState.trackKey != lastStableKey
        if (stable) lastStableKey = mediaState.trackKey

        if (songChanged) {
            useLyricsOffset = true
            // Always keep previous artwork visible until the new track's cover finishes loading
            // for one seamless previous -> next crossfade (no black flash, no double fade).
            tallArtworkUrl = null
            squareArtworkUrl = null
        }

        clock.sync(
            positionMs = mediaState.positionMs,
            isPlaying = mediaState.isAdvancing,
            durationMs = mediaState.durationMs,
            playbackRate = mediaState.playbackRate,
            songChanged = songChanged,
            sampleTimeMs = mediaState.positionUpdatedAtMs,
        )
        visualPosMs = clock.positionMs
    }

    // Frame-synced clock ticker for silky 60/120fps karaoke highlighting (paused when backgrounded).
    LaunchedEffect(mediaState.isAdvancing, mediaState.isEmpty, isAppStarted) {
        if (mediaState.isEmpty || !isAppStarted) return@LaunchedEffect
        if (!mediaState.isAdvancing) {
            visualPosMs = clock.positionMs
            return@LaunchedEffect
        }
        while (true) {
            withFrameNanos {
                visualPosMs = clock.positionMs
            }
        }
    }

    // Instant RAM/disk-cache hit on track change for BOTH lyrics and artwork; 600ms debounce only for network fetch.
    LaunchedEffect(mediaState.trackKey) {
        if (mediaState.isEmpty || !hasStableIdentity(mediaState)) return@LaunchedEffect
        val targetKey = mediaState.trackKey
        var appliedArtworkKey: String? = null

        // Immediately load cached artwork (RAM -> disk) in parallel with cached lyrics (zero 600ms wait!).
        val instantArtJob = launch {
            val cachedArt = withContext(Dispatchers.IO) {
                ArtworkRepository.getCachedInstant(context, mediaState.title, mediaState.artist)
            }
            if (currentTrackKey == targetKey && cachedArt != null) {
                val decoded = cachedArt.largeBytes?.let { bytes ->
                    withContext(Dispatchers.Default) {
                        decodeSampledBitmap(bytes, maxDimPx = 1080)
                    }
                }
                if (currentTrackKey == targetKey) {
                    if (decoded != null) {
                        fetchedArtwork = decoded
                        appliedArtworkKey = targetKey
                    }
                    tallArtworkUrl = cachedArt.tallMasterUrl?.ifBlank { null }
                    squareArtworkUrl = cachedArt.squareMasterUrl?.ifBlank { null }
                }
            }
        }

        // Show cached lyrics immediately without waiting 600ms.
        val cachedInstant = withContext(Dispatchers.IO) {
            val diskKey = CacheManager.makeKey(mediaState.title, mediaState.artist)
            val raw = CacheManager.readLyrics(context, diskKey) ?: return@withContext null
            val parsed = TtmlParser.parse(raw)
            if (parsed.isEmpty) null else {
                val src = CacheManager.readLyricsProvider(context, diskKey)
                if (src.isNullOrBlank()) parsed else parsed.copy(sourceProvider = src)
            }
        }
        if (currentTrackKey == targetKey && cachedInstant != null) {
            lyricsData = cachedInstant
            lyricsLoading = false
            lyricsError = null
        } else {
            lyricsLoading = true
            lyricsError = null
            lyricsData = null
        }

        delay(600L)
        instantArtJob.join()

        launch {
            val art = ArtworkRepository.fetchArtwork(
                context = context,
                songName = mediaState.title,
                artistName = mediaState.artist,
                albumName = mediaState.album.ifBlank { null },
                durationMs = mediaState.durationMs,
                onAnimatedArtworkResolved = { tall, square ->
                    if (currentTrackKey == targetKey) {
                        tallArtworkUrl = tall.ifBlank { null }
                        squareArtworkUrl = square.ifBlank { null }
                    }
                },
            )
            if (currentTrackKey == targetKey && art != null) {
                if (appliedArtworkKey != targetKey) {
                    val decoded = art.largeBytes?.let { bytes ->
                        withContext(Dispatchers.Default) {
                            decodeSampledBitmap(bytes, maxDimPx = 1080)
                        }
                    }
                    if (currentTrackKey == targetKey && decoded != null) {
                        fetchedArtwork = decoded
                    }
                }
                if (currentTrackKey == targetKey) {
                    tallArtworkUrl = art.tallMasterUrl?.ifBlank { null }
                    squareArtworkUrl = art.squareMasterUrl?.ifBlank { null }
                }
            }
        }

        val data = LyricsRepository.fetchLyrics(
            context = context,
            songName = mediaState.title,
            artistName = mediaState.artist,
            albumName = mediaState.album.ifBlank { null },
            durationMs = mediaState.durationMs,
            onLyricsUpdate = { updated ->
                if (currentTrackKey == targetKey) {
                    lyricsData = updated
                    lyricsLoading = false
                    lyricsError = null
                }
            },
        )
        if (currentTrackKey == targetKey) {
            val sameAsDisplayed = cachedInstant != null &&
                lyricsData === cachedInstant &&
                data.sourceProvider == cachedInstant.sourceProvider &&
                data.timingType == cachedInstant.timingType &&
                data.lines.size == cachedInstant.lines.size
            if (!sameAsDisplayed) {
                lyricsData = data
            }
            lyricsLoading = false
            if (data.isEmpty) lyricsError = "Lyrics not found"
        }
    }

    val displayArtwork = fetchedArtwork ?: mediaState.albumArt

    val handlePlayPause = {
        if (mediaState.isAdvancing) {
            // Freeze immediately on pause so lyrics stop right on beat.
            clock.setAdvancing(false)
            visualPosMs = clock.positionMs
        }
        MediaNotificationListener.togglePlayPause()
    }
    val handleNext = { MediaNotificationListener.next() }
    val handlePrevious = { MediaNotificationListener.previous() }
    val handleSeekPreviewStart = { clock.beginPreview() }
    val handleSeekPreview: (Long) -> Unit = { ms ->
        clock.updatePreview(ms)
        visualPosMs = clock.positionMs
    }
    val handleSeekCommit: (Long) -> Unit = { ms ->
        if (clock.isPreviewing) {
            clock.updatePreview(ms)
            clock.endPreview()
        } else {
            clock.beginSeek(ms)
        }
        visualPosMs = clock.positionMs
        MediaNotificationListener.seekTo(ms)
    }

    Box(modifier = Modifier.fillMaxSize()) {
        // Shared ambient background behind both Home and transparent FullScreenArtwork
        BackgroundLayer(
            artwork = displayArtwork,
            style = bgStyle,
            blurIntensity = blurIntensity,
            animationSpeed = animSpeed,
            grainIntensity = grainIntensity,
            staticVibrancy = staticVibrancy,
            staticContrast = staticContrast,
            parallaxEnabled = parallaxEnabled,
            parallaxStrength = parallaxStrength,
            performanceMode = performanceMode,
            isPlaying = mediaState.isPlaying && isAppStarted,
            isAppActive = isAppStarted,
            parallaxState = parallaxState,
        )

        SharedTransitionLayout(modifier = Modifier.fillMaxSize()) {
            AnimatedContent(
                targetState = showFullScreenArtwork && !mediaState.isEmpty,
                transitionSpec = {
                    fadeIn(tween(460)) togetherWith fadeOut(tween(420))
                },
                label = "artwork_morph",
            ) { isFullScreen ->
                if (isFullScreen) {
                    FullScreenArtwork(
                        mediaState = mediaState,
                        artwork = displayArtwork,
                        tallVideoUrl = tallArtworkUrl,
                        positionMs = visualPosMs,
                        animatedEnabled = animatedArtworkEnabled && !performanceMode,
                        showBgInFullScreen = showBgInFullScreen,
                        onDismiss = { showFullScreenArtwork = false },
                        onPlayPause = handlePlayPause,
                        onNext = handleNext,
                        onPrevious = handlePrevious,
                        onSeekPreviewStart = handleSeekPreviewStart,
                        onSeekPreview = handleSeekPreview,
                        onSeekCommit = handleSeekCommit,
                        sharedTransitionScope = this@SharedTransitionLayout,
                        animatedVisibilityScope = this@AnimatedContent,
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .pointerInput(Unit) {
                                detectTapGestures { registerInteraction() }
                            },
                    ) {
                        val fgStrength = if (parallaxEnabled && !performanceMode) parallaxStrength.coerceIn(0f, 3f) else 0f
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer {
                                    if (fgStrength > 0f) {
                                        val tx = parallaxState.tiltX.floatValue
                                        val ty = parallaxState.tiltY.floatValue
                                        translationX = tx * 28f * fgStrength
                                        translationY = -ty * 20f * fgStrength
                                        rotationY = tx * 4.2f * fgStrength
                                        rotationX = ty * 3.2f * fgStrength
                                        cameraDistance = 12f * density
                                    }
                                },
                        ) {
                            NowPlayingHeader(
                                mediaState = mediaState,
                                artwork = displayArtwork,
                                squareVideoUrl = squareArtworkUrl,
                                animatedArtworkEnabled = animatedArtworkEnabled && !performanceMode,
                                onArtworkClick = { showFullScreenArtwork = true },
                                onSettingsClick = { showSettings = true },
                                onNext = handleNext,
                                onPrevious = handlePrevious,
                                sharedTransitionScope = this@SharedTransitionLayout,
                                animatedVisibilityScope = this@AnimatedContent,
                            )

                            if (mediaState.isEmpty) {
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxWidth(),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                        Text(
                                            text = "♪",
                                            color = Color.White.copy(alpha = 0.22f),
                                            fontSize = 56.sp,
                                        )
                                        Spacer(modifier = Modifier.height(14.dp))
                                        Text(
                                            text = "Waiting for music…",
                                            fontFamily = DisplayFont,
                                            color = Color.White.copy(alpha = 0.72f),
                                            fontSize = 18.sp,
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                        Spacer(modifier = Modifier.height(6.dp))
                                        Text(
                                            text = "Play a song in any music app.",
                                            fontFamily = InterFont,
                                            color = Color.White.copy(alpha = 0.38f),
                                            fontSize = 13.sp,
                                            textAlign = TextAlign.Center,
                                        )
                                    }
                                }
                            } else {
                                LyricsView(
                                    trackKey = mediaState.trackKey,
                                    lyricsData = lyricsData,
                                    positionProvider = {
                                        if (useLyricsOffset) {
                                            (visualPosMs + lyricsOffsetMs).coerceAtLeast(0L)
                                        } else {
                                            visualPosMs
                                        }
                                    },
                                    isLoading = lyricsLoading,
                                    errorMessage = lyricsError,
                                    controlsVisible = controlsVisible,
                                    fontSizeSp = fontSizeSp,
                                    romanizationEnabled = romanization,
                                    performanceMode = performanceMode,
                                    isAppStarted = isAppStarted,
                                    hapticEnabled = hapticEnabled,
                                    hapticIntensity = hapticIntensity,
                                    wordToWordHapticsEnabled = wordToWordHaptics,
                                    onSeekMs = { target ->
                                        registerInteraction()
                                        clock.beginSeek(target)
                                        visualPosMs = clock.positionMs
                                        MediaNotificationListener.seekTo(target)
                                        scope.launch {
                                            delay(250L)
                                            MediaNotificationListener.refreshState()
                                        }
                                    },
                                    onLyricsInteraction = {
                                        useLyricsOffset = false
                                    },
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxWidth(),
                                )
                            }
                        }

                        if (!mediaState.isEmpty && !showSettings) {
                            if (!controlsVisible) {
                                // Block bottom taps from reaching lyrics underneath while revealing controls
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.BottomCenter)
                                        .fillMaxWidth()
                                        .height(175.dp)
                                        .pointerInput(Unit) {
                                            detectTapGestures { registerInteraction() }
                                        },
                                )
                            }
                            PlaybackControls(
                                positionProvider = { visualPosMs },
                                durationMs = mediaState.durationMs,
                                isPlaying = mediaState.isPlaying,
                                visible = controlsVisible,
                                activeProviderLabel = lyricsData?.sourceProvider,
                                onInteraction = { registerInteraction() },
                                onPlayPause = handlePlayPause,
                                onNext = handleNext,
                                onPrevious = handlePrevious,
                                onSeekCommit = handleSeekCommit,
                                onLyricsSwitchClick = {
                                    registerInteraction()
                                    switchStatusMsg = null
                                    showLyricsSwitch = true
                                },
                                onResyncClick = {
                                    registerInteraction()
                                    val nowMs = android.os.SystemClock.elapsedRealtime()
                                    // Spam-proof cooldown + smart drift check: skip if already near-perfect (<60ms).
                                    if (nowMs - lastResyncAtMs < 400L) return@PlaybackControls false
                                    val live = MediaNotificationListener.readLivePosition() ?: return@PlaybackControls false
                                    val driftMs = kotlin.math.abs(live.positionMs - clock.positionMs)
                                    if (driftMs < 60L) return@PlaybackControls false
                                    lastResyncAtMs = nowMs
                                    clock.forceSnap(
                                        positionMs = live.positionMs,
                                        isPlaying = live.isAdvancing,
                                        durationMs = live.durationMs,
                                        playbackRate = live.playbackRate,
                                        sampleTimeMs = live.sampleTimeMs,
                                    )
                                    visualPosMs = clock.positionMs
                                    true
                                },
                                modifier = Modifier.align(Alignment.BottomCenter),
                            )
                        }
                    }
                }
            }
        }

        // Phase 5: Settings & Cache Overlay
        AnimatedVisibility(
            visible = showSettings,
            enter = fadeIn(tween(220)) + slideInHorizontally(tween(280)) { it / 4 },
            exit = fadeOut(tween(180)) + slideOutHorizontally(tween(240)) { it / 4 },
        ) {
            SettingsScreen(onBack = { showSettings = false })
        }

        if (showLyricsSwitch && !mediaState.isEmpty) {
            LyricsSourceSheet(
                providerOrder = providerOrder,
                activeProviderLabel = lyricsData?.sourceProvider,
                activeTimingType = lyricsData?.timingType,
                loadingProviderId = switchingProviderId,
                statusMessage = switchStatusMsg,
                onSelectProvider = { providerId ->
                    val targetKey = mediaState.trackKey
                    switchingProviderId = providerId
                    switchStatusMsg = null
                    scope.launch {
                        val fetched = LyricsRepository.fetchFromProvider(
                            context = context,
                            songName = mediaState.title,
                            artistName = mediaState.artist,
                            providerId = providerId,
                            albumName = mediaState.album.ifBlank { null },
                            durationMs = mediaState.durationMs,
                        )
                        switchingProviderId = null
                        if (fetched != null && mediaState.trackKey == targetKey) {
                            lyricsData = fetched
                            lyricsError = null
                            showLyricsSwitch = false
                        } else {
                            val label = LyricsProviderCatalog.metaOf(providerId)?.displayName ?: providerId
                            switchStatusMsg = "No lyrics found on $label"
                        }
                    }
                },
                onSelectAuto = {
                    val targetKey = mediaState.trackKey
                    switchingProviderId = "auto"
                    switchStatusMsg = null
                    scope.launch {
                        LyricsRepository.clearSongLyricsAndPin(context, mediaState.title, mediaState.artist)
                        val fetched = LyricsRepository.fetchLyrics(
                            context = context,
                            songName = mediaState.title,
                            artistName = mediaState.artist,
                            albumName = mediaState.album.ifBlank { null },
                            durationMs = mediaState.durationMs,
                            onLyricsUpdate = { updated ->
                                if (mediaState.trackKey == targetKey) {
                                    lyricsData = updated
                                    lyricsError = null
                                }
                            },
                        )
                        switchingProviderId = null
                        if (mediaState.trackKey == targetKey) {
                            lyricsData = fetched
                            lyricsError = if (fetched.isEmpty) "Lyrics not found" else null
                        }
                        showLyricsSwitch = false
                    }
                },
                onDismiss = {
                    if (switchingProviderId == null) showLyricsSwitch = false
                },
            )
        }
    }
}

private fun decodeSampledBitmap(bytes: ByteArray, maxDimPx: Int): Bitmap? {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
    var sampleSize = 1
    val maxDim = maxOf(bounds.outWidth, bounds.outHeight)
    while (maxDim / sampleSize > maxDimPx) sampleSize *= 2
    val opts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
    return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
}

private fun hasStableIdentity(state: MediaState): Boolean {
    if (state.isEmpty) return false
    val t = state.title.trim()
    val a = state.artist.trim()
    if (t.isEmpty() || t == "Unknown Title" || t == MediaState.NO_MEDIA_TITLE) return false
    if (a.isEmpty() || a == "Unknown Artist") return false
    return true
}
