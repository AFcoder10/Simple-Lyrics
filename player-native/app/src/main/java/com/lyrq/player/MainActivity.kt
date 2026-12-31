package com.lyrq.player

import android.content.ComponentName
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import com.lyrq.player.data.sources.AddonStore
import com.lyrq.player.playback.PlayerService
import com.lyrq.player.ui.AddonsSheet
import com.lyrq.player.ui.AlbumDetailScreen
import com.lyrq.player.ui.AppIcons
import com.lyrq.player.ui.ArtistDetailScreen
import com.lyrq.player.ui.HomeScreen
import com.lyrq.player.ui.LyrqPlayerTheme
import com.lyrq.player.ui.MiniPlayerPill
import com.lyrq.player.ui.PlayerColors
import com.lyrq.player.ui.PlaylistDetailScreen
import com.lyrq.player.ui.QueueSheet
import com.lyrq.player.ui.SearchScreen
import com.lyrq.player.ui.TrackActionSheet
import com.lyrq.player.ui.nowplaying.NowPlayingScreen
import kotlinx.coroutines.launch

private enum class MainTab(val label: String, val icon: ImageVector) {
    HOME("Home", AppIcons.Home),
    SEARCH("Search", AppIcons.Search),
    LIBRARY("Library", AppIcons.Library),
}

private sealed interface DetailRoute {
    data class AlbumPage(val album: Album) : DetailRoute
    data class ArtistPage(val artist: Artist) : DetailRoute
    data class PlaylistPage(val playlist: Playlist) : DetailRoute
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
            LyrqPlayerTheme {
                Surface(modifier = Modifier.fillMaxSize(), color = PlayerColors.Bg) {
                    LyrqPlayerApp()
                }
            }
        }
    }
}

@Composable
private fun LyrqPlayerApp() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val addons by AddonStore.addons.collectAsState()
    val queueState by AppContainer.queueManager.state.collectAsState()
    val activeStream by AppContainer.activeStream.collectAsState()

    var activeTab by remember { mutableStateOf(MainTab.HOME) }
    val detailStack = remember { mutableStateListOf<DetailRoute>() }
    var showQueueSheet by remember { mutableStateOf(false) }
    var showNowPlaying by remember { mutableStateOf(false) }
    var showAddonsSheet by remember { mutableStateOf(false) }
    var actionTrack by remember { mutableStateOf<Track?>(null) }

    var controller by remember { mutableStateOf<MediaController?>(null) }
    var isPlaying by remember { mutableStateOf(false) }
    var buffering by remember { mutableStateOf(false) }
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
                buffering = playbackState == Player.STATE_BUFFERING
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
                    buffering = c.playbackState == Player.STATE_BUFFERING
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

    val progress = if (durationMs > 0L) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f
    val navBarBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val hasMiniPlayer = currentTrack != null
    val contentBottomPadding = navBarBottom + 66.dp + if (hasMiniPlayer) 72.dp else 0.dp

    val playTracks: (List<Track>, Int, Boolean) -> Unit = { tracks, index, shuffle ->
        errorMsg = null
        if (shuffle && !queueState.shuffleEnabled) {
            AppContainer.queueManager.toggleShuffle()
        } else if (!shuffle && queueState.shuffleEnabled) {
            AppContainer.queueManager.toggleShuffle()
        }
        PlayerService.instance?.playTracks(tracks, index)
    }

    Box(modifier = Modifier.fillMaxSize().background(PlayerColors.Bg)) {
        // Active Screen / Detail Route
        Box(modifier = Modifier.fillMaxSize().statusBarsPadding()) {
            val topDetail = detailStack.lastOrNull()
            if (topDetail != null) {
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
                }
            } else {
                when (activeTab) {
                    MainTab.HOME -> HomeScreen(
                        currentTrackKey = currentTrack?.stableKey,
                        recentTracks = queueState.items.take(6),
                        addonsCount = addons.count { it.enabled },
                        bottomPadding = contentBottomPadding,
                        onPlayTracks = { tracks, idx -> playTracks(tracks, idx, false) },
                        onOpenAlbum = { detailStack.add(DetailRoute.AlbumPage(it)) },
                        onOpenArtist = { detailStack.add(DetailRoute.ArtistPage(it)) },
                        onOpenPlaylist = { detailStack.add(DetailRoute.PlaylistPage(it)) },
                        onOpenAddons = { showAddonsSheet = true },
                        onTrackMore = { actionTrack = it },
                    )
                    MainTab.SEARCH -> SearchScreen(
                        currentTrackKey = currentTrack?.stableKey,
                        bottomPadding = contentBottomPadding,
                        onPlayTracks = { tracks, idx -> playTracks(tracks, idx, false) },
                        onOpenAlbum = { detailStack.add(DetailRoute.AlbumPage(it)) },
                        onOpenArtist = { detailStack.add(DetailRoute.ArtistPage(it)) },
                        onOpenPlaylist = { detailStack.add(DetailRoute.PlaylistPage(it)) },
                        onTrackMore = { actionTrack = it },
                    )
                    MainTab.LIBRARY -> LibraryPlaceholderScreen(
                        queueCount = queueState.items.size,
                        addonsCount = addons.size,
                        bottomPadding = contentBottomPadding,
                        onOpenQueue = { showQueueSheet = true },
                        onOpenAddons = { showAddonsSheet = true },
                    )
                }
            }
        }

        // Bottom Floating Chrome: Error toast + Mini-Player Pill + Bottom Navigation Bar
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .background(
                    androidx.compose.ui.graphics.Brush.verticalGradient(
                        colors = listOf(Color.Transparent, PlayerColors.Bg.copy(alpha = 0.92f), PlayerColors.Bg),
                    ),
                )
                .padding(bottom = navBarBottom),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            errorMsg?.let { msg ->
                Text(
                    text = msg,
                    style = MaterialTheme.typography.bodySmall,
                    color = PlayerColors.Error,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(PlayerColors.SurfaceElevated)
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                )
            }

            currentTrack?.let { track ->
                MiniPlayerPill(
                    track = track,
                    stream = activeStream,
                    isPlaying = isPlaying,
                    progress = progress,
                    onTogglePlay = {
                        val c = controller ?: return@MiniPlayerPill
                        if (c.isPlaying) c.pause() else c.play()
                    },
                    onSkipNext = { controller?.seekToNext() },
                    onSkipPrev = { controller?.seekToPrevious() },
                    onOpenQueue = { showQueueSheet = true },
                    onExpand = { showNowPlaying = true },
                )
            }

            BottomNavBar(
                activeTab = activeTab,
                onSelectTab = { tab ->
                    detailStack.clear()
                    activeTab = tab
                },
            )
        }
        // Full-bleed Now Playing overlay (no peeking headers, 0 ms drift direct ExoPlayer clock!)
        val npEase = remember { CubicBezierEasing(0.32f, 0f, 0.22f, 1f) }
        AnimatedVisibility(
            visible = showNowPlaying && currentTrack != null,
            enter = slideInVertically(tween(380, easing = npEase)) { it / 2 } + fadeIn(tween(260, easing = npEase)),
            exit = slideOutVertically(tween(320, easing = npEase)) { it / 2 } + fadeOut(tween(220, easing = npEase)),
            modifier = Modifier.fillMaxSize(),
        ) {
            currentTrack?.let { track ->
                NowPlayingScreen(
                    track = track,
                    queueState = queueState,
                    activeStream = activeStream,
                    isPlaying = isPlaying,
                    durationMs = durationMs,
                    positionProvider = { controller?.currentPosition?.coerceAtLeast(0L) ?: positionMs },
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
                    onJumpToQueueIndex = { idx -> PlayerService.instance?.skipToQueueIndex(idx) },
                    onToggleShuffle = { PlayerService.instance?.toggleShuffle() },
                    onCycleRepeat = { PlayerService.instance?.cycleRepeatMode() },
                    onOpenQueue = { showQueueSheet = true },
                    onDismiss = { showNowPlaying = false },
                )
            }
        }
    }

    // Bottom Sheets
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
        TrackActionSheet(
            track = track,
            onDismiss = { actionTrack = null },
            onPlayNow = { PlayerService.instance?.playTracks(listOf(track), 0) },
            onPlayNext = { PlayerService.instance?.playNext(track) },
            onAddToQueue = { PlayerService.instance?.addToQueue(track) },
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
}

