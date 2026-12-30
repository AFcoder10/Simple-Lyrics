package com.lyrq.player

import android.content.ComponentName
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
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
import com.lyrq.player.core.SearchFilter
import com.lyrq.player.core.StreamInfo
import com.lyrq.player.core.Track
import com.lyrq.player.data.sources.AddonClient
import com.lyrq.player.data.sources.AddonStore
import com.lyrq.player.data.sources.InnerTubeClient
import com.lyrq.player.data.sources.SourceResolver
import com.lyrq.player.playback.PlayerService
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        AddonStore.init(this)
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
                Surface(modifier = Modifier.fillMaxSize(), color = Color(0xFF0A0A0D)) {
                    Phase1SourcePlayerScreen()
                }
            }
        }
    }
}

@Composable
private fun Phase1SourcePlayerScreen() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val addons by AddonStore.addons.collectAsState()
    val innerTube = remember { InnerTubeClient() }
    val resolver = remember {
        SourceResolver(
            addonSourcesProvider = {
                AddonStore.addons.value.filter { it.enabled }.map { AddonClient(it) }
            },
            fallbackSource = innerTube,
        )
    }

    var controller by remember { mutableStateOf<MediaController?>(null) }
    var isPlaying by remember { mutableStateOf(false) }
    var buffering by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var positionMs by remember { mutableLongStateOf(0L) }
    var durationMs by remember { mutableLongStateOf(0L) }
    var scrubbingPos by remember { mutableStateOf<Long?>(null) }

    var searchQuery by remember { mutableStateOf("") }
    var searching by remember { mutableStateOf(false) }
    var resolvingId by remember { mutableStateOf<String?>(null) }
    var results by remember { mutableStateOf<List<Track>>(emptyList()) }
    var currentTrack by remember { mutableStateOf<Track?>(null) }
    var currentStream by remember { mutableStateOf<StreamInfo?>(null) }

    var showAddonPanel by remember { mutableStateOf(false) }
    var addonUrlInput by remember { mutableStateOf("") }
    var addonStatus by remember { mutableStateOf<String?>(null) }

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

    val shownPosMs = scrubbingPos ?: positionMs
    val progress = if (durationMs > 0L) (shownPosMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f

    Column(
        modifier = Modifier
            .fillMaxSize()
            .safeDrawingPadding()
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column {
                Text("Lyrq Player", fontSize = 24.sp, fontWeight = FontWeight.Bold, color = Color.White)
                Text(
                    "Phase 1 • InnerTube + ${addons.count { it.enabled }} Addons",
                    fontSize = 12.sp,
                    color = Color.White.copy(alpha = 0.55f),
                )
            }
            OutlinedButton(onClick = { showAddonPanel = !showAddonPanel }) {
                Text(if (showAddonPanel) "Hide Addons" else "Addons (${addons.size})")
            }
        }

        AnimatedVisibility(visible = showAddonPanel) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFF14141A), RoundedCornerShape(14.dp))
                    .padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text("BitChord-Compatible Addon (manifest.json)", fontSize = 12.sp, color = Color.White.copy(alpha = 0.7f))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    OutlinedTextField(
                        value = addonUrlInput,
                        onValueChange = { addonUrlInput = it },
                        placeholder = { Text("https://server/manifest.json", fontSize = 12.sp) },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    Button(
                        onClick = {
                            val raw = addonUrlInput.trim()
                            if (raw.isEmpty()) return@Button
                            addonStatus = "Checking…"
                            scope.launch {
                                AddonClient.healthCheck(raw).onSuccess { health ->
                                    AddonStore.upsert(health.manifest)
                                    addonStatus = "Added ${health.manifest.name} (${health.latencyMs} ms)"
                                    addonUrlInput = ""
                                }.onFailure { e ->
                                    addonStatus = "Failed: ${e.message}"
                                }
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFFA2D48)),
                    ) { Text("Add") }
                }
                addonStatus?.let {
                    Text(it, fontSize = 12.sp, color = Color.White.copy(alpha = 0.75f))
                }
                addons.forEach { a ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(a.name, fontSize = 13.sp, fontWeight = FontWeight.Medium, color = Color.White)
                            Text(a.baseUrl, fontSize = 11.sp, color = Color.White.copy(alpha = 0.45f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        TextButton(onClick = { AddonStore.remove(a.id) }) { Text("Remove", color = Color(0xFFFF6B6B)) }
                    }
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("Search songs (YouTube Music / Addons)") },
                singleLine = true,
                modifier = Modifier.weight(1f),
            )
            Button(
                onClick = {
                    val q = searchQuery.trim()
                    if (q.isEmpty()) return@Button
                    errorMsg = null
                    searching = true
                    scope.launch {
                        val res = resolver.search(q, SearchFilter.SONGS)
                        results = res.tracks
                        searching = false
                        if (res.tracks.isEmpty()) errorMsg = "No tracks found for \"$q\""
                    }
                },
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFFA2D48)),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.height(52.dp),
            ) {
                if (searching) {
                    CircularProgressIndicator(strokeWidth = 2.dp, color = Color.White, modifier = Modifier.width(18.dp).height(18.dp))
                } else {
                    Text("Go")
                }
            }
        }

        errorMsg?.let { Text(it, color = Color(0xFFFF6B6B), fontSize = 12.sp) }

        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            items(results, key = { it.stableKey }) { track ->
                val isCurrent = currentTrack?.stableKey == track.stableKey
                val isResolving = resolvingId == track.stableKey
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            if (isCurrent) Color(0xFF23161C) else Color(0xFF14141A),
                            RoundedCornerShape(12.dp),
                        )
                        .clickable {
                            val c = controller ?: return@clickable
                            errorMsg = null
                            resolvingId = track.stableKey
                            scope.launch {
                                val stream = resolver.resolveStream(track)
                                resolvingId = null
                                if (stream == null) {
                                    errorMsg = "Could not resolve stream for \"${track.title}\""
                                    return@launch
                                }
                                currentTrack = track
                                currentStream = stream
                                durationMs = track.durationMs
                                val item = MediaItem.Builder()
                                    .setMediaId(track.stableKey)
                                    .setUri(stream.url)
                                    .setMediaMetadata(
                                        MediaMetadata.Builder()
                                            .setTitle(track.title)
                                            .setArtist(track.artist)
                                            .setAlbumTitle(track.album)
                                            .build(),
                                    )
                                    .build()
                                c.setMediaItem(item)
                                c.prepare()
                                c.play()
                            }
                        }
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = track.title,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (isCurrent) Color(0xFFFA2D48) else Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = buildString {
                                append(track.artist)
                                if (track.album.isNotBlank()) append(" • ${track.album}")
                                if (track.durationMs > 0L) append(" • ${formatTime(track.durationMs)}")
                            },
                            fontSize = 12.sp,
                            color = Color.White.copy(alpha = 0.55f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    if (isResolving) {
                        CircularProgressIndicator(strokeWidth = 2.dp, color = Color(0xFFFA2D48), modifier = Modifier.width(18.dp).height(18.dp))
                    } else if (isCurrent && currentStream != null) {
                        Text(
                            text = currentStream!!.qualityBadge,
                            fontSize = 11.sp,
                            color = Color(0xFFFA2D48),
                            fontWeight = FontWeight.Medium,
                        )
                    }
                }
            }
        }

        // Bottom live playback card with 0 ms internal ExoPlayer position + source badge
        currentTrack?.let { t ->
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFF14141A), RoundedCornerShape(16.dp))
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(t.title, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            "${t.artist} • ${currentStream?.sourceName.orEmpty()} (${currentStream?.qualityBadge.orEmpty()})",
                            fontSize = 11.sp,
                            color = Color.White.copy(alpha = 0.6f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Button(
                        onClick = {
                            val c = controller ?: return@Button
                            if (c.isPlaying) c.pause() else c.play()
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color.Black),
                    ) {
                        Text(if (buffering) "…" else if (isPlaying) "Pause" else "Play")
                    }
                }
                Slider(
                    value = progress,
                    onValueChange = { f -> if (durationMs > 0L) scrubbingPos = (f * durationMs).toLong() },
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
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(formatTime(shownPosMs), fontFamily = FontFamily.Monospace, fontSize = 11.sp, color = Color.White.copy(alpha = 0.6f))
                    Text("${shownPosMs} ms (direct ExoPlayer)", fontFamily = FontFamily.Monospace, fontSize = 10.sp, color = Color.White.copy(alpha = 0.4f))
                    Text(formatTime(durationMs), fontFamily = FontFamily.Monospace, fontSize = 11.sp, color = Color.White.copy(alpha = 0.6f))
                }
            }
        }
    }
}

private fun formatTime(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val min = totalSec / 60L
    val sec = totalSec % 60L
    return "%d:%02d".format(min, sec)
}
