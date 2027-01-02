package com.lyrq.player

import android.content.ComponentName
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import com.lyrq.player.core.Album
import com.lyrq.player.core.AppContainer
import com.lyrq.player.core.Artist
import com.lyrq.player.core.Playlist
import com.lyrq.player.core.Track
import com.lyrq.player.data.library.PlaylistEntity
import com.lyrq.player.playback.PlayerService
import com.lyrq.player.ui.AddToPlaylistSheet
import com.lyrq.player.ui.AddonsSheet
import com.lyrq.player.ui.AlbumDetailScreen
import com.lyrq.player.ui.AppBackdrop
import com.lyrq.player.ui.AppIcons
import com.lyrq.player.ui.ArtistDetailScreen
import com.lyrq.player.ui.GlassPrefs
import com.lyrq.player.ui.HomeScreen
import com.lyrq.player.ui.LayoutTokens
import com.lyrq.player.ui.LibraryScreen
import com.lyrq.player.ui.LocalLiveBlurEnabled
import com.lyrq.player.ui.LocalPlaylistDetailScreen
import com.lyrq.player.ui.LyrqPlayerTheme
import com.lyrq.player.ui.MiniPlayerPill
import com.lyrq.player.ui.PlayerColors
import com.lyrq.player.ui.PlaylistDetailScreen
import com.lyrq.player.ui.QueueSheet
import com.lyrq.player.ui.SearchScreen
import com.lyrq.player.ui.SettingsScreen
import com.lyrq.player.ui.TrackActionSheet
import com.lyrq.player.ui.backdropSource
import com.lyrq.player.ui.liveGlassPill
import com.lyrq.player.ui.nowplaying.NowPlayingScreen
import com.lyrq.player.ui.pressScale
import com.lyrq.player.ui.rememberAppBackdrop
import kotlinx.coroutines.launch

private enum class MainTab(val label: String, val icon: ImageVector, val activeIcon: ImageVector) {
    HOME("Home", AppIcons.HomeOutline, AppIcons.Home),
    LIBRARY("Library", AppIcons.Library, AppIcons.Library),
    SEARCH("Search", AppIcons.Search, AppIcons.Search),
}

