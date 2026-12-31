package com.lyrq.player.ui.nowplaying

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Matrix
import android.view.TextureView
import android.view.View
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/**
 * Shared singleton ExoPlayer for the full-screen tall animated artwork so it
 * can stay preloaded & paused in the background for instant open.
 */
object AnimatedArtworkPreloader {
    private var player: ExoPlayer? = null
    private var loadedUrl: String? = null

    fun isLoaded(url: String): Boolean = loadedUrl == url && player?.playbackState == Player.STATE_READY

    fun ensurePlayer(context: Context): ExoPlayer {
        return player ?: ExoPlayer.Builder(context.applicationContext).build().apply {
            repeatMode = Player.REPEAT_MODE_ALL
            volume = 0f
            playWhenReady = false
            player = this
        }
    }

    fun preload(context: Context, url: String?) {
        if (url.isNullOrBlank()) {
            loadedUrl = null
            player?.pause()
            player?.clearMediaItems()
            return
        }
        val exo = ensurePlayer(context)
        if (loadedUrl == url) return
        loadedUrl = url
        exo.setMediaItem(MediaItem.fromUri(url))
        exo.playWhenReady = false
        exo.prepare()
    }

    fun release() {
        player?.release()
        player = null
        loadedUrl = null
    }
}

/**
 * Dedicated lightweight ExoPlayer for the compact square artwork in NowPlayingHeader.
 */
@Composable
fun SquareAnimatedArtworkPlayer(
    url: String,
    isPlaying: Boolean,
    placeholder: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val player = remember(context) {
        ExoPlayer.Builder(context.applicationContext).build().apply {
            repeatMode = Player.REPEAT_MODE_ALL
            volume = 0f
            playWhenReady = false
        }
    }
    var firstFrameReady by remember(url) { mutableStateOf(false) }
    var sqTextureRef by remember { mutableStateOf<TextureView?>(null) }
    val currentIsPlaying by rememberUpdatedState(isPlaying)
    val lifecycleOwner = LocalLifecycleOwner.current

    LaunchedEffect(player, url) {
        firstFrameReady = false
        player.setMediaItem(MediaItem.fromUri(url))
        player.prepare()
    }

    LaunchedEffect(player, isPlaying, url) {
        player.playWhenReady = isPlaying
        if (isPlaying) player.play() else player.pause()
    }

    DisposableEffect(lifecycleOwner, player, url) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> player.pause()
                Lifecycle.Event.ON_RESUME -> {
                    sqTextureRef?.let { player.setVideoTextureView(it) }
                    if (currentIsPlaying) {
                        if (player.playbackState == Player.STATE_IDLE) player.prepare()
                        player.playWhenReady = true
                        player.play()
                    }
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onRenderedFirstFrame() {
                firstFrameReady = true
            }

            override fun onVideoSizeChanged(videoSize: VideoSize) {
                if (videoSize.width > 0 && videoSize.height > 0 && player.playbackState == Player.STATE_READY) {
                    firstFrameReady = true
                }
            }
        }
        player.addListener(listener)
        onDispose {
            player.removeListener(listener)
            player.release()
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        AndroidView(
            factory = { ctx ->
                TextureView(ctx).apply {
                    isClickable = false
                    isFocusable = false
                    isFocusableInTouchMode = false
                    sqTextureRef = this
                    player.setVideoTextureView(this)
                }
            },
            update = { tv ->
                sqTextureRef = tv
                player.setVideoTextureView(tv)
            },
            onRelease = { tv ->
                if (sqTextureRef === tv) sqTextureRef = null
                player.clearVideoTextureView(tv)
            },
            modifier = Modifier.fillMaxSize(),
        )

        AnimatedVisibility(
            visible = !firstFrameReady,
            enter = fadeIn(tween(220)),
            exit = fadeOut(tween(500)),
        ) {
            placeholder()
        }
    }
}

private fun applyCenterCropMatrix(tv: TextureView, videoW: Int, videoH: Int) {
    val viewW = tv.width
    val viewH = tv.height
    if (viewW <= 0 || viewH <= 0 || videoW <= 0 || videoH <= 0) return
    val viewRatio = viewW.toFloat() / viewH.toFloat()
    val videoRatio = videoW.toFloat() / videoH.toFloat()
    val scaleX = if (videoRatio > viewRatio) videoRatio / viewRatio else 1f
    val scaleY = if (viewRatio > videoRatio) viewRatio / videoRatio else 1f
    val matrix = Matrix().apply {
        setScale(scaleX, scaleY, viewW / 2f, viewH / 2f)
    }
    tv.setTransform(matrix)
}