@Composable
private fun BottomNavBar(
    activeTab: MainTab,
    onSelectTab: (MainTab) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(62.dp)
            .padding(horizontal = 24.dp),
        horizontalArrangement = Arrangement.SpaceAround,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        MainTab.entries.forEach { tab ->
            val selected = tab == activeTab
            Column(
                modifier = Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .clickable { onSelectTab(tab) }
                    .padding(horizontal = 18.dp, vertical = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Icon(
                    imageVector = tab.icon,
                    contentDescription = tab.label,
                    tint = if (selected) PlayerColors.Accent else PlayerColors.TextMuted,
                    modifier = Modifier.size(22.dp),
                )
                Text(
                    text = tab.label,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (selected) Color.White else PlayerColors.TextMuted,
                )
            }
        }
    }
}

@Composable
private fun LibraryPlaceholderScreen(
    queueCount: Int,
    addonsCount: Int,
    bottomPadding: androidx.compose.ui.unit.Dp,
    onOpenQueue: () -> Unit,
    onOpenAddons: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 20.dp, vertical = 12.dp)
            .padding(bottom = bottomPadding),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("Library", style = MaterialTheme.typography.headlineLarge, color = PlayerColors.TextPrimary)
        Text(
            "Liked songs, custom playlists, history, and offline downloads land in Phase 5 (Room DB).",
            style = MaterialTheme.typography.bodyMedium,
            color = PlayerColors.TextMuted,
        )
        Spacer(Modifier.height(6.dp))
        LibraryShortcutRow("Current Queue", "$queueCount track${if (queueCount == 1) "" else "s"} queued", AppIcons.Queue, onOpenQueue)
        LibraryShortcutRow("Sources & Addons", "$addonsCount configured", AppIcons.Settings, onOpenAddons)
    }
}

@Composable
private fun LibraryShortcutRow(
    title: String,
    subtitle: String,
    icon: ImageVector,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(PlayerColors.SurfaceElevated)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Icon(icon, contentDescription = null, tint = PlayerColors.Accent, modifier = Modifier.size(22.dp))
        Column {
            Text(title, style = MaterialTheme.typography.titleMedium, color = Color.White)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = PlayerColors.TextMuted)
        }
    }
}