private sealed interface DetailRoute {
    data class AlbumPage(val album: Album) : DetailRoute
    data class ArtistPage(val artist: Artist) : DetailRoute
    data class PlaylistPage(val playlist: Playlist) : DetailRoute
    data class LocalPlaylistPage(val playlist: PlaylistEntity) : DetailRoute
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        AppContainer.init(this)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        setContent {
            val liveBlurEnabled by GlassPrefs.liveBlurEnabled.collectAsState()
            CompositionLocalProvider(LocalLiveBlurEnabled provides liveBlurEnabled) {
                LyrqPlayerTheme {
                    Surface(modifier = Modifier.fillMaxSize(), color = PlayerColors.Bg) {
                        LyrqPlayerApp()
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
private fun LyrqPlayerApp() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val queueState by AppContainer.queueManager.state.collectAsState()
    val activeStream by AppContainer.activeStream.collectAsState()
    val backdrop = rememberAppBackdrop()

    var activeTab by remember { mutableStateOf(MainTab.HOME) }
    val detailStack = remember { mutableStateListOf<DetailRoute>() }
    var showQueueSheet by remember { mutableStateOf(false) }
    var showNowPlaying by remember { mutableStateOf(false) }
    var showAddonsSheet by remember { mutableStateOf(false) }
    var showSettings by remember { mutableStateOf(false) }
    var actionTrack by remember { mutableStateOf<Track?>(null) }
    var playlistPickerTrack by remember { mutableStateOf<Track?>(null) }

    val likedKeys by AppContainer.library.likedKeys.collectAsState()
    val downloadedKeys by AppContainer.library.downloadedKeys.collectAsState()
    val dlProgress by AppContainer.downloadManager.progress.collectAsState()
    val history by AppContainer.library.history.collectAsState()

    var controller by remember { mutableStateOf<MediaController?>(null) }
    var isPlaying by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var positionMs by remember { mutableLongStateOf(queueState.lastPositionMs) }
    var durationMs by remember { mutableLongStateOf(queueState.currentTrack?.durationMs ?: 0L) }

    BackHandler(enabled = detailStack.isNotEmpty() || activeTab != MainTab.HOME) {
        if (detailStack.isNotEmpty()) {
            detailStack.removeAt(detailStack.lastIndex)
        } else {
            activeTab = MainTab.HOME
        }
    }

    DisposableEffect(context) {
        val token = SessionToken(context, ComponentName(context, PlayerService::class.java))
        val future: ListenableFuture<MediaController> = MediaController.Builder(context, token).buildAsync()
        var activeCtrl: MediaController? = null
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                activeCtrl?.let {
                    if (it.duration > 0L) durationMs = it.duration
                    positionMs = it.currentPosition.coerceAtLeast(0L)
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                errorMsg = error.message ?: "Playback error (${error.errorCodeName})"
            }
        }
        future.addListener(
            {
                runCatching { future.get() }.onSuccess { c ->
                    activeCtrl = c
                    c.addListener(listener)
                    isPlaying = c.isPlaying
                    if (c.duration > 0L) durationMs = c.duration
                    positionMs = c.currentPosition.coerceAtLeast(0L)
                    controller = c
                }.onFailure { e ->
                    errorMsg = "Service bind failed: ${e.message}"
                }
            },
            ContextCompat.getMainExecutor(context),
        )
        onDispose {
            activeCtrl?.removeListener(listener)
            MediaController.releaseFuture(future)
            controller = null
        }
    }

    LaunchedEffect(controller, isPlaying) {
        val c = controller ?: return@LaunchedEffect
        if (!isPlaying) {
            positionMs = c.currentPosition.coerceAtLeast(0L)
            return@LaunchedEffect
        }
        while (true) {
            withFrameNanos {
                positionMs = c.currentPosition.coerceAtLeast(0L)
                val dur = c.duration
                if (dur > 0L) durationMs = dur
            }
        }
    }

    val currentTrack = queueState.currentTrack
    LaunchedEffect(currentTrack?.stableKey) {
        errorMsg = null
        val d = currentTrack?.durationMs ?: 0L
        if (d > 0L) durationMs = d
    }

    val navBarBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val hasMiniPlayer = currentTrack != null
    val contentBottomPadding = navBarBottom + 86.dp + if (hasMiniPlayer) 68.dp else 0.dp

    val playTracks: (List<Track>, Int, Boolean) -> Unit = { tracks, index, shuffle ->
        errorMsg = null
        if (shuffle && !queueState.shuffleEnabled) {
            AppContainer.queueManager.toggleShuffle()
        } else if (!shuffle && queueState.shuffleEnabled) {
            AppContainer.queueManager.toggleShuffle()
        }
        PlayerService.instance?.playTracks(tracks, index)
    }

    val npEase = remember { CubicBezierEasing(0.32f, 0f, 0.22f, 1f) }
    val deckScale by animateFloatAsState(
        targetValue = if (showNowPlaying && currentTrack != null) 0.94f else 1f,
        animationSpec = spring(dampingRatio = 0.88f, stiffness = Spring.StiffnessMediumLow),
        label = "deck_scale",
    )
    val deckCorner by animateDpAsState(
        targetValue = if (showNowPlaying && currentTrack != null) 24.dp else 0.dp,
        animationSpec = spring(dampingRatio = 0.90f, stiffness = Spring.StiffnessMediumLow),
        label = "deck_corner",
    )

    Box(modifier = Modifier.fillMaxSize().background(PlayerColors.Bg)) {
        // Deck-of-cards background wrapper (gently scales back 1.0 -> 0.94 when Now Playing opens!)
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = deckScale
                    scaleY = deckScale
                    val c = deckCorner.toPx()
                    if (c > 0.5f) {
                        shape = RoundedCornerShape(c)
                        clip = true
                    }
                },
        ) {
        // Main Active Content (marked as backdrop source so bottom nav, headers, and mini-player blur live!)
        val topDetail = detailStack.lastOrNull()
        if (topDetail != null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .backdropSource(backdrop),
            ) {
                when (topDetail) {
                    is DetailRoute.AlbumPage -> AlbumDetailScreen(
                        seedAlbum = topDetail.album,
                        currentTrackKey = currentTrack?.stableKey,
                        bottomPadding = contentBottomPadding,
                        onBack = { detailStack.removeAt(detailStack.lastIndex) },
                        onPlayTracks = playTracks,
                        onTrackMore = { actionTrack = it },
                    )
                    is DetailRoute.ArtistPage -> ArtistDetailScreen(
                        seedArtist = topDetail.artist,
                        currentTrackKey = currentTrack?.stableKey,
                        bottomPadding = contentBottomPadding,
                        onBack = { detailStack.removeAt(detailStack.lastIndex) },
                        onPlayTracks = playTracks,
                        onOpenAlbum = { detailStack.add(DetailRoute.AlbumPage(it)) },
                        onTrackMore = { actionTrack = it },
                    )
                    is DetailRoute.PlaylistPage -> PlaylistDetailScreen(
                        seedPlaylist = topDetail.playlist,
                        currentTrackKey = currentTrack?.stableKey,
                        bottomPadding = contentBottomPadding,
                        onBack = { detailStack.removeAt(detailStack.lastIndex) },
                        onPlayTracks = playTracks,
                        onTrackMore = { actionTrack = it },
                    )
                    is DetailRoute.LocalPlaylistPage -> LocalPlaylistDetailScreen(
                        playlist = topDetail.playlist,
                        currentTrackKey = currentTrack?.stableKey,
                        bottomPadding = contentBottomPadding,
                        onBack = { detailStack.removeAt(detailStack.lastIndex) },
                        onPlayTracks = playTracks,
                        onTrackMore = { actionTrack = it },
                    )
                }
            }
        } else {
            when (activeTab) {
                MainTab.HOME -> HomeScreen(
                    backdrop = backdrop,
                    currentTrackKey = currentTrack?.stableKey,
                    recentTracks = history.take(6).ifEmpty { queueState.items.take(6) },
                    bottomPadding = contentBottomPadding,
                    onPlayTracks = { tracks, idx -> playTracks(tracks, idx, false) },
                    onOpenAlbum = { detailStack.add(DetailRoute.AlbumPage(it)) },
                    onOpenArtist = { detailStack.add(DetailRoute.ArtistPage(it)) },
                    onOpenPlaylist = { detailStack.add(DetailRoute.PlaylistPage(it)) },
                    onOpenSettings = { showSettings = true },
                    onTrackMore = { actionTrack = it },
                )
                MainTab.SEARCH -> SearchScreen(
                    backdrop = backdrop,
                    currentTrackKey = currentTrack?.stableKey,
                    bottomPadding = contentBottomPadding,
                    onPlayTracks = { tracks, idx -> playTracks(tracks, idx, false) },
                    onOpenAlbum = { detailStack.add(DetailRoute.AlbumPage(it)) },
                    onOpenArtist = { detailStack.add(DetailRoute.ArtistPage(it)) },
                    onOpenPlaylist = { detailStack.add(DetailRoute.PlaylistPage(it)) },
                    onTrackMore = { actionTrack = it },
                )
                MainTab.LIBRARY -> LibraryScreen(
                    backdrop = backdrop,
                    currentTrackKey = currentTrack?.stableKey,
                    bottomPadding = contentBottomPadding,
                    onPlayTracks = playTracks,
                    onOpenAlbum = { detailStack.add(DetailRoute.AlbumPage(it)) },
                    onOpenArtist = { detailStack.add(DetailRoute.ArtistPage(it)) },
                    onOpenLocalPlaylist = { detailStack.add(DetailRoute.LocalPlaylistPage(it)) },
                    onOpenAddons = { showSettings = true },
                    onTrackMore = { actionTrack = it },
                )
            }
        }
        } // end deck-of-cards background wrapper

        // SharedTransitionLayout wraps MiniPlayerPill <-> NowPlayingScreen for seamless
        // artwork expansion into static, Apple 3:4 live HLS, and Spotify 9:16 Canvas.
        SharedTransitionLayout(modifier = Modifier.fillMaxSize()) {
            Box(modifier = Modifier.fillMaxSize()) {
                // Floating BitChord Live-Glass Bottom Chrome (Mini-Player Capsule + Tab Pill + Search Orb)
                AnimatedVisibility(
                    visible = !showNowPlaying,
                    enter = fadeIn(tween(240, easing = npEase)),
                    exit = fadeOut(tween(180, easing = npEase)),
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = LayoutTokens.PageGutter - 4.dp)
                            .padding(bottom = navBarBottom + 10.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        errorMsg?.let { msg ->
                            Text(
                                text = msg,
                                style = MaterialTheme.typography.bodySmall,
                                color = PlayerColors.Error,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(PlayerColors.SurfaceGrouped.copy(alpha = 0.92f))
                                    .padding(horizontal = 14.dp, vertical = 8.dp),
                            )
                        }

                        currentTrack?.let { track ->
                            MiniPlayerPill(
                                track = track,
                                backdrop = backdrop,
                                isPlaying = isPlaying,
                                progressProvider = { if (durationMs > 0L) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f },
                                onTogglePlay = {
                                    val c = controller ?: return@MiniPlayerPill
                                    if (c.isPlaying) c.pause() else c.play()
                                },
                                onSkipNext = { controller?.seekToNext() },
                                onSkipPrev = { controller?.seekToPrevious() },
                                onExpand = { showNowPlaying = true },
                                sharedTransitionScope = this@SharedTransitionLayout,
                                animatedVisibilityScope = this@AnimatedVisibility,
                            )
                        }

                        AppleGlassNavPill(
                            activeTab = activeTab,
                            backdrop = backdrop,
                            onSelectTab = { tab ->
                                detailStack.clear()
                                activeTab = tab
                            },
                        )
                    }
                }

                // Full-bleed 3-mode Now Playing overlay (direct reactive positionMs -> 0 ms drift)
                AnimatedVisibility(
                    visible = showNowPlaying && currentTrack != null,
                    enter = fadeIn(tween(260, easing = npEase)),
                    exit = fadeOut(tween(240, easing = npEase)),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    currentTrack?.let { track ->
                        NowPlayingScreen(
                            track = track,
                            queueState = queueState,
                            activeStream = activeStream,
                            isPlaying = isPlaying,
                            durationMs = durationMs,
                            positionProvider = { positionMs },
                            onTogglePlay = {
                                val c = controller ?: return@NowPlayingScreen
                                if (c.isPlaying) c.pause() else c.play()
                            },
                            onNext = { controller?.seekToNext() },
                            onPrevious = { controller?.seekToPrevious() },
                            onSeekCommit = { target ->
                                controller?.seekTo(target)
                                positionMs = target
                            },
                            onPlayTracks = { tracks, idx -> playTracks(tracks, idx, false) },
                            onJumpToQueueIndex = { idx -> PlayerService.instance?.skipToQueueIndex(idx) },
                            onMoveQueueItem = { from, to -> PlayerService.instance?.moveQueueItem(from, to) },
                            onRemoveQueueItem = { idx -> PlayerService.instance?.removeQueueItem(idx) },
                            onClearQueue = { PlayerService.instance?.clearQueue() },
                            onToggleShuffle = { PlayerService.instance?.toggleShuffle() },
                            onCycleRepeat = { PlayerService.instance?.cycleRepeatMode() },
                            onSetAutoRadio = { enabled -> PlayerService.instance?.setAutoRadioEnabled(enabled) },
                            onMoreClick = { actionTrack = it },
                            onDismiss = { showNowPlaying = false },
                            outerSharedScope = this@SharedTransitionLayout,
                            outerVisibilityScope = this@AnimatedVisibility,
                        )
                    }
                }
            }
        }

