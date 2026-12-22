package com.simplelyrics.simple_lyrics.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.simplelyrics.simple_lyrics.core.LyricsData
import com.simplelyrics.simple_lyrics.core.MediaNotificationListener
import com.simplelyrics.simple_lyrics.core.MediaState
import com.simplelyrics.simple_lyrics.core.PlaybackClock
import com.simplelyrics.simple_lyrics.data.ArtworkRepository
import com.simplelyrics.simple_lyrics.data.LyricsRepository
import com.simplelyrics.simple_lyrics.data.SettingsStore
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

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
    val staticVibrancy by SettingsStore.staticVibrancy.collectAsStateWithLifecycle()
    val staticContrast by SettingsStore.staticContrast.collectAsStateWithLifecycle()
    val performanceMode by SettingsStore.performanceModeEnabled.collectAsStateWithLifecycle()
    val animatedArtworkEnabled by SettingsStore.animatedArtworkEnabled.collectAsStateWithLifecycle()
    val showBgInFullScreen by SettingsStore.showBackgroundInFullScreenArtwork.collectAsStateWithLifecycle()
    val fontSizeSp by SettingsStore.lyricsFontSize.collectAsStateWithLifecycle()
    val romanization by SettingsStore.romanizationEnabled.collectAsStateWithLifecycle()
    val lyricsOffsetMs by SettingsStore.lyricsOffsetMs.collectAsStateWithLifecycle()
    val hapticEnabled by SettingsStore.hapticLyricsEnabled.collectAsStateWithLifecycle()

    val clock = remember { PlaybackClock() }
    var visualPosMs by remember { mutableLongStateOf(0L) }
    var useLyricsOffset by remember { mutableStateOf(true) }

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

    // Refresh native state when app resumes
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                MediaNotificationListener.refreshState()
            } else if (event == Lifecycle.Event.ON_PAUSE) {
                AnimatedArtworkPreloader.preload(context, null)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // Sync PlaybackClock whenever MediaState updates
    LaunchedEffect(mediaState) {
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
            fetchedArtwork = null
            tallArtworkUrl = null
            squareArtworkUrl = null
        }

        clock.sync(
            positionMs = mediaState.positionMs,
            isPlaying = mediaState.isAdvancing,
            durationMs = mediaState.durationMs,
            playbackRate = mediaState.playbackRate,
            songChanged = songChanged,
        )
        visualPosMs = clock.positionMs
    }

    // Frame-synced clock ticker for silky 60/120fps karaoke highlighting.
    // (MediaNotificationListener already pushes state changes via callbacks.)
    LaunchedEffect(mediaState.isAdvancing, mediaState.isEmpty) {
        if (mediaState.isEmpty) return@LaunchedEffect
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

    // Debounced lyrics + artwork fetch on track change (600ms settle)
    LaunchedEffect(mediaState.trackKey) {
        if (mediaState.isEmpty || !hasStableIdentity(mediaState)) return@LaunchedEffect
        val targetKey = mediaState.trackKey
        delay(600L)

        lyricsLoading = true
        lyricsError = null
        lyricsData = null

        launch {
            val art = ArtworkRepository.fetchArtwork(
                context = context,
                songName = mediaState.title,
                artistName = mediaState.artist,
                albumName = mediaState.album.ifBlank { null },
                durationMs = mediaState.durationMs,
                onAnimatedArtworkResolved = { tall, square ->
                    if (mediaState.trackKey == targetKey) {
                        tallArtworkUrl = tall.ifBlank { null }
                        squareArtworkUrl = square.ifBlank { null }
                    }
                },
            )
            if (mediaState.trackKey == targetKey && art != null) {
                art.largeBytes?.let { bytes ->
                    fetchedArtwork = decodeSampledBitmap(bytes, maxDimPx = 1024)
                }
                tallArtworkUrl = art.tallMasterUrl?.ifBlank { null }
                squareArtworkUrl = art.squareMasterUrl?.ifBlank { null }
            }
        }

        val data = LyricsRepository.fetchLyrics(
            context = context,
            songName = mediaState.title,
            artistName = mediaState.artist,
            albumName = mediaState.album.ifBlank { null },
            durationMs = mediaState.durationMs,
            onLyricsUpdate = { updated ->
                if (mediaState.trackKey == targetKey) {
                    lyricsData = updated
                    lyricsLoading = false
                    lyricsError = null
                }
            },
        )
        if (mediaState.trackKey == targetKey) {
            lyricsData = data
            lyricsLoading = false
            if (data.isEmpty) lyricsError = "Lyrics not found"
        }
    }

    val displayArtwork = fetchedArtwork ?: mediaState.albumArt
    val lyricsPosMs = if (useLyricsOffset) {
        (visualPosMs + lyricsOffsetMs).coerceAtLeast(0L)
    } else {
        visualPosMs
    }

    val handlePlayPause = {
        val nextAdvancing = !mediaState.isPlaying
        if (nextAdvancing) {
            // Wait for Apple Music to actually confirm STATE_PLAYING before advancing
            // the progress bar so it never climbs while audio is still paused.
            MediaNotificationListener.play()
        } else {
            // Freeze immediately on pause so lyrics stop right on beat.
            clock.setAdvancing(false)
            visualPosMs = clock.positionMs
            MediaNotificationListener.pause()
        }
    }
    val handleNext = { MediaNotificationListener.next() }
    val handlePrevious = { MediaNotificationListener.previous() }
    val handleSeekPreviewStart = { clock.beginPreview() }
    val handleSeekPreview: (Long) -> Unit = { ms ->
        clock.updatePreview(ms)
        visualPosMs = clock.positionMs
    }
    val handleSeekCommit: (Long) -> Unit = { ms ->
        clock.updatePreview(ms)
        clock.endPreview()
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
            staticVibrancy = staticVibrancy,
            staticContrast = staticContrast,
            performanceMode = performanceMode,
            isPlaying = mediaState.isPlaying,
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
                        Column(modifier = Modifier.fillMaxSize()) {
                            NowPlayingHeader(
                                mediaState = mediaState,
                                artwork = displayArtwork,
                                squareVideoUrl = squareArtworkUrl,
                                animatedArtworkEnabled = animatedArtworkEnabled && !performanceMode,
                                onArtworkClick = { showFullScreenArtwork = true },
                                onSettingsClick = { showSettings = true },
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
                                    positionMs = lyricsPosMs,
                                    isLoading = lyricsLoading,
                                    errorMessage = lyricsError,
                                    controlsVisible = controlsVisible,
                                    fontSizeSp = fontSizeSp,
                                    romanizationEnabled = romanization,
                                    performanceMode = performanceMode,
                                    hapticEnabled = hapticEnabled,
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
                                positionMs = visualPosMs,
                                durationMs = mediaState.durationMs,
                                isPlaying = mediaState.isPlaying,
                                visible = controlsVisible,
                                onInteraction = { registerInteraction() },
                                onPlayPause = handlePlayPause,
                                onNext = handleNext,
                                onPrevious = handlePrevious,
                                onSeekPreviewStart = handleSeekPreviewStart,
                                onSeekPreview = handleSeekPreview,
                                onSeekCommit = handleSeekCommit,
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
