package com.lyrq.app.ui

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Rect
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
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
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.sin
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lyrq.app.core.LyricsData
import com.lyrq.app.core.MediaNotificationListener
import com.lyrq.app.core.MediaState
import com.lyrq.app.core.PlaybackClock
import com.lyrq.app.core.QueueTrack
import com.lyrq.app.core.extractVibrantAccent
import com.lyrq.app.data.ArtworkRepository
import com.lyrq.app.data.CacheManager
import com.lyrq.app.data.LyricsRepository
import com.lyrq.app.data.MotionArtworkSource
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
    // Seamless in-app 90° CW stage morph — Activity stays locked portrait (zero OS rotation glitch!).
    var isLandscape by remember { mutableStateOf(false) }

    val mediaState by MediaNotificationListener.mediaState.collectAsStateWithLifecycle()

    val bgStyle by SettingsStore.backgroundStyle.collectAsStateWithLifecycle()
    val blurIntensity by SettingsStore.blurIntensity.collectAsStateWithLifecycle()
    val animSpeed by SettingsStore.blurAnimationSpeed.collectAsStateWithLifecycle()
    val grainIntensity by SettingsStore.grainIntensity.collectAsStateWithLifecycle()
    val staticVibrancy by SettingsStore.staticVibrancy.collectAsStateWithLifecycle()
    val staticContrast by SettingsStore.staticContrast.collectAsStateWithLifecycle()
    val parallaxEnabled by SettingsStore.parallaxEnabled.collectAsStateWithLifecycle()
    val parallaxStrength by SettingsStore.parallaxStrength.collectAsStateWithLifecycle()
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
    val lyricsOffsetMs by SettingsStore.lyricsOffsetMs.collectAsStateWithLifecycle()
    val hapticEnabled by SettingsStore.hapticLyricsEnabled.collectAsStateWithLifecycle()
    val hapticIntensity by SettingsStore.hapticIntensity.collectAsStateWithLifecycle()
    val wordToWordHaptics by SettingsStore.wordToWordHapticsEnabled.collectAsStateWithLifecycle()

    val clock = remember { PlaybackClock() }
    var visualPosMs by remember { mutableLongStateOf(0L) }
    var useLyricsOffset by remember { mutableStateOf(true) }
    var lastResyncAtMs by remember { mutableLongStateOf(0L) }
    var lastLineSyncAtMs by remember { mutableLongStateOf(0L) }

    var lyricsData by remember { mutableStateOf<LyricsData?>(null) }
    var lyricsLoading by remember { mutableStateOf(false) }
    var lyricsError by remember { mutableStateOf<String?>(null) }

    var fetchedArtwork by remember { mutableStateOf<Bitmap?>(null) }
    var tallArtworkUrl by remember { mutableStateOf<String?>(null) }
    var squareArtworkUrl by remember { mutableStateOf<String?>(null) }
    var canvasArtworkUrl by remember { mutableStateOf<String?>(null) }
    var lastStableKey by remember { mutableStateOf("") }

    var controlsVisible by remember { mutableStateOf(true) }
    var interactionTick by remember { mutableIntStateOf(0) }
    var showFullScreenArtwork by remember { mutableStateOf(false) }
    var showSettings by remember { mutableStateOf(false) }
    var showLyricsSwitch by remember { mutableStateOf(false) }
    val upcomingTracks = remember(mediaState.queue) { upcomingQueueTracks(mediaState.queue) }
    val nextQueueTrack = upcomingTracks.firstOrNull()
    var nextTrackArtwork by remember { mutableStateOf<Bitmap?>(null) }
    var switchingProviderId by remember { mutableStateOf<String?>(null) }
    var switchStatusMsg by remember { mutableStateOf<String?>(null) }
    var isAppStarted by remember { mutableStateOf(true) }
    val parallaxState = remember { ParallaxState() }
    val currentTrackKey by rememberUpdatedState(mediaState.trackKey)

    val activeMotionSelection = remember(motionArtworkSource, tallArtworkUrl, canvasArtworkUrl) {
        val apple = tallArtworkUrl?.takeIf { it.isNotBlank() }
        val canvas = canvasArtworkUrl?.takeIf { it.isNotBlank() }
        when (motionArtworkSource) {
            MotionArtworkSource.APPLE_FIRST -> when {
                apple != null -> apple to false
                canvas != null -> canvas to true
                else -> null to false
            }
            MotionArtworkSource.CANVAS_FIRST -> when {
                canvas != null -> canvas to true
                apple != null -> apple to false
                else -> null to false
            }
            MotionArtworkSource.APPLE_ONLY -> apple to false
            MotionArtworkSource.CANVAS_ONLY -> canvas to (canvas != null)
            MotionArtworkSource.OFF -> null to false
        }
    }
    val activeFullScreenVideoUrl = activeMotionSelection.first
    val activeFullScreenIsCanvas = activeMotionSelection.second

    // Preload active full-screen motion artwork (Apple tall HLS or Spotify Canvas MP4) paused in the background ONLY in portrait
    LaunchedEffect(activeFullScreenVideoUrl, motionArtworkSource, performanceMode, mediaState.isEmpty, isLandscape) {
        val url = if (!isLandscape && motionArtworkSource != MotionArtworkSource.OFF && !performanceMode && !mediaState.isEmpty) {
            activeFullScreenVideoUrl
        } else {
            null
        }
        AnimatedArtworkPreloader.preload(context, url)
    }

    // Re-check missing motion artwork right away if the user changes Motion Artwork source in Settings
    var skipInitialMotionCheck by remember { mutableStateOf(true) }
    LaunchedEffect(motionArtworkSource) {
        if (skipInitialMotionCheck) {
            skipInitialMotionCheck = false
            return@LaunchedEffect
        }
        if (mediaState.isEmpty || !hasStableIdentity(mediaState)) return@LaunchedEffect
        val targetKey = mediaState.trackKey
        val wantsCanvas = motionArtworkSource.usesCanvas && canvasArtworkUrl.isNullOrBlank()
        val wantsApple = motionArtworkSource.usesApple &&
            (tallArtworkUrl.isNullOrBlank() || squareArtworkUrl.isNullOrBlank())
        if (!wantsCanvas && !wantsApple) return@LaunchedEffect
        ArtworkRepository.fetchArtwork(
            context = context,
            songName = mediaState.title,
            artistName = mediaState.artist,
            albumName = mediaState.album.ifBlank { null },
            durationMs = mediaState.durationMs,
            explicit = mediaState.explicit,
            onAnimatedArtworkResolved = { tall, square ->
                if (currentTrackKey == targetKey) {
                    if (tall.isNotBlank()) tallArtworkUrl = tall
                    if (square.isNotBlank()) squareArtworkUrl = square
                }
            },
            onCanvasResolved = { canvas, _ ->
                if (currentTrackKey == targetKey && canvas.isNotBlank()) {
                    canvasArtworkUrl = canvas
                }
            },
        )
    }

    // Dismiss portrait full-screen artwork on rotate to landscape and reveal controls for 2.5s
    LaunchedEffect(isLandscape) {
        if (isLandscape) {
            showFullScreenArtwork = false
            controlsVisible = true
            interactionTick++
        }
    }

    // Immersive sticky fullscreen in landscape OR full-screen artwork: auto-hide status bar + bottom nav bar (swipe to peek)
    val isImmersive = (isLandscape || showFullScreenArtwork) && !showSettings && isAppStarted
    DisposableEffect(isImmersive) {
        val window = (context as? Activity)?.window
        if (window != null) {
            val controller = WindowCompat.getInsetsController(window, window.decorView)
            controller.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            if (isImmersive) {
                controller.hide(WindowInsetsCompat.Type.systemBars())
            } else {
                controller.show(WindowInsetsCompat.Type.systemBars())
            }
        }
        onDispose {
            if (window != null && isImmersive) {
                WindowCompat.getInsetsController(window, window.decorView)
                    .show(WindowInsetsCompat.Type.systemBars())
            }
        }
    }

    // Exclude a 196dp thumb band per portrait edge (Android's 200dp/edge cap) strictly in landscape
    // so EdgeBackGestureHandler stops hijacking vertical scrolls over landscape lyrics.
    DisposableEffect(isLandscape, isAppStarted) {
        val decorView = (context as? Activity)?.window?.decorView
        fun applyExclusion(v: android.view.View) {
            if (v.width <= 0 || v.height <= 0) return
            val density = v.resources.displayMetrics.density
            val edgePx = (48f * density).toInt()
            val bandH = (196f * density).toInt().coerceAtMost(v.height)
            val top = ((v.height * 0.64f) - bandH * 0.5f).toInt().coerceIn(0, v.height - bandH)
            v.systemGestureExclusionRects = listOf(
                Rect(0, top, edgePx, top + bandH),
                Rect(v.width - edgePx, top, v.width, top + bandH),
            )
        }
        val layoutListener = if (isLandscape && isAppStarted && decorView != null) {
            android.view.View.OnLayoutChangeListener { v, _, _, _, _, _, _, _, _ ->
                applyExclusion(v)
            }.also { listener ->
                decorView.addOnLayoutChangeListener(listener)
                applyExclusion(decorView)
            }
        } else {
            decorView?.systemGestureExclusionRects = emptyList()
            null
        }
        onDispose {
            if (layoutListener != null) decorView?.removeOnLayoutChangeListener(layoutListener)
            decorView?.systemGestureExclusionRects = emptyList()
        }
    }

    // Back press closes full-screen artwork or settings before exiting app
    BackHandler(enabled = showFullScreenArtwork || showSettings) {
        when {
            showSettings -> showSettings = false
            showFullScreenArtwork -> showFullScreenArtwork = false
        }
    }

    // Auto-hide playback controls (2.5s in landscape, 3.0s in portrait)
    LaunchedEffect(interactionTick, controlsVisible, isLandscape) {
        if (!controlsVisible) return@LaunchedEffect
        delay(if (isLandscape) 2500L else 3000L)
        controlsVisible = false
    }

    fun registerInteraction() {
        controlsVisible = true
        interactionTick++
    }

    // Refresh native state when app resumes; pause frame loops when stopped.
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> {
                    isAppStarted = true
                    val live = MediaNotificationListener.readLivePosition()
                    if (live != null && kotlin.math.abs(live.positionMs - clock.positionMs) > 35L) {
                        clock.forceSnap(
                            positionMs = live.positionMs,
                            isPlaying = live.isAdvancing,
                            durationMs = live.durationMs,
                            playbackRate = live.playbackRate,
                            sampleTimeMs = live.sampleTimeMs,
                        )
                    }
                    visualPosMs = clock.positionMs
                }
                Lifecycle.Event.ON_RESUME -> {
                    val live = MediaNotificationListener.readLivePosition()
                    if (live != null && kotlin.math.abs(live.positionMs - clock.positionMs) > 35L) {
                        clock.forceSnap(
                            positionMs = live.positionMs,
                            isPlaying = live.isAdvancing,
                            durationMs = live.durationMs,
                            playbackRate = live.playbackRate,
                            sampleTimeMs = live.sampleTimeMs,
                        )
                        visualPosMs = clock.positionMs
                    }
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
            canvasArtworkUrl = null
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
            canvasArtworkUrl = null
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

    // 5-second start-of-track watchdog: polls live MediaController position directly every 250ms
    // right after each song change (or app resume) so lyrics lock to the exact audio start millisecond.
    LaunchedEffect(mediaState.trackKey, isAppStarted) {
        if (mediaState.isEmpty || !isAppStarted || !hasStableIdentity(mediaState)) return@LaunchedEffect
        var prevAdvancing = mediaState.isAdvancing
        repeat(20) {
            delay(250L)
            val live = MediaNotificationListener.readLivePosition() ?: return@repeat
            val drift = kotlin.math.abs(live.positionMs - clock.positionMs)
            if (drift > 25L || live.isAdvancing != prevAdvancing) {
                prevAdvancing = live.isAdvancing
                clock.forceSnap(
                    positionMs = live.positionMs,
                    isPlaying = live.isAdvancing,
                    durationMs = live.durationMs,
                    playbackRate = live.playbackRate,
                    sampleTimeMs = live.sampleTimeMs,
                )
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
                    canvasArtworkUrl = cachedArt.canvasUrl?.ifBlank { null }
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
                explicit = mediaState.explicit,
                onAnimatedArtworkResolved = { tall, square ->
                    if (currentTrackKey == targetKey) {
                        tallArtworkUrl = tall.ifBlank { null }
                        squareArtworkUrl = square.ifBlank { null }
                    }
                },
                onCanvasResolved = { canvas, _ ->
                    if (currentTrackKey == targetKey) {
                        canvasArtworkUrl = canvas.ifBlank { null }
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
                    canvasArtworkUrl = art.canvasUrl?.ifBlank { null }
                }
            }
        }

        val data = LyricsRepository.fetchLyrics(
            context = context,
            songName = mediaState.title,
            artistName = mediaState.artist,
            albumName = mediaState.album.ifBlank { null },
            durationMs = mediaState.durationMs,
            explicit = mediaState.explicit,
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
    var artworkAccent by remember { mutableStateOf<Color?>(null) }
    LaunchedEffect(displayArtwork, adaptiveAccentEnabled, colorBloomEnabled) {
        if ((!adaptiveAccentEnabled && !colorBloomEnabled) || displayArtwork == null) {
            artworkAccent = null
            return@LaunchedEffect
        }
        val extracted = withContext(Dispatchers.Default) {
            extractVibrantAccent(displayArtwork)
        }
        artworkAccent = extracted
    }
    val uiAccent = if (adaptiveAccentEnabled) artworkAccent else null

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

    // Up Next artwork: reuse verified cache if already played; otherwise fetch a preview
    // WITHOUT writing to RAM/disk cache so Now Playing always fetches & caches with full metadata.
    LaunchedEffect(upNextEnabled, nextQueueTrack?.title, nextQueueTrack?.artist) {
        val next = nextQueueTrack
        nextTrackArtwork = null
        if (!upNextEnabled || next == null || next.title.isBlank() || next.artist.isBlank()) return@LaunchedEffect

        val cached = withContext(Dispatchers.IO) {
            ArtworkRepository.getCachedInstant(context, next.title, next.artist)
        }
        val cachedBmp = cached?.largeBytes?.let { bytes ->
            withContext(Dispatchers.Default) { decodeSampledBitmap(bytes, maxDimPx = 320) }
        }
        if (cachedBmp != null) {
            nextTrackArtwork = cachedBmp
            return@LaunchedEffect
        }

        val previewBytes = withContext(Dispatchers.IO) {
            ArtworkRepository.fetchArtworkPreview(next.title, next.artist)
        }
        val previewBmp = previewBytes?.let { bytes ->
            withContext(Dispatchers.Default) { decodeSampledBitmap(bytes, maxDimPx = 320) }
        }
        if (previewBmp != null) {
            nextTrackArtwork = previewBmp
        }
    }

    val fluidRotateEase = CubicBezierEasing(0.32f, 0f, 0.22f, 1f)
    val rotateProgress by animateFloatAsState(
        targetValue = if (isLandscape) 1f else 0f,
        animationSpec = tween(durationMillis = 520, easing = fluidRotateEase),
        label = "stage_rotate",
    )
    // Show Up Next during the final 15s→2s of a song when another track is queued (portrait & landscape).
    val inOutroUpNextWindow by remember(upNextEnabled, mediaState.durationMs, nextQueueTrack?.id) {
        derivedStateOf {
            if (!upNextEnabled) return@derivedStateOf false
            val dur = mediaState.durationMs
            val rem = dur - visualPosMs
            dur >= 20_000L && nextQueueTrack != null && rem in 2_001L..15_000L
        }
    }
    val portraitUpNextVisible = !isLandscape && !mediaState.isEmpty && inOutroUpNextWindow
    val portraitUpNextFadeDp by animateDpAsState(
        targetValue = if (portraitUpNextVisible) 66.dp else 0.dp,
        animationSpec = tween(durationMillis = if (portraitUpNextVisible) 520 else 420, easing = fluidRotateEase),
        label = "portrait_up_next_fade",
    )
    val landscapeShrinkActive = controlsVisible || (isLandscape && inOutroUpNextWindow)
    val controlsProgress by animateFloatAsState(
        targetValue = if (landscapeShrinkActive) 1f else 0f,
        animationSpec = tween(durationMillis = if (landscapeShrinkActive) 380 else 360, easing = fluidRotateEase),
        label = "landscape_controls_progress",
    )
    val liveStatusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    var savedStatusTop by remember { mutableStateOf(0.dp) }
    if (liveStatusTop > 0.dp) savedStatusTop = liveStatusTop

    val handleResync: () -> Boolean = {
        registerInteraction()
        val nowMs = android.os.SystemClock.elapsedRealtime()
        if (nowMs - lastResyncAtMs < 400L) {
            false
        } else {
            val live = MediaNotificationListener.readLivePosition()
            if (live == null || kotlin.math.abs(live.positionMs - clock.positionMs) < 60L) {
                false
            } else {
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
            }
        }
    }

    val handleLineSyncCheck: () -> Unit = {
        val nowMs = android.os.SystemClock.elapsedRealtime()
        if (nowMs - lastLineSyncAtMs >= 200L) {
            lastLineSyncAtMs = nowMs
            val live = MediaNotificationListener.readLivePosition()
            if (live != null && live.isAdvancing) {
                val adjusted = clock.smoothAlignIfDrifted(
                    positionMs = live.positionMs,
                    isPlaying = true,
                    durationMs = live.durationMs,
                    playbackRate = live.playbackRate,
                    sampleTimeMs = live.sampleTimeMs,
                    toleranceMs = 10L,
                )
                if (adjusted) {
                    visualPosMs = clock.positionMs
                }
            }
        }
    }

    val fullScreenTransition = updateTransition(
        targetState = showFullScreenArtwork && !mediaState.isEmpty,
        label = "fs_art_tx",
    )
    // True throughout opening, viewing, AND closing FullScreenArtwork so sharedBounds keeps its source bitmap.
    val fsActive = fullScreenTransition.currentState || fullScreenTransition.targetState

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val portW = maxWidth
        val portH = maxHeight
        val fgStrength = if (parallaxEnabled && !performanceMode) parallaxStrength.coerceIn(0f, 3f) else 0f

        // Shared ambient background stays unrotated and unbroken across portrait <-> landscape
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
            colorBloomEnabled = colorBloomEnabled,
            bloomColor = artworkAccent,
            bloomIntensity = colorBloomIntensity,
            bloomSpeed = colorBloomSpeed,
        )

        // 1. Portrait UI layer (unmounts cleanly at 0.38 so GPU never blurs two LyricsViews simultaneously)
        if (rotateProgress < 0.38f) {
            val portAlpha = (1f - rotateProgress / 0.36f).coerceIn(0f, 1f)
            val portScale = 1f - 0.04f * rotateProgress
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        alpha = portAlpha
                        scaleX = portScale
                        scaleY = portScale
                    },
            ) {
                SharedTransitionLayout(modifier = Modifier.fillMaxSize()) {
                    fullScreenTransition.AnimatedContent(
                        transitionSpec = {
                            fadeIn(tween(460)) togetherWith fadeOut(tween(420))
                        },
                    ) { isFullScreen ->
                        if (isFullScreen) {
                            FullScreenArtwork(
                                mediaState = mediaState,
                                artwork = displayArtwork,
                                tallVideoUrl = activeFullScreenVideoUrl,
                                positionProvider = { visualPosMs },
                                animatedEnabled = motionArtworkSource != MotionArtworkSource.OFF && !performanceMode,
                                showBgInFullScreen = showBgInFullScreen,
                                isCanvas = activeFullScreenIsCanvas,
                                accentColor = uiAccent,
                                onMotionError = {
                                    if (activeFullScreenIsCanvas) {
                                        ArtworkRepository.invalidateCanvasCache(context, mediaState.title, mediaState.artist)
                                        canvasArtworkUrl = null
                                    } else {
                                        tallArtworkUrl = null
                                    }
                                },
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
                                        hideArtworkSlot = !mediaState.isEmpty && !fsActive,
                                        onArtworkClick = { showFullScreenArtwork = true },
                                        onSettingsClick = { showSettings = true },
                                        onRotateClick = { isLandscape = true },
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
                                        Box(
                                            modifier = Modifier
                                                .weight(1f)
                                                .fillMaxWidth(),
                                        ) {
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
                                                topFadeExtraDp = portraitUpNextFadeDp,
                                                accentColor = uiAccent,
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
                                                onActiveLineChanged = handleLineSyncCheck,
                                                modifier = Modifier.fillMaxSize(),
                                            )

                                            PortraitUpNextOverlay(
                                                nextTrack = nextQueueTrack,
                                                artwork = nextTrackArtwork,
                                                visible = portraitUpNextVisible,
                                                onClick = { track ->
                                                    controlsVisible = false
                                                    MediaNotificationListener.skipToQueueItem(track.id)
                                                },
                                                accentColor = uiAccent,
                                                modifier = Modifier
                                                    .align(Alignment.TopCenter)
                                                    .fillMaxWidth(),
                                            )
                                        }
                                    }
                                }

                                if (!mediaState.isEmpty && !showSettings) {
                                    if (!controlsVisible) {
                                        // Block bottom taps from reaching lyrics underneath while revealing controls
                                        Box(
                                            modifier = Modifier
                                                .align(Alignment.BottomCenter)
                                                .fillMaxWidth()
                                                .height(96.dp)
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
                                        onResyncClick = handleResync,
                                        accentColor = uiAccent,
                                        modifier = Modifier.align(Alignment.BottomCenter),
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // 2. Virtual 90° CW Landscape UI layer (sweeps in seamlessly with ZERO OS rotation glitch!)
        val landLeftInset = maxOf(28.dp, savedStatusTop)
        val rightCutoutPad = maxOf(14.dp, savedStatusTop)
        val landRowW = portH - landLeftInset
        val landPaneW = landRowW * 0.42f
        val landInnerW = landPaneW - 26.dp
        val landInnerH = portW - 20.dp
        val landBigSize = minOf(landInnerW - 6.dp, landInnerH - 66.dp).coerceAtLeast(116.dp)
        val landSmallSize = minOf(landInnerW - 8.dp, landInnerH - 182.dp).coerceAtLeast(98.dp)
        val landArtSize = landBigSize + (landSmallSize - landBigSize) * controlsProgress
        val landBigBlockH = landBigSize + 12.dp + 48.dp
        val landSmallBlockH = landSmallSize + 10.dp + 48.dp + 124.dp
        val landTopBigY = ((landInnerH - landBigBlockH) / 2f).coerceAtLeast(0.dp)
        val landTopSmallY = ((landInnerH - landSmallBlockH) / 2f).coerceAtLeast(0.dp)
        val landArtTopY = 10.dp + landTopBigY + (landTopSmallY - landTopBigY) * controlsProgress

        if (rotateProgress > 0.40f) {
            val landAlpha = ((rotateProgress - 0.42f) / 0.42f).coerceIn(0f, 1f)
            val landScale = 0.96f + 0.04f * landAlpha
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .requiredSize(width = portH, height = portW)
                    .graphicsLayer {
                        rotationZ = 90f
                        alpha = landAlpha
                        scaleX = landScale
                        scaleY = landScale
                        if (fgStrength > 0f) {
                            // Remap portrait sensor axes to +90° CW virtual landscape stage
                            val tx = parallaxState.tiltY.floatValue
                            val ty = -parallaxState.tiltX.floatValue
                            translationX = tx * 24f * fgStrength
                            translationY = -ty * 18f * fgStrength
                            rotationY = tx * 3.8f * fgStrength
                            rotationX = ty * 2.8f * fgStrength
                            cameraDistance = 12f * density
                        }
                    },
            ) {
                if (mediaState.isEmpty) {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center,
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = "♪",
                                color = Color.White.copy(alpha = 0.22f),
                                fontSize = 52.sp,
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            Text(
                                text = "Waiting for music…",
                                fontFamily = DisplayFont,
                                color = Color.White.copy(alpha = 0.72f),
                                fontSize = 18.sp,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "Play a song in any music app.",
                                fontFamily = InterFont,
                                color = Color.White.copy(alpha = 0.38f),
                                fontSize = 13.sp,
                            )
                        }
                    }
                } else {
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(start = landLeftInset),
                    ) {
                        LandscapeLeftPane(
                            mediaState = mediaState,
                            artwork = displayArtwork,
                            squareVideoUrl = squareArtworkUrl,
                            animatedArtworkEnabled = animatedArtworkEnabled && !performanceMode,
                            controlsVisible = controlsVisible,
                            controlsProgress = controlsProgress,
                            outroUpNextVisible = inOutroUpNextWindow && !controlsVisible,
                            nextQueueTrack = nextQueueTrack,
                            nextQueueArtwork = nextTrackArtwork,
                            onUpNextClick = { track ->
                                controlsVisible = false
                                MediaNotificationListener.skipToQueueItem(track.id)
                            },
                            hideArtworkSlot = true,
                            positionProvider = { visualPosMs },
                            activeProviderLabel = lyricsData?.sourceProvider,
                            onToggleControls = {
                                if (controlsVisible) {
                                    controlsVisible = false
                                } else {
                                    registerInteraction()
                                }
                            },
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
                            onResyncClick = handleResync,
                            accentColor = uiAccent,
                            modifier = Modifier
                                .weight(0.42f)
                                .fillMaxHeight(),
                        )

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
                            controlsVisible = false,
                            alwaysFadeBottom = true,
                            accentColor = uiAccent,
                            fontSizeSp = fontSizeSp,
                            romanizationEnabled = romanization,
                            performanceMode = performanceMode,
                            isAppStarted = isAppStarted,
                            hapticEnabled = hapticEnabled,
                            hapticIntensity = hapticIntensity,
                            wordToWordHapticsEnabled = wordToWordHaptics,
                            onSeekMs = { target ->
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
                            onActiveLineChanged = handleLineSyncCheck,
                            modifier = Modifier
                                .weight(0.58f)
                                .fillMaxHeight()
                                .padding(start = 4.dp, end = rightCutoutPad),
                        )
                    }
                }

                // Soft glass Rotate + Settings buttons (44dp touch targets, 36dp visual circles)
                Row(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = 8.dp, end = rightCutoutPad),
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .clickable { isLandscape = false },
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
                                toPortrait = true,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .clickable { showSettings = true },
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

        // 3. Single continuous Hero Artwork (fixed layout size + GPU scale/rotate -> zero relayout/shadow churn!)
        if (!mediaState.isEmpty && !fsActive) {
            val portSize = 136.dp
            val portCx = 20.dp + portSize / 2f
            val portCy = savedStatusTop + 12.dp + portSize / 2f

            // Map landscape slot center back into unrotated portrait screen coordinates (+90° CW inverse)
            val landCx = landLeftInset + 14.dp + landInnerW / 2f
            val landCy = landArtTopY + landArtSize / 2f
            val landScreenCx = portW - landCy
            val landScreenCy = landCx

            val heroSize = portSize + (landArtSize - portSize) * rotateProgress
            val heroCx = portCx + (landScreenCx - portCx) * rotateProgress
            val heroCy = portCy + (landScreenCy - portCy) * rotateProgress
            val flipWave = sin(rotateProgress * PI).toFloat()
            val heroBmp = remember(displayArtwork) { displayArtwork?.asImageBitmap() }
            val heroScale = (heroSize / landBigSize).coerceAtLeast(0.1f)

            val haptics = LocalHapticFeedback.current
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .requiredSize(landBigSize)
                    .graphicsLayer {
                        val half = landBigSize.toPx() * 0.5f
                        var tx = heroCx.toPx() - half
                        var ty = heroCy.toPx() - half
                        if (fgStrength > 0f) {
                            tx += parallaxState.tiltX.floatValue * 24f * fgStrength
                            ty -= parallaxState.tiltY.floatValue * 18f * fgStrength
                        }
                        translationX = tx
                        translationY = ty
                        scaleX = heroScale
                        scaleY = heroScale
                        rotationZ = 90f * rotateProgress
                        rotationY = flipWave * 32f
                        cameraDistance = 14f * density
                        shadowElevation = 14.dp.toPx()
                        shape = RoundedCornerShape(6.dp)
                        clip = true
                    }
                    .pointerInput(isLandscape) {
                        var totalDrag = 0f
                        detectHorizontalDragGestures(
                            onDragStart = { totalDrag = 0f },
                            onHorizontalDrag = { change, dragAmount ->
                                change.consume()
                                totalDrag += dragAmount
                            },
                            onDragEnd = {
                                when {
                                    totalDrag < -110f -> {
                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        handleNext()
                                    }
                                    totalDrag > 110f -> {
                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        handlePrevious()
                                    }
                                }
                            },
                        )
                    }
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {
                            if (isLandscape) {
                                if (controlsVisible) controlsVisible = false else registerInteraction()
                            } else {
                                showFullScreenArtwork = true
                            }
                        },
                    )
                    .background(Color.White.copy(alpha = 0.08f)),
                contentAlignment = Alignment.Center,
            ) {
                val staticHero: @Composable () -> Unit = {
                    Crossfade(
                        targetState = heroBmp,
                        animationSpec = tween(durationMillis = 500),
                        label = "hero_art_fade",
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
                                    color = Color.White.copy(alpha = 0.30f),
                                    fontSize = 36.sp,
                                )
                            }
                        }
                    }
                }

                val sqUrl = squareArtworkUrl
                if (animatedArtworkEnabled && !performanceMode && !sqUrl.isNullOrBlank()) {
                    SquareAnimatedArtworkPlayer(
                        url = sqUrl,
                        isPlaying = mediaState.isPlaying,
                        placeholder = staticHero,
                    )
                } else {
                    staticHero()
                }
            }
        }

        // Phase 5: Settings & Cache Overlay (smooth open/close transition in both portrait & virtual landscape!)
        AnimatedVisibility(
            visible = showSettings,
            enter = fadeIn(tween(240)) + slideInHorizontally(tween(300)) { it / 4 },
            exit = fadeOut(tween(200)) + slideOutHorizontally(tween(260)) { it / 4 },
            modifier = if (isLandscape) {
                Modifier
                    .align(Alignment.Center)
                    .requiredSize(width = portH, height = portW)
                    .graphicsLayer { rotationZ = 90f }
            } else {
                Modifier.fillMaxSize()
            },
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
                            explicit = mediaState.explicit,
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
                            explicit = mediaState.explicit,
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

@Composable
private fun LandscapeLeftPane(
    mediaState: MediaState,
    artwork: Bitmap?,
    squareVideoUrl: String?,
    animatedArtworkEnabled: Boolean,
    controlsVisible: Boolean,
    controlsProgress: Float,
    outroUpNextVisible: Boolean = false,
    nextQueueTrack: QueueTrack? = null,
    nextQueueArtwork: Bitmap? = null,
    onUpNextClick: (QueueTrack) -> Unit = {},
    hideArtworkSlot: Boolean = false,
    positionProvider: () -> Long,
    activeProviderLabel: String?,
    onToggleControls: () -> Unit,
    onInteraction: () -> Unit,
    onPlayPause: () -> Unit,
    onNext: () -> Unit,
    onPrevious: () -> Unit,
    onSeekCommit: (Long) -> Unit,
    onLyricsSwitchClick: () -> Unit,
    onResyncClick: () -> Boolean,
    accentColor: Color? = null,
    modifier: Modifier = Modifier,
) {
    val imageBitmap = remember(artwork) { artwork?.asImageBitmap() }
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val currentOnToggle by rememberUpdatedState(onToggleControls)
    val currentOnNext by rememberUpdatedState(onNext)
    val currentOnPrevious by rememberUpdatedState(onPrevious)
    val swipeOffsetPx = remember { Animatable(0f) }

    BoxWithConstraints(
        modifier = modifier
            .padding(start = 14.dp, end = 12.dp, top = 10.dp, bottom = 10.dp)
            .pointerInput(Unit) {
                detectTapGestures { currentOnToggle() }
            },
        contentAlignment = Alignment.TopCenter,
    ) {
        val metaReserve = 48.dp
        val controlsReserve = 124.dp
        val bigSize = minOf(maxWidth - 6.dp, maxHeight - 66.dp).coerceAtLeast(116.dp)
        val smallSize = minOf(maxWidth - 8.dp, maxHeight - 182.dp).coerceAtLeast(98.dp)
        val progress = controlsProgress
        val artSize = bigSize + (smallSize - bigSize) * progress
        val metaGap = 12.dp - 2.dp * progress
        val bigBlockH = bigSize + 12.dp + metaReserve
        val smallBlockH = smallSize + 10.dp + metaReserve + controlsReserve
        val topBigY = ((maxHeight - bigBlockH) / 2f).coerceAtLeast(0.dp)
        val topSmallY = ((maxHeight - smallBlockH) / 2f).coerceAtLeast(0.dp)
        val blockTopY = topBigY + (topSmallY - topBigY) * progress
        val artCorner = 6.dp // Match portrait NowPlayingHeader artwork curve exactly

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer { translationY = blockTopY.toPx() },
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(
                modifier = Modifier
                    .size(artSize)
                    .pointerInput(Unit) {
                        var totalDrag = 0f
                        detectHorizontalDragGestures(
                            onDragStart = { totalDrag = 0f },
                            onHorizontalDrag = { change, dragAmount ->
                                change.consume()
                                totalDrag += dragAmount
                                val visual = (totalDrag * 0.30f).coerceIn(-60f, 60f)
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
                    .graphicsLayer { translationX = swipeOffsetPx.value }
                    .then(
                        if (hideArtworkSlot) {
                            Modifier
                        } else {
                            Modifier
                                .shadow(
                                    elevation = if (controlsVisible) 12.dp else 20.dp,
                                    shape = RoundedCornerShape(artCorner),
                                    clip = false,
                                )
                                .clip(RoundedCornerShape(artCorner))
                                .background(Color.White.copy(alpha = 0.08f))
                        },
                    )
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = { currentOnToggle() },
                    ),
                contentAlignment = Alignment.Center,
            ) {
                if (!hideArtworkSlot) {
                    val staticContent: @Composable () -> Unit = {
                        Crossfade(
                            targetState = imageBitmap,
                            animationSpec = tween(durationMillis = 500),
                            label = "landscape_art_fade",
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
                                        color = Color.White.copy(alpha = 0.30f),
                                        fontSize = 44.sp,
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

            Spacer(modifier = Modifier.height(metaGap))

            AnimatedContent(
                targetState = mediaState.trackKey,
                transitionSpec = { fadeIn() togetherWith fadeOut() },
                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
                label = "landscape_meta",
            ) { _ ->
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    FadingMarqueeText(
                        text = mediaState.title,
                        style = TextStyle(
                            fontFamily = DisplayFont,
                            color = Color.White,
                            fontSize = 19.sp,
                            fontWeight = FontWeight.Bold,
                        ),
                        centerWhenFits = true,
                    )
                    if (mediaState.artist.isNotBlank()) {
                        FadingMarqueeText(
                            text = mediaState.artist,
                            style = TextStyle(
                                fontFamily = InterFont,
                                color = Color.White.copy(alpha = 0.68f),
                                fontSize = 14.sp,
                                fontWeight = FontWeight.Medium,
                            ),
                            centerWhenFits = true,
                        )
                    }
                }
            }
        }

        // Pure linear fade in/out anchored below shrunk metadata — zero clipping edge, zero fade mask on visible controls.
        PlaybackControls(
            positionProvider = positionProvider,
            durationMs = mediaState.durationMs,
            isPlaying = mediaState.isPlaying,
            visible = controlsVisible,
            activeProviderLabel = activeProviderLabel,
            onInteraction = onInteraction,
            onPlayPause = onPlayPause,
            onNext = onNext,
            onPrevious = onPrevious,
            onSeekCommit = onSeekCommit,
            onLyricsSwitchClick = onLyricsSwitchClick,
            onResyncClick = onResyncClick,
            accentColor = accentColor,
            compact = true,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(bottom = 2.dp),
        )

        LandscapeUpNextCard(
            nextTrack = nextQueueTrack,
            artwork = nextQueueArtwork,
            visible = outroUpNextVisible,
            onClick = onUpNextClick,
            accentColor = accentColor,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(bottom = 2.dp),
        )
    }
}