@Composable
fun AnimatedArtworkPlayer(
    url: String,
    isPlaying: Boolean,
    placeholder: @Composable () -> Unit,
    onReflectionFrame: ((Bitmap?) -> Unit)? = null,
    centerCrop: Boolean = false,
    onPlaybackError: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val player = remember(context) { AnimatedArtworkPreloader.ensurePlayer(context) }
    var firstFrameReady by remember(url) { mutableStateOf(false) }
    var textureViewRef by remember { mutableStateOf<TextureView?>(null) }
    var videoWidth by remember(url) { mutableStateOf(player.videoSize.width) }
    var videoHeight by remember(url) { mutableStateOf(player.videoSize.height) }
    val currentOnPlaybackError by rememberUpdatedState(onPlaybackError)
    val currentCenterCrop by rememberUpdatedState(centerCrop)
    val currentIsPlaying by rememberUpdatedState(isPlaying)
    val lifecycleOwner = LocalLifecycleOwner.current

    LaunchedEffect(url) {
        AnimatedArtworkPreloader.preload(context, url)
    }

    LaunchedEffect(player, isPlaying, url) {
        player.playWhenReady = isPlaying
        if (isPlaying) player.play() else player.pause()
    }

    // Resume Canvas / Apple live artwork automatically when returning from background
    // (LaunchedEffect keys don't change on ON_RESUME, and TextureView surfaces rebind).
    DisposableEffect(lifecycleOwner, player, url) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> {
                    player.pause()
                }
                Lifecycle.Event.ON_RESUME -> {
                    if (player.mediaItemCount == 0) {
                        AnimatedArtworkPreloader.preload(context, url)
                    }
                    textureViewRef?.let { tv ->
                        player.clearVideoTextureView(tv)
                        player.setVideoTextureView(tv)
                        if (currentCenterCrop) {
                            applyCenterCropMatrix(tv, videoWidth, videoHeight)
                        } else {
                            tv.setTransform(null)
                        }
                    }
                    if (currentIsPlaying) {
                        if (player.playbackState == Player.STATE_IDLE) {
                            player.prepare()
                        }
                        player.playWhenReady = true
                        player.play()
                    }
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // Sample reflection at ~10 fps (instead of 60 fps) to avoid stalling the GPU with
    // per-frame TextureView.getBitmap() readbacks while keeping the heavily blurred ambient
    // glow visually indistinguishable.
    val currentOnReflectionFrame by rememberUpdatedState(onReflectionFrame)
    LaunchedEffect(textureViewRef, firstFrameReady, isPlaying) {
        val tv = textureViewRef ?: return@LaunchedEffect
        if (!firstFrameReady || currentOnReflectionFrame == null) return@LaunchedEffect
        var capturedOnce = false
        while (true) {
            var rawFrame: Bitmap? = null
            withFrameNanos {
                if (tv.isAvailable) {
                    rawFrame = runCatching { tv.getBitmap(24, 34) }.getOrNull()
                }
            }
            if (rawFrame != null) {
                val frame = rawFrame!!
                val blurred = withContext(Dispatchers.Default) {
                    val out = blurBitmapFast(
                        source = frame,
                        targetW = 24,
                        targetH = 24,
                        radius = 4,
                        passes = 2,
                        cropTopFraction = 0.28f,
                    )
                    if (out != null && out !== frame) frame.recycle()
                    out ?: frame
                }
                currentOnReflectionFrame?.invoke(blurred)
                capturedOnce = true
            }
            if (!isPlaying && capturedOnce) break
            delay(if (rawFrame != null) 100L else 32L)
        }
    }

    LaunchedEffect(textureViewRef, videoWidth, videoHeight, centerCrop) {
        val tv = textureViewRef ?: return@LaunchedEffect
        if (centerCrop) {
            applyCenterCropMatrix(tv, videoWidth, videoHeight)
        } else {
            tv.setTransform(null)
        }
    }

    DisposableEffect(player, url) {
        val listener = object : Player.Listener {
            override fun onRenderedFirstFrame() {
                firstFrameReady = true
            }

            override fun onVideoSizeChanged(videoSize: VideoSize) {
                if (videoSize.width > 0 && videoSize.height > 0) {
                    videoWidth = videoSize.width
                    videoHeight = videoSize.height
                    if (player.playbackState == Player.STATE_READY) {
                        firstFrameReady = true
                    }
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                currentOnPlaybackError?.invoke()
            }
        }
        player.addListener(listener)
        if (AnimatedArtworkPreloader.isLoaded(url)) {
            firstFrameReady = true
        }
        onDispose {
            player.removeListener(listener)
            player.pause()
            onReflectionFrame?.invoke(null)
        }
    }

    DisposableEffect(textureViewRef, videoWidth, videoHeight, centerCrop) {
        val tv = textureViewRef ?: return@DisposableEffect onDispose {}
        val layoutListener = View.OnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            if (currentCenterCrop) {
                applyCenterCropMatrix(tv, videoWidth, videoHeight)
            } else {
                tv.setTransform(null)
            }
        }
        tv.addOnLayoutChangeListener(layoutListener)
        onDispose { tv.removeOnLayoutChangeListener(layoutListener) }
    }

    Box(modifier = modifier.fillMaxSize()) {
        AndroidView(
            factory = { ctx ->
                TextureView(ctx).also { tv ->
                    textureViewRef = tv
                    player.setVideoTextureView(tv)
                }
            },
            update = { tv ->
                textureViewRef = tv
                player.setVideoTextureView(tv)
            },
            onRelease = { tv ->
                if (textureViewRef === tv) textureViewRef = null
                player.clearVideoTextureView(tv)
            },
            modifier = Modifier.fillMaxSize(),
        )

        AnimatedVisibility(
            visible = !firstFrameReady,
            enter = fadeIn(tween(220)),
            exit = fadeOut(tween(500)),
        ) {
            placeholder()
        }
    }
}
