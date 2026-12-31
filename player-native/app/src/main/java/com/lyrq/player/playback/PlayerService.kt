package com.lyrq.player.playback

import android.app.PendingIntent
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.HttpDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.lyrq.player.MainActivity
import com.lyrq.player.core.AppContainer
import com.lyrq.player.core.Track
import com.lyrq.player.data.sources.LocalAudioScanner
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import java.io.IOException

/**
 * Background playback service owning the single authoritative ExoPlayer instance.
 * - Uses ResolvingDataSource so stream URLs are resolved lazily right before buffering
 *   (true gapless pre-buffering + automatic refresh of expired InnerTube URLs).
 * - Mirrors QueueManager's exact order 1:1 into ExoPlayer (ExoPlayer shuffle stays off).
 * - Reading ExoPlayer.currentPosition directly eliminates external MediaSession drift.
 */
class PlayerService : MediaSessionService() {
    private var mediaSession: MediaSession? = null
    private var exoPlayer: ExoPlayer? = null
    private val mainHandler = Handler(Looper.getMainLooper())
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    @Volatile
    private var isFetchingRadio = false
    private val retriedKeys = HashSet<String>()
    private var suppressQueueListener = false
    private var sleepTimerJob: Job? = null

    private val _skipSilenceEnabled = MutableStateFlow(false)
    val skipSilenceEnabled: StateFlow<Boolean> = _skipSilenceEnabled.asStateFlow()

    private val _sleepRemainingMs = MutableStateFlow(0L)
    val sleepRemainingMs: StateFlow<Long> = _sleepRemainingMs.asStateFlow()