        // Full-bleed Settings overlay
        AnimatedVisibility(
            visible = showSettings,
            enter = slideInVertically(tween(320, easing = npEase)) { it / 4 } + fadeIn(tween(220, easing = npEase)),
            exit = slideOutVertically(tween(260, easing = npEase)) { it / 4 } + fadeOut(tween(180, easing = npEase)),
            modifier = Modifier.fillMaxSize(),
        ) {
            SettingsScreen(
                onOpenAddons = { showAddonsSheet = true },
                onPlayLocalTracks = { tracks, idx -> playTracks(tracks, idx, false) },
                onClose = { showSettings = false },
            )
        }
    }

    if (showQueueSheet) {
        QueueSheet(
            queueState = queueState,
            activeStream = activeStream,
            onDismiss = { showQueueSheet = false },
            onJumpTo = { idx -> PlayerService.instance?.skipToQueueIndex(idx) },
            onMove = { from, to -> PlayerService.instance?.moveQueueItem(from, to) },
            onRemove = { idx -> PlayerService.instance?.removeQueueItem(idx) },
            onClear = { PlayerService.instance?.clearQueue() },
            onAutoRadioChanged = { enabled -> PlayerService.instance?.setAutoRadioEnabled(enabled) },
        )
    }

    if (showAddonsSheet) {
        AddonsSheet(onDismiss = { showAddonsSheet = false })
    }

    actionTrack?.let { track ->
        val isLiked = track.stableKey in likedKeys
        val isDownloaded = track.stableKey in downloadedKeys
        val isDownloading = track.stableKey in dlProgress
        TrackActionSheet(
            track = track,
            isLiked = isLiked,
            isDownloaded = isDownloaded,
            isDownloading = isDownloading,
            onDismiss = { actionTrack = null },
            onPlayNow = { PlayerService.instance?.playTracks(listOf(track), 0) },
            onPlayNext = { PlayerService.instance?.playNext(track) },
            onAddToQueue = { PlayerService.instance?.addToQueue(track) },
            onToggleLike = { AppContainer.library.toggleLike(track) },
            onAddToPlaylist = { playlistPickerTrack = track },
            onDownloadToggle = {
                if (isDownloaded) AppContainer.downloadManager.remove(track.stableKey)
                else AppContainer.downloadManager.download(track)
            },
            onStartRadio = {
                scope.launch {
                    val radio = AppContainer.sourceResolver.getRadio(track.id)
                    val list = (listOf(track) + radio).distinctBy { it.stableKey }
                    PlayerService.instance?.playTracks(list, 0)
                }
            },
            onGoToAlbum = { albumId ->
                detailStack.add(DetailRoute.AlbumPage(Album(id = albumId, title = track.album.ifBlank { "Album" }, artist = track.artist, artworkUrl = track.artworkUrl)))
            },
            onGoToArtist = { artistId ->
                detailStack.add(DetailRoute.ArtistPage(Artist(id = artistId, name = track.artist.ifBlank { "Artist" }, artworkUrl = track.artworkUrl)))
            },
        )
    }

    playlistPickerTrack?.let { track ->
        AddToPlaylistSheet(track = track, onDismiss = { playlistPickerTrack = null })
    }
}

