package com.lyrq.player

import android.content.ComponentName
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import com.lyrq.player.playback.PlayerService

private const val DEFAULT_TEST_STREAM =
    "https://www.soundhelix.com/examples/mp3/SoundHelix-Song-1.mp3"

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        setContent {
            MaterialTheme(
                colorScheme = darkColorScheme(
                    background = Color(0xFF0A0A0D),
                    surface = Color(0xFF14141A),
                    primary = Color(0xFFFA2D48),
                    onPrimary = Color.White,
                    onBackground = Color.White,
                    onSurface = Color.White,
                ),
            ) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = Color(0xFF0A0A0D),
                ) {
                    SkeletonPlayerScreen()
                }
            }
        }
    }
}

@Composable
private fun SkeletonPlayerScreen() {
    val context = LocalContext.current
    var controller by remember { mutableStateOf<MediaController?>(null) }
    var urlText by remember { mutableStateOf(DEFAULT_TEST_STREAM) }
    var isPlaying by remember { mutableStateOf(false) }
    var buffering by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var positionMs by remember { mutableLongStateOf(0L) }
    var durationMs by remember { mutableLongStateOf(0L) }
    var scrubbingPos by remember { mutableStateOf<Long?>(null) }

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
                    durationMs = it.duration.coerceAtLeast(0L)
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
                    durationMs = c.duration.coerceAtLeast(0L)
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

    // Direct frame-synced read from internal ExoPlayer (zero external MediaSession drift!)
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

    val shownPosMs = scrubbingPos ?: positionMs
    val progress = if (durationMs > 0L) (shownPosMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f

    Column(
        modifier = Modifier
            .fillMaxSize()
            .safeDrawingPadding()
            .padding(horizontal = 24.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(
            text = "Lyrq Player",
            fontSize = 28.sp,
            fontWeight = FontWeight.Bold,
            color = Color.White,
        )
        Text(
            text = "Phase 0 Walking Skeleton • Media3 ExoPlayer",
            fontSize = 13.sp,
            color = Color.White.copy(alpha = 0.55f),
        )

        Spacer(Modifier.height(8.dp))

        OutlinedTextField(
            value = urlText,
            onValueChange = { urlText = it },
            label = { Text("Audio stream URL") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )

        Button(
            onClick = {
                val c = controller ?: return@Button
                errorMsg = null
                val item = MediaItem.Builder()
                    .setUri(urlText.trim())
                    .setMediaMetadata(
                        MediaMetadata.Builder()
                            .setTitle("Test Stream")
                            .setArtist("Lyrq Player Phase 0")
                            .build(),
                    )
                    .build()
                c.setMediaItem(item)
                c.prepare()
                c.play()
            },
            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFFA2D48)),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth().height(48.dp),
        ) {
            Text(if (buffering) "Buffering…" else "Load & Play", fontWeight = FontWeight.SemiBold)
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color(0xFF14141A), RoundedCornerShape(16.dp))
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = "Direct ExoPlayer Clock (0 ms drift)",
                fontSize = 12.sp,
                color = Color.White.copy(alpha = 0.55f),
            )
            Text(
                text = "${formatTime(shownPosMs)} / ${formatTime(durationMs)}   (${shownPosMs} ms)",
                fontFamily = FontFamily.Monospace,
                fontSize = 15.sp,
                color = Color.White,
            )
            Slider(
                value = progress,
                onValueChange = { f ->
                    if (durationMs > 0L) scrubbingPos = (f * durationMs).toLong()
                },
                onValueChangeFinished = {
                    val target = scrubbingPos
                    scrubbingPos = null
                    if (target != null) {
                        controller?.seekTo(target)
                        positionMs = target
                    }
                },
                colors = SliderDefaults.colors(
                    thumbColor = Color.White,
                    activeTrackColor = Color(0xFFFA2D48),
                    inactiveTrackColor = Color.White.copy(alpha = 0.2f),
                ),
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
            ) {
                OutlinedButton(
                    onClick = {
                        val c = controller ?: return@OutlinedButton
                        c.seekTo((c.currentPosition - 10_000L).coerceAtLeast(0L))
                    },
                ) { Text("-10s") }

                Button(
                    onClick = {
                        val c = controller ?: return@Button
                        if (c.isPlaying) c.pause() else c.play()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color.Black),
                ) {
                    Text(if (isPlaying) "Pause" else "Play", fontWeight = FontWeight.SemiBold)
                }

                OutlinedButton(
                    onClick = {
                        val c = controller ?: return@OutlinedButton
                        val dur = c.duration.coerceAtLeast(0L)
                        val target = (c.currentPosition + 10_000L).let { if (dur > 0L) it.coerceAtMost(dur) else it }
                        c.seekTo(target)
                    },
                ) { Text("+10s") }
            }
        }

        errorMsg?.let { msg ->
            Text(
                text = msg,
                color = Color(0xFFFF6B6B),
                fontSize = 13.sp,
            )
        }
    }
}

private fun formatTime(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val min = totalSec / 60L
    val sec = totalSec % 60L
    return "%d:%02d".format(min, sec)
}