    @OptIn(UnstableApi::class)
    override fun onCreate() {
        super.onCreate()
        AppContainer.init(this)

        val httpFactory = DefaultHttpDataSource.Factory()
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(10_000)
            .setReadTimeoutMs(15_000)

        val baseFactory = DefaultDataSource.Factory(this, httpFactory)

        val resolvingFactory = ResolvingDataSource.Factory(baseFactory) { dataSpec ->
            val uri = dataSpec.uri
            if (uri.scheme != PLACEHOLDER_SCHEME) return@Factory dataSpec
            val key = uri.getQueryParameter("key")
                ?: throw IOException("Missing track key in $uri")
            val track = AppContainer.queueManager.findTrack(key)
                ?: throw IOException("Track not in queue: $key")

            // Play device-local MediaStore files directly via content:// URI.
            if (track.sourceId == LocalAudioScanner.LOCAL_SOURCE_ID && !track.streamUrl.isNullOrBlank()) {
                return@Factory dataSpec.buildUpon().setUri(Uri.parse(track.streamUrl)).build()
            }

            // Play downloaded files instantly offline with zero network usage.
            AppContainer.downloadManager.getLocalFile(key)?.let { localFile ->
                if (AppContainer.queueManager.state.value.currentTrack?.stableKey == key) {
                    AppContainer.setActiveStreamFor(key)
                }
                return@Factory dataSpec.buildUpon().setUri(Uri.fromFile(localFile)).build()
            }

            val stream = runBlocking(Dispatchers.IO) {
                AppContainer.resolveStreamCached(track)
            } ?: throw IOException("No playable stream for \"${track.title}\"")

            if (AppContainer.queueManager.state.value.currentTrack?.stableKey == key) {
                AppContainer.setActiveStreamFor(key)
            }
            val builder = dataSpec.buildUpon().setUri(Uri.parse(stream.url))
            if (stream.headers.isNotEmpty()) {
                builder.setHttpRequestHeaders(stream.headers)
            }
            builder.build()
        }

        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(
                /* minBufferMs = */ 30_000,
                /* maxBufferMs = */ 60_000,
                /* bufferForPlaybackMs = */ 1_500,
                /* bufferForPlaybackAfterRebufferMs = */ 3_000,
            )
            .build()

        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()

        val player = ExoPlayer.Builder(this)
            .setMediaSourceFactory(DefaultMediaSourceFactory(resolvingFactory))
            .setLoadControl(loadControl)
            .setAudioAttributes(audioAttributes, /* handleAudioFocus = */ true)
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()

        player.addListener(playerListener)
        exoPlayer = player

        // Restore persisted queue & timestamp without auto-playing.
        val saved = AppContainer.queueManager.state.value
        player.repeatMode = saved.repeatMode.toPlayerRepeatMode()
        if (saved.items.isNotEmpty() && saved.currentIndex in saved.items.indices) {
            suppressQueueListener = true
            player.setMediaItems(
                saved.items.map(::toMediaItem),
                saved.currentIndex,
                saved.lastPositionMs,
            )
            player.prepare()
            suppressQueueListener = false
            AppContainer.setActiveStreamFor(saved.currentTrack?.stableKey)
        }

        val sessionPlayer = object : ForwardingPlayer(player) {
            override fun seekToPrevious() {
                handlePrevious()
            }

            override fun seekToPreviousMediaItem() {
                handlePrevious()
            }

            override fun seekToNext() {
                handleNext()
            }

            override fun seekToNextMediaItem() {
                handleNext()
            }
        }

        val launchIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val sessionActivity = PendingIntent.getActivity(
            this,
            0,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        mediaSession = MediaSession.Builder(this, sessionPlayer)
            .setSessionActivity(sessionActivity)
            .build()

        instance = this
    }

    private val playerListener = object : Player.Listener {
        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            if (suppressQueueListener) return
            val player = exoPlayer ?: return
            val idx = player.currentMediaItemIndex
            val pos = player.currentPosition.coerceAtLeast(0L)
            AppContainer.queueManager.onTrackChanged(idx, pos)
            val key = mediaItem?.mediaId
            if (key != null) {
                retriedKeys.remove(key)
                AppContainer.setActiveStreamFor(key)
                AppContainer.queueManager.findTrack(key)?.let { AppContainer.library.recordPlay(it) }
            }
            maybeFetchRadio()
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            if (!isPlaying) {
                persistCurrentPosition()
            }
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            if (playbackState == Player.STATE_READY) {
                AppContainer.queueManager.state.value.currentTrack?.stableKey?.let { key ->
                    retriedKeys.remove(key)
                    AppContainer.setActiveStreamFor(key)
                }
            } else if (playbackState == Player.STATE_ENDED) {
                persistCurrentPosition()
            }
        }

        override fun onPlayerError(error: PlaybackException) {
            val player = exoPlayer ?: return
            val track = AppContainer.queueManager.state.value.currentTrack ?: return
            val httpCause = generateSequence<Throwable>(error) { it.cause }
                .filterIsInstance<HttpDataSource.InvalidResponseCodeException>()
                .firstOrNull()
            // Expired InnerTube/CDN URL (403/410): evict cache and retry once seamlessly.
            if (httpCause != null && httpCause.responseCode in listOf(403, 410) && retriedKeys.add(track.stableKey)) {
                val resumePos = player.currentPosition.coerceAtLeast(0L)
                AppContainer.evictCachedStream(track.stableKey)
                serviceScope.launch {
                    val fresh = AppContainer.resolveStreamCached(track, forceRefresh = true)
                    if (fresh != null && exoPlayer === player) {
                        AppContainer.setActiveStreamFor(track.stableKey)
                        player.seekTo(player.currentMediaItemIndex, resumePos)
                        player.prepare()
                        player.play()
                    }
                }
            }
        }
    }

    fun playTracks(tracks: List<Track>, startIndex: Int = 0) {
        runOnMain {
            val player = exoPlayer ?: return@runOnMain
            val state = AppContainer.queueManager.playTracks(tracks, startIndex)
            if (state.isEmpty) {
                player.clearMediaItems()
                AppContainer.setActiveStreamFor(null)
                return@runOnMain
            }
            suppressQueueListener = true
            player.setMediaItems(state.items.map(::toMediaItem), state.currentIndex, 0L)
            player.repeatMode = state.repeatMode.toPlayerRepeatMode()
            player.prepare()
            player.play()
            suppressQueueListener = false
            state.currentTrack?.let {
                AppContainer.setActiveStreamFor(it.stableKey)
                AppContainer.library.recordPlay(it)
            }
            maybeFetchRadio()
        }
    }

    fun playNext(track: Track) {
        runOnMain {
            val player = exoPlayer ?: return@runOnMain
            val wasEmpty = AppContainer.queueManager.state.value.isEmpty
            val state = AppContainer.queueManager.playNext(track)
            if (wasEmpty) {
                suppressQueueListener = true
                player.setMediaItems(state.items.map(::toMediaItem), 0, 0L)
                player.prepare()
                player.play()
                suppressQueueListener = false
                AppContainer.setActiveStreamFor(track.stableKey)
            } else {
                val insertAt = (state.currentIndex + 1).coerceIn(0, player.mediaItemCount)
                player.addMediaItem(insertAt, toMediaItem(track))
            }
        }
    }