/**
 * Unified single Apple Music floating live-glass bottom navigation pill (`am_home.png`).
 * Holds Home, Library, and Search together inside one capsule with crisp monochrome highlight.
 */
@Composable
private fun AppleGlassNavPill(
    activeTab: MainTab,
    backdrop: AppBackdrop,
    onSelectTab: (MainTab) -> Unit,
) {
    val blurOn = LocalLiveBlurEnabled.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(60.dp)
            .liveGlassPill(backdrop, CircleShape, blurEnabled = blurOn, tintAlpha = 0.44f, blurRadiusDp = 24f)
            .padding(5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MainTab.entries.forEach { tab ->
            val selected = tab == activeTab
            val interaction = remember { MutableInteractionSource() }
            Column(
                modifier = Modifier
                    .weight(1f)
                    .height(50.dp)
                    .pressScale(interaction, 0.94f)
                    .clip(CircleShape)
                    .background(if (selected) Color.White.copy(alpha = 0.14f) else Color.Transparent)
                    .clickable(interactionSource = interaction, indication = null) { onSelectTab(tab) },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Icon(
                    imageVector = if (selected) tab.activeIcon else tab.icon,
                    contentDescription = tab.label,
                    tint = if (selected) Color.White else PlayerColors.TextSecondary,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = tab.label,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (selected) Color.White else PlayerColors.TextSecondary,
                    maxLines = 1,
                )
            }
        }
    }
}
