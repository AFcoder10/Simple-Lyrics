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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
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
import androidx.compose.material3.Switch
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
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import com.lyrq.player.core.AppContainer
import com.lyrq.player.core.SearchFilter
import com.lyrq.player.core.Track
import com.lyrq.player.data.sources.AddonClient
import com.lyrq.player.data.sources.AddonStore
import com.lyrq.player.playback.PlayerService
import com.lyrq.player.playback.RepeatMode
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        AppContainer.init(this)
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
                    Phase2QueuePlayerScreen()
                }
            }
        }
    }
}

@Composable
private fun Phase2QueuePlayerScreen() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val addons by AddonStore.addons.collectAsState()
    val queueState by AppContainer.queueManager.state.collectAsState()
    val activeStream by AppContainer.activeStream.collectAsState()

    var controller by remember { mutableStateOf<MediaController?>(null) }
    var isPlaying by remember { mutableStateOf(false) }
    var buffering by remember { mutableStateOf(false) }
    var errorMsg by remember { mutableStateOf<String?>(null) }
    var positionMs by remember { mutableLongStateOf(queueState.lastPositionMs) }
    var durationMs by remember { mutableLongStateOf(queueState.currentTrack?.durationMs ?: 0L) }
    var scrubbingPos by remember { mutableStateOf<Long?>(null) }

    var searchQuery by remember { mutableStateOf("") }
    var searching by remember { mutableStateOf(false) }
    var results by remember { mutableStateOf<List<Track>>(emptyList()) }

    var showAddonPanel by remember { mutableStateOf(false) }
    var showQueue by remember { mutableStateOf(false) }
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

    val currentTrack = queueState.currentTrack
    LaunchedEffect(currentTrack?.stableKey) {
        val d = currentTrack?.durationMs ?: 0L
        if (d > 0L) durationMs = d
    }

    val shownPosMs = scrubbingPos ?: positionMs
    val progress = if (durationMs > 0L) (shownPosMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f

    Column(
        modifier = Modifier
            .fillMaxSize()
            .safeDrawingPadding()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("Lyrq Player", fontSize = 22.sp, fontWeight = FontWeight.Bold, color = Color.White)
                Text(
                    "Phase 2 • Gapless Queue • ${addons.count { it.enabled }} Addons",
                    fontSize = 11.sp,
                    color = Color.White.copy(alpha = 0.55f),
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedButton(onClick = { showQueue = !showQueue }) {
                    Text(if (showQueue) "Search" else "Queue (${queueState.items.size})", fontSize = 12.sp)
                }
                OutlinedButton(onClick = { showAddonPanel = !showAddonPanel }) {
                    Text("Addons (${addons.size})", fontSize = 12.sp)
                }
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

        if (!showQueue) {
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
                            val res = AppContainer.sourceResolver.search(q, SearchFilter.SONGS)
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
        } else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color(0xFF14141A), RoundedCornerShape(12.dp))
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Auto-radio", fontSize = 13.sp, color = Color.White)
                    Switch(
                        checked = queueState.autoRadioEnabled,
                        onCheckedChange = { enabled -> PlayerService.instance?.setAutoRadioEnabled(enabled) ?: AppContainer.queueManager.setAutoRadioEnabled(enabled) },
                    )
                }
                TextButton(onClick = { PlayerService.instance?.clearQueue() ?: AppContainer.queueManager.clear() }) {
                    Text("Clear", color = Color(0xFFFF6B6B), fontSize = 12.sp)
                }
            }
        }

        errorMsg?.let { Text(it, color = Color(0xFFFF6B6B), fontSize = 12.sp) }

        if (!showQueue) {
            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                itemsIndexed(results, key = { _, t -> t.stableKey }) { idx, track ->
                    val isCurrent = currentTrack?.stableKey == track.stableKey
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(
                                if (isCurrent) Color(0xFF23161C) else Color(0xFF14141A),
                                RoundedCornerShape(12.dp),
                            )
                            .clickable {
                                errorMsg = null
                                PlayerService.instance?.playTracks(results, idx)
                            }
                            .padding(start = 14.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = track.title,
                                fontSize = 14.sp,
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
                                fontSize = 11.sp,
                                color = Color.White.copy(alpha = 0.55f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Row {
                            TextButton(onClick = { PlayerService.instance?.playNext(track) }) {
                                Text("Next", fontSize = 11.sp, color = Color.White.copy(alpha = 0.8f))
                            }
                            TextButton(onClick = { PlayerService.instance?.addToQueue(track) }) {
                                Text("+Q", fontSize = 11.sp, color = Color(0xFFFA2D48))
                            }
                        }
                    }
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                itemsIndexed(queueState.items, key = { idx, t -> "${idx}_${t.stableKey}" }) { idx, track ->
                    val isCurrent = idx == queueState.currentIndex
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(
                                if (isCurrent) Color(0xFF23161C) else Color(0xFF14141A),
                                RoundedCornerShape(12.dp),
                            )
                            .clickable { PlayerService.instance?.skipToQueueIndex(idx) }
                            .padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "${idx + 1}",
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace,
                            color = if (isCurrent) Color(0xFFFA2D48) else Color.White.copy(alpha = 0.4f),
                            modifier = Modifier.width(24.dp),
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = track.title,
                                fontSize = 13.sp,
                                fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium,
                                color = if (isCurrent) Color(0xFFFA2D48) else Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = track.artist,
                                fontSize = 11.sp,
                                color = Color.White.copy(alpha = 0.5f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Row {
                            TextButton(
                                onClick = { PlayerService.instance?.moveQueueItem(idx, idx - 1) },
                                enabled = idx > 0,
                            ) { Text("↑", fontSize = 13.sp) }
                            TextButton(
                                onClick = { PlayerService.instance?.moveQueueItem(idx, idx + 1) },
                                enabled = idx < queueState.items.lastIndex,
                            ) { Text("↓", fontSize = 13.sp) }
                            TextButton(
                                onClick = { PlayerService.instance?.removeQueueItem(idx) },
                            ) { Text("×", fontSize = 14.sp, color = Color(0xFFFF6B6B)) }
                        }
                    }
                }
            }
        }

        // Bottom live playback card with transport, shuffle, repeat & 0 ms ExoPlayer clock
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
                            buildString {
                                append(t.artist)
                                activeStream?.let { append(" • ${it.sourceName} (${it.qualityBadge})") }
                            },
                            fontSize = 11.sp,
                            color = Color.White.copy(alpha = 0.6f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Text(
                        "${queueState.currentIndex + 1}/${queueState.items.size}",
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        color = Color.White.copy(alpha = 0.45f),
                    )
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
                    Text(formatTime(shownPosMs), fontFamily = FontFamily.Monospace, fontSize = 10.sp, color = Color.White.copy(alpha = 0.55f))
                    Text("${shownPosMs} ms (ExoPlayer)", fontFamily = FontFamily.Monospace, fontSize = 10.sp, color = Color.White.copy(alpha = 0.4f))
                    Text(formatTime(durationMs), fontFamily = FontFamily.Monospace, fontSize = 10.sp, color = Color.White.copy(alpha = 0.55f))
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    TextButton(onClick = { PlayerService.instance?.toggleShuffle() }) {
                        Text(
                            "Shuf",
                            fontSize = 12.sp,
                            color = if (queueState.shuffleEnabled) Color(0xFFFA2D48) else Color.White.copy(alpha = 0.6f),
                            fontWeight = if (queueState.shuffleEnabled) FontWeight.Bold else FontWeight.Normal,
                        )
                    }
                    TextButton(onClick = { controller?.seekToPrevious() }) {
                        Text("Prev", fontSize = 13.sp, color = Color.White)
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
                    TextButton(onClick = { controller?.seekToNext() }) {
                        Text("Next", fontSize = 13.sp, color = Color.White)
                    }
                    TextButton(onClick = { PlayerService.instance?.cycleRepeatMode() }) {
                        Text(
                            when (queueState.repeatMode) {
                                RepeatMode.OFF -> "Rpt"
                                RepeatMode.ALL -> "All"
                                RepeatMode.ONE -> "One"
                            },
                            fontSize = 12.sp,
                            color = if (queueState.repeatMode != RepeatMode.OFF) Color(0xFFFA2D48) else Color.White.copy(alpha = 0.6f),
                            fontWeight = if (queueState.repeatMode != RepeatMode.OFF) FontWeight.Bold else FontWeight.Normal,
                        )
                    }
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