    fun addToQueue(track: Track) {
        runOnMain {
            val player = exoPlayer ?: return@runOnMain
            val wasEmpty = AppContainer.queueManager.state.value.isEmpty
            val state = AppContainer.queueManager.addToQueue(track)
            if (wasEmpty) {
                suppressQueueListener = true
                player.setMediaItems(state.items.map(::toMediaItem), 0, 0L)
                player.prepare()
                player.play()
                suppressQueueListener = false
                AppContainer.setActiveStreamFor(track.stableKey)
            } else {
                player.addMediaItem(toMediaItem(track))
            }
        }
    }

    fun skipToQueueIndex(index: Int) {
        runOnMain {
            val player = exoPlayer ?: return@runOnMain
            val state = AppContainer.queueManager.state.value
            if (index !in state.items.indices || index >= player.mediaItemCount) return@runOnMain
            player.seekTo(index, 0L)
            player.prepare()
            player.play()
            AppContainer.queueManager.onTrackChanged(index, 0L)
            AppContainer.setActiveStreamFor(state.items[index].stableKey)
            maybeFetchRadio()
        }
    }

    fun moveQueueItem(fromIndex: Int, toIndex: Int) {
        runOnMain {
            val player = exoPlayer ?: return@runOnMain
            val prev = AppContainer.queueManager.state.value
            if (fromIndex !in prev.items.indices || toIndex !in prev.items.indices || fromIndex == toIndex) return@runOnMain
            AppContainer.queueManager.move(fromIndex, toIndex)
            suppressQueueListener = true
            player.moveMediaItem(fromIndex, toIndex)
            suppressQueueListener = false
        }
    }

    fun removeQueueItem(index: Int) {
        runOnMain {
            val player = exoPlayer ?: return@runOnMain
            val prev = AppContainer.queueManager.state.value
            if (index !in prev.items.indices) return@runOnMain
            val next = AppContainer.queueManager.remove(index)
            suppressQueueListener = true
            player.removeMediaItem(index)
            suppressQueueListener = false
            AppContainer.setActiveStreamFor(next.currentTrack?.stableKey)
        }
    }

    fun clearQueue() {
        runOnMain {
            val player = exoPlayer ?: return@runOnMain
            AppContainer.queueManager.clear()
            suppressQueueListener = true
            player.clearMediaItems()
            suppressQueueListener = false
            AppContainer.setActiveStreamFor(null)
        }
    }

    fun toggleShuffle() {
        runOnMain {
            val player = exoPlayer ?: return@runOnMain
            val state = AppContainer.queueManager.toggleShuffle()
            if (state.isEmpty) return@runOnMain
            // Splice items before/after the active track so audio never hiccups on shuffle toggle.
            val oldCur = player.currentMediaItemIndex
            val newCur = state.currentIndex
            suppressQueueListener = true
            if (oldCur in 0 until player.mediaItemCount && newCur in state.items.indices) {
                if (oldCur + 1 < player.mediaItemCount) {
                    player.removeMediaItems(oldCur + 1, player.mediaItemCount)
                }
                if (oldCur > 0) {
                    player.removeMediaItems(0, oldCur)
                }
                if (newCur > 0) {
                    player.addMediaItems(0, state.items.subList(0, newCur).map(::toMediaItem))
                }
                if (newCur + 1 < state.items.size) {
                    player.addMediaItems(state.items.subList(newCur + 1, state.items.size).map(::toMediaItem))
                }
            } else {
                val curPos = player.currentPosition.coerceAtLeast(0L)
                val wasPlaying = player.playWhenReady
                player.setMediaItems(state.items.map(::toMediaItem), newCur, curPos)
                player.prepare()
                player.playWhenReady = wasPlaying
            }
            suppressQueueListener = false
        }
    }

    fun cycleRepeatMode() {
        runOnMain {
            val player = exoPlayer ?: return@runOnMain
            val state = AppContainer.queueManager.cycleRepeatMode()
            player.repeatMode = state.repeatMode.toPlayerRepeatMode()
        }
    }

    fun setAutoRadioEnabled(enabled: Boolean) {
        AppContainer.queueManager.setAutoRadioEnabled(enabled)
        if (enabled) maybeFetchRadio()
    }

    @OptIn(UnstableApi::class)
    fun setSkipSilenceEnabled(enabled: Boolean) {
        runOnMain {
            _skipSilenceEnabled.value = enabled
            exoPlayer?.skipSilenceEnabled = enabled
        }
    }

