package com.lyrq.player.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.media.audiofx.AudioEffect
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.lyrq.player.core.AppContainer
import com.lyrq.player.core.Track
import com.lyrq.player.data.BackgroundStyle
import com.lyrq.player.data.MotionArtworkSource
import com.lyrq.player.data.SettingsStore
import com.lyrq.player.data.sources.AddonStore
import com.lyrq.player.data.sources.LocalAudioScanner
import com.lyrq.player.playback.PlayerService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private enum class SettingsPage(val title: String) {
    HUB("Settings"),
    PLAYBACK("Playback"),
    APPEARANCE("Appearance & Motion"),
    LYRICS("Lyrics"),
    STORAGE("Storage & Library"),
    LOCAL("Local Files"),
}

@Composable
fun SettingsScreen(
    onOpenAddons: () -> Unit,
    onPlayLocalTracks: (List<Track>, Int) -> Unit,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var page by remember { mutableStateOf(SettingsPage.HUB) }

    val addons by AddonStore.addons.collectAsState()
    val queueState by AppContainer.queueManager.state.collectAsState()
    val downloads by AppContainer.library.downloads.collectAsState()

    val service = PlayerService.instance
    val skipSilence by (service?.skipSilenceEnabled ?: remember { kotlinx.coroutines.flow.MutableStateFlow(false) }).collectAsState()
    val sleepRemainingMs by (service?.sleepRemainingMs ?: remember { kotlinx.coroutines.flow.MutableStateFlow(0L) }).collectAsState()

    val bgStyle by SettingsStore.backgroundStyle.collectAsStateWithLifecycle()
    val blurIntensity by SettingsStore.blurIntensity.collectAsStateWithLifecycle()
    val animSpeed by SettingsStore.blurAnimationSpeed.collectAsStateWithLifecycle()
    val motionSource by SettingsStore.motionArtworkSource.collectAsStateWithLifecycle()
    val showBgInFullScreen by SettingsStore.showBackgroundInFullScreenArtwork.collectAsStateWithLifecycle()
    val adaptiveAccent by SettingsStore.adaptiveAccentEnabled.collectAsStateWithLifecycle()
    val colorBloom by SettingsStore.colorBloomEnabled.collectAsStateWithLifecycle()
    val bloomIntensity by SettingsStore.colorBloomIntensity.collectAsStateWithLifecycle()
    val bloomSpeed by SettingsStore.colorBloomSpeed.collectAsStateWithLifecycle()
    val perfMode by SettingsStore.performanceModeEnabled.collectAsStateWithLifecycle()

    val fontSize by SettingsStore.lyricsFontSize.collectAsStateWithLifecycle()
    val romanization by SettingsStore.romanizationEnabled.collectAsStateWithLifecycle()
    val upNextEnabled by SettingsStore.upNextEnabled.collectAsStateWithLifecycle()
    val hapticLyrics by SettingsStore.hapticLyricsEnabled.collectAsStateWithLifecycle()
    val hapticIntensity by SettingsStore.hapticIntensity.collectAsStateWithLifecycle()
    val wordHaptics by SettingsStore.wordToWordHapticsEnabled.collectAsStateWithLifecycle()

    var statusMsg by remember { mutableStateOf<String?>(null) }
    var cacheBytes by remember { mutableLongStateOf(0L) }
    var localTracks by remember { mutableStateOf<List<Track>>(emptyList()) }
    var scanningLocal by remember { mutableStateOf(false) }

    val audioPermission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        Manifest.permission.READ_MEDIA_AUDIO
    } else {
        Manifest.permission.READ_EXTERNAL_STORAGE
    }
    var hasLocalPermission by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(context, audioPermission) == PackageManager.PERMISSION_GRANTED)
    }
    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        hasLocalPermission = granted
        if (granted) {
            scanningLocal = true
            scope.launch {
                localTracks = LocalAudioScanner.scan(context)
                scanningLocal = false
            }
        }
    }

    LaunchedEffect(page) {
        statusMsg = null
        if (page == SettingsPage.STORAGE) {
            cacheBytes = withContext(Dispatchers.IO) { dirSize(context.cacheDir) }
        }
        if (page == SettingsPage.LOCAL && hasLocalPermission && localTracks.isEmpty()) {
            scanningLocal = true
            localTracks = LocalAudioScanner.scan(context)
            scanningLocal = false
        }
    }

    BackHandler {
        if (page == SettingsPage.HUB) onClose() else page = SettingsPage.HUB
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(PlayerColors.Bg)
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = { if (page == SettingsPage.HUB) onClose() else page = SettingsPage.HUB }) {
                Icon(AppIcons.Back, contentDescription = "Back", tint = Color.White, modifier = Modifier.size(24.dp))
            }
            Spacer(Modifier.width(4.dp))
            Text(page.title, style = MaterialTheme.typography.headlineMedium, color = Color.White)
        }

        statusMsg?.let { msg ->
            Text(
                msg,
                style = MaterialTheme.typography.bodySmall,
                color = PlayerColors.Accent,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp),
            )
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            when (page) {
                SettingsPage.HUB -> {
                    item {
                        SettingsNavCard(
                            title = "Sources & Addons",
                            subtitle = "${addons.count { it.enabled }} enabled • YouTube Music fallback active",
                            onClick = onOpenAddons,
                        )
                    }
                    item {
                        SettingsNavCard(
                            title = "Playback",
                            subtitle = if (sleepRemainingMs > 0L) "Sleep timer: ${formatDurationMs(sleepRemainingMs)} left" else "Sleep timer, skip silence, equalizer",
                            onClick = { page = SettingsPage.PLAYBACK },
                        )
                    }
                    item {
                        SettingsNavCard(
                            title = "Appearance & Motion",
                            subtitle = "${bgStyle.name.replace('_', ' ')} • ${motionSource.name.replace('_', ' ')}",
                            onClick = { page = SettingsPage.APPEARANCE },
                        )
                    }
                    item {
                        SettingsNavCard(
                            title = "Lyrics",
                            subtitle = "${fontSize.toInt()} sp • Romanization ${if (romanization) "On" else "Off"}",
                            onClick = { page = SettingsPage.LYRICS },
                        )
                    }
                    item {
                        val dlMb = downloads.sumOf { it.sizeBytes } / (1024.0 * 1024.0)
                        SettingsNavCard(
                            title = "Storage & Library",
                            subtitle = "${downloads.size} downloads (%.1f MB)".format(dlMb),
                            onClick = { page = SettingsPage.STORAGE },
                        )
                    }
                    item {
                        SettingsNavCard(
                            title = "Local Files",
                            subtitle = if (hasLocalPermission) "Scan device audio via MediaStore" else "Grant audio permission to browse local files",
                            onClick = { page = SettingsPage.LOCAL },
                        )
                    }
                    item {
                        Spacer(Modifier.height(10.dp))
                        Text(
                            "Lyrq Player v0.1.0-alpha • Direct ExoPlayer clock (0 ms drift)",
                            style = MaterialTheme.typography.bodySmall,
                            color = PlayerColors.TextMuted,
                            modifier = Modifier.padding(horizontal = 6.dp),
                        )
                    }
                }

                SettingsPage.PLAYBACK -> {
                    item {
                        SettingsSwitchRow(
                            title = "Skip silence",
                            subtitle = "Automatically skip quiet gaps in tracks",
                            checked = skipSilence,
                            onCheckedChange = { PlayerService.instance?.setSkipSilenceEnabled(it) },
                        )
                    }
                    item {
                        SettingsSwitchRow(
                            title = "Auto-radio continuation",
                            subtitle = "Keep music playing with related tracks near queue end",
                            checked = queueState.autoRadioEnabled,
                            onCheckedChange = { PlayerService.instance?.setAutoRadioEnabled(it) },
                        )
                    }
                    item {
                        SettingsGroupCard("Sleep timer") {
                            if (sleepRemainingMs > 0L) {
                                Text(
                                    "Pausing in ${formatDurationMs(sleepRemainingMs)}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = PlayerColors.Accent,
                                )
                                Spacer(Modifier.height(8.dp))
                            }
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                listOf(0 to "Off", 15 to "15m", 30 to "30m", 45 to "45m", 60 to "60m").forEach { (mins, label) ->
                                    val selected = (mins == 0 && sleepRemainingMs == 0L)
                                    Text(
                                        text = label,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = if (selected) PlayerColors.Bg else Color.White,
                                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                        modifier = Modifier
                                            .weight(1f)
                                            .clip(CircleShape)
                                            .background(if (selected) Color.White else PlayerColors.Surface)
                                            .clickable {
                                                if (mins == 0) PlayerService.instance?.cancelSleepTimer()
                                                else PlayerService.instance?.startSleepTimer(mins)
                                            }
                                            .padding(vertical = 8.dp),
                                        maxLines = 1,
                                    )
                                }
                            }
                        }
                    }
                    item {
                        SettingsNavCard(
                            title = "System Equalizer",
                            subtitle = "Open Android audio effects panel",
                            onClick = {
                                val intent = Intent(AudioEffect.ACTION_DISPLAY_AUDIO_EFFECT_CONTROL_PANEL).apply {
                                    putExtra(AudioEffect.EXTRA_PACKAGE_NAME, context.packageName)
                                    putExtra(AudioEffect.EXTRA_CONTENT_TYPE, AudioEffect.CONTENT_TYPE_MUSIC)
                                    PlayerService.instance?.audioSessionId()?.let { id ->
                                        if (id > 0) putExtra(AudioEffect.EXTRA_AUDIO_SESSION, id)
                                    }
                                }
                                runCatching { context.startActivity(intent) }.onFailure {
                                    statusMsg = "No system equalizer found on this device."
                                }
                            },
                        )
                    }
                }

                SettingsPage.APPEARANCE -> {
                    item {
                        SettingsGroupCard("Background style") {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                BackgroundStyle.entries.forEach { st ->
                                    val active = st == bgStyle
                                    Text(
                                        text = st.name.lowercase().replace('_', ' ').replaceFirstChar { it.uppercase() },
                                        style = MaterialTheme.typography.labelMedium,
                                        color = if (active) PlayerColors.Bg else Color.White,
                                        modifier = Modifier
                                            .clip(CircleShape)
                                            .background(if (active) Color.White else PlayerColors.Surface)
                                            .clickable { SettingsStore.setBackgroundStyle(st) }
                                            .padding(horizontal = 12.dp, vertical = 8.dp),
                                    )
                                }
                            }
                        }
                    }
                    item {
                        SettingsSliderRow(
                            title = "Blur intensity",
                            valueText = "%.1f".format(blurIntensity),
                            value = blurIntensity,
                            range = 0f..5f,
                            onValueChange = { SettingsStore.setBlurIntensity(it) },
                        )
                    }
                    item {
                        SettingsSliderRow(
                            title = "Background speed",
                            valueText = "%.1fx".format(animSpeed),
                            value = animSpeed,
                            range = 0.2f..2.5f,
                            onValueChange = { SettingsStore.setBlurAnimationSpeed(it) },
                        )
                    }
                    item {
                        SettingsGroupCard("Motion artwork priority") {
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                MotionArtworkSource.entries.forEach { src ->
                                    val active = src == motionSource
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(if (active) PlayerColors.Accent.copy(alpha = 0.2f) else PlayerColors.Surface)
                                            .clickable { SettingsStore.setMotionArtworkSource(src) }
                                            .padding(horizontal = 12.dp, vertical = 10.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(src.name.replace('_', ' '), style = MaterialTheme.typography.bodyMedium, color = Color.White)
                                        if (active) Icon(AppIcons.Check, contentDescription = null, tint = PlayerColors.Accent, modifier = Modifier.size(16.dp))
                                    }
                                }
                            }
                        }
                    }
                    item {
                        SettingsSwitchRow("Show background in Full-Screen Art", "Blend ambient artwork behind live video", showBgInFullScreen) {
                            SettingsStore.setShowBackgroundInFullScreenArtwork(it)
                        }
                    }
                    item {
                        SettingsSwitchRow("Adaptive artwork accent", "Tint highlights from album cover", adaptiveAccent) {
                            SettingsStore.setAdaptiveAccentEnabled(it)
                        }
                    }
                    item {
                        SettingsSwitchRow("Color Bloom", "Soft luminous glow on song transitions", colorBloom) {
                            SettingsStore.setColorBloomEnabled(it)
                        }
                    }
                    if (colorBloom) {
                        item {
                            SettingsSliderRow("Bloom intensity", "${(bloomIntensity * 100).toInt()}%", bloomIntensity, 0.2f..1f) {
                                SettingsStore.setColorBloomIntensity(it)
                            }
                        }
                        item {
                            SettingsSliderRow("Bloom speed", "%.1fx".format(bloomSpeed), bloomSpeed, 0.5f..2f) {
                                SettingsStore.setColorBloomSpeed(it)
                            }
                        }
                        item {
                            TextButton(onClick = { SettingsStore.resetBloomDefaults() }) {
                                Text("Reset Bloom defaults", color = PlayerColors.Accent)
                            }
                        }
                    }
                    item {
                        SettingsSwitchRow("Performance mode", "Disable live video artwork & lighten GPU load", perfMode) {
                            SettingsStore.setPerformanceModeEnabled(it)
                        }
                    }
                }

                SettingsPage.LYRICS -> {
                    item {
                        SettingsSliderRow("Lyrics font size", "${fontSize.toInt()} sp", fontSize, 20f..56f) {
                            SettingsStore.setLyricsFontSize(it)
                        }
                    }
                    item {
                        SettingsSwitchRow("Romanization", "Show transliterated lyrics when available", romanization) {
                            SettingsStore.setRomanizationEnabled(it)
                        }
                    }
                    item {
                        SettingsSwitchRow("Up Next outro card", "Show next song during final 15s → 2s", upNextEnabled) {
                            SettingsStore.setUpNextEnabled(it)
                        }
                    }
                    item {
                        SettingsSwitchRow("Haptic lyrics", "Subtle pulse synced with sung lines", hapticLyrics) {
                            SettingsStore.setHapticLyricsEnabled(it)
                        }
                    }
                    if (hapticLyrics) {
                        item {
                            SettingsSliderRow("Haptic intensity", "${(hapticIntensity * 100).toInt()}%", hapticIntensity, 0.1f..1f) {
                                SettingsStore.setHapticIntensity(it)
                            }
                        }
                        item {
                            SettingsSwitchRow("Word-to-word haptics", "Pulse on individual active words", wordHaptics) {
                                SettingsStore.setWordToWordHapticsEnabled(it)
                            }
                        }
                    }
                }

                SettingsPage.STORAGE -> {
                    item {
                        val dlBytes = downloads.sumOf { it.sizeBytes }
                        SettingsGroupCard("Storage breakdown") {
                            Text("Lyrics & artwork cache: ${formatMbLocal(cacheBytes)}", style = MaterialTheme.typography.bodyMedium, color = Color.White)
                            Spacer(Modifier.height(4.dp))
                            Text("Offline downloads (${downloads.size}): ${formatMbLocal(dlBytes)}", style = MaterialTheme.typography.bodyMedium, color = Color.White)
                            Spacer(Modifier.height(12.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                OutlinedButton(
                                    onClick = {
                                        scope.launch(Dispatchers.IO) {
                                            context.cacheDir.listFiles()?.forEach { it.deleteRecursively() }
                                            cacheBytes = dirSize(context.cacheDir)
                                        }
                                        statusMsg = "Cache cleared."
                                    },
                                    modifier = Modifier.weight(1f),
                                ) { Text("Clear cache", color = Color.White) }
                                Button(
                                    onClick = {
                                        AppContainer.downloadManager.clearAll()
                                        statusMsg = "Downloads cleared."
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = PlayerColors.Error),
                                    modifier = Modifier.weight(1f),
                                ) { Text("Clear downloads") }
                            }
                        }
                    }
                    item {
                        OutlinedButton(
                            onClick = {
                                AppContainer.library.clearHistory()
                                statusMsg = "Play history cleared."
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) { Text("Clear play history", color = PlayerColors.Error) }
                    }
                }

                SettingsPage.LOCAL -> {
                    if (!hasLocalPermission) {
                        item {
                            SettingsGroupCard("Device audio access") {
                                Text(
                                    "Allow access to play MP3, FLAC, M4A, Opus, OGG, and WAV files stored on your phone.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = PlayerColors.TextSecondary,
                                )
                                Spacer(Modifier.height(12.dp))
                                Button(
                                    onClick = { permLauncher.launch(audioPermission) },
                                    colors = ButtonDefaults.buttonColors(containerColor = PlayerColors.Accent),
                                    modifier = Modifier.fillMaxWidth(),
                                ) { Text("Allow audio access") }
                            }
                        }
                    } else {
                        item {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    if (scanningLocal) "Scanning…" else "${localTracks.size} local track${if (localTracks.size == 1) "" else "s"}",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = PlayerColors.TextSecondary,
                                )
                                TextButton(onClick = {
                                    scanningLocal = true
                                    scope.launch {
                                        localTracks = LocalAudioScanner.scan(context)
                                        scanningLocal = false
                                    }
                                }) { Text("Rescan", color = PlayerColors.Accent) }
                            }
                        }
                        items(localTracks.size) { idx ->
                            val track = localTracks[idx]
                            TrackRow(
                                track = track,
                                isCurrent = false,
                                onClick = {
                                    onPlayLocalTracks(localTracks, idx)
                                    onClose()
                                },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsNavCard(
    title: String,
    subtitle: String,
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
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = PlayerColors.TextMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Icon(AppIcons.ArrowDown, contentDescription = null, tint = PlayerColors.TextMuted, modifier = Modifier.size(18.dp))
    }
}

@Composable
private fun SettingsSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(PlayerColors.SurfaceElevated)
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = Color.White)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = PlayerColors.TextMuted)
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun SettingsSliderRow(
    title: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit,
) {
    SettingsGroupCard(title = null) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = Color.White)
            Text(valueText, style = MaterialTheme.typography.labelMedium, color = PlayerColors.Accent)
        }
        Slider(
            value = value,
            onValueChange = onValueChange,
            valueRange = range,
            colors = SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = PlayerColors.Accent, inactiveTrackColor = Color.White.copy(alpha = 0.2f)),
        )
    }
}

@Composable
private fun SettingsGroupCard(
    title: String?,
    content: @Composable () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(PlayerColors.SurfaceElevated)
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        if (!title.isNullOrBlank()) {
            Text(title, style = MaterialTheme.typography.titleSmall, color = Color.White)
            Spacer(Modifier.height(8.dp))
        }
        content()
    }
}

private fun dirSize(dir: File?): Long {
    if (dir == null || !dir.exists()) return 0L
    var sum = 0L
    dir.walkTopDown().filter { it.isFile }.forEach { sum += it.length() }
    return sum
}

private fun formatMbLocal(bytes: Long): String = "%.1f MB".format(bytes / (1024.0 * 1024.0))