    fun startSleepTimer(minutes: Int) {
        sleepTimerJob?.cancel()
        if (minutes <= 0) {
            _sleepRemainingMs.value = 0L
            return
        }
        val endAt = System.currentTimeMillis() + minutes * 60_000L
        _sleepRemainingMs.value = minutes * 60_000L
        sleepTimerJob = serviceScope.launch {
            while (true) {
                val left = (endAt - System.currentTimeMillis()).coerceAtLeast(0L)
                _sleepRemainingMs.value = left
                if (left <= 0L) {
                    exoPlayer?.pause()
                    break
                }
                delay(1_000L)
            }
        }
    }

    fun cancelSleepTimer() {
        sleepTimerJob?.cancel()
        sleepTimerJob = null
        _sleepRemainingMs.value = 0L
    }

    fun audioSessionId(): Int = exoPlayer?.audioSessionId ?: C.AUDIO_SESSION_ID_UNSET

    private fun handlePrevious() {
        val player = exoPlayer ?: return
        when (val action = AppContainer.queueManager.previousAction(player.currentPosition.coerceAtLeast(0L))) {
            PreviousAction.RestartCurrent -> player.seekTo(0L)
            is PreviousAction.GoTo -> {
                if (action.index in 0 until player.mediaItemCount) {
                    player.seekTo(action.index, 0L)
                    AppContainer.queueManager.onTrackChanged(action.index, 0L)
                }
            }
            PreviousAction.None -> Unit
        }
    }

    private fun handleNext() {
        val player = exoPlayer ?: return
        val nextIdx = AppContainer.queueManager.nextIndex(auto = false) ?: return
        if (nextIdx in 0 until player.mediaItemCount) {
            player.seekTo(nextIdx, 0L)
            AppContainer.queueManager.onTrackChanged(nextIdx, 0L)
        }
    }

    private fun maybeFetchRadio() {
        val state = AppContainer.queueManager.state.value
        if (!state.autoRadioEnabled || state.repeatMode != RepeatMode.OFF || !state.isNearEnd || isFetchingRadio) {
            return
        }
        val seed = state.items.lastOrNull() ?: return
        if (seed.sourceId != Track.INNERTUBE_SOURCE_ID) return
        isFetchingRadio = true
        serviceScope.launch {
            try {
                val radio = AppContainer.sourceResolver.getRadio(seed.id)
                val added = AppContainer.queueManager.appendRadioTracks(radio)
                if (added.isNotEmpty()) {
                    exoPlayer?.addMediaItems(added.map(::toMediaItem))
                }
            } finally {
                isFetchingRadio = false
            }
        }
    }

    private fun persistCurrentPosition() {
        val player = exoPlayer ?: return
        if (player.mediaItemCount == 0) return
        AppContainer.queueManager.updatePosition(player.currentPosition.coerceAtLeast(0L))
    }

    private fun runOnMain(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) block() else mainHandler.post(block)
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? =
        mediaSession

    override fun onTaskRemoved(rootIntent: Intent?) {
        persistCurrentPosition()
        val player = exoPlayer
        if (player == null || !player.playWhenReady || player.mediaItemCount == 0) {
            stopSelf()
        }
    }

    override fun onDestroy() {
        if (instance === this) instance = null
        persistCurrentPosition()
        serviceScope.cancel()
        exoPlayer?.removeListener(playerListener)
        mediaSession?.run {
            player.release()
            release()
        }
        mediaSession = null
        exoPlayer = null
        super.onDestroy()
    }

    companion object {
        private const val PLACEHOLDER_SCHEME = "lyrq"

        @Volatile
        var instance: PlayerService? = null
            private set

        private fun placeholderUri(track: Track): Uri = Uri.Builder()
            .scheme(PLACEHOLDER_SCHEME)
            .authority("track")
            .appendQueryParameter("key", track.stableKey)
            .build()

        private fun toMediaItem(track: Track): MediaItem = MediaItem.Builder()
            .setMediaId(track.stableKey)
            .setUri(placeholderUri(track))
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(track.title)
                    .setArtist(track.artist)
                    .setAlbumTitle(track.album)
                    .setArtworkUri(track.artworkUrl?.let(Uri::parse))
                    .build(),
            )
            .build()

        private fun RepeatMode.toPlayerRepeatMode(): Int = when (this) {
            RepeatMode.OFF -> Player.REPEAT_MODE_OFF
            RepeatMode.ALL -> Player.REPEAT_MODE_ALL
            RepeatMode.ONE -> Player.REPEAT_MODE_ONE
        }
    }
}
