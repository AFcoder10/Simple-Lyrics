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
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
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
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

private enum class SettingsPage(val title: String) {
    HUB("Settings"),
    PLAYBACK("Playback"),
    APPEARANCE("Appearance"),
    LYRICS("Lyrics"),
    STORAGE("Storage"),
    LOCAL("Local Files"),
}

/**
 * BitChord / iOS-style grouped inset Settings screen with monochrome icons,
 * crisp right chevrons, 0.5dp hairlines, and Live Glass Blur toggle.
 */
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
    val liveBlurEnabled by GlassPrefs.liveBlurEnabled.collectAsState()

    val service = PlayerService.instance
    val skipSilence by (service?.skipSilenceEnabled ?: remember { MutableStateFlow(false) }).collectAsState()
    val sleepRemainingMs by (service?.sleepRemainingMs ?: remember { MutableStateFlow(0L) }).collectAsState()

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
            modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 10.dp),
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
                color = PlayerColors.TextPrimary,
                modifier = Modifier.padding(horizontal = LayoutTokens.PageGutter, vertical = 4.dp),
            )
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(top = 6.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(22.dp),
        ) {
            when (page) {
                SettingsPage.HUB -> {
                    item("grp_sources") {
                        GroupedSection(header = "Sources") {
                            SettingsNavRow(
                                icon = AppIcons.Layers,
                                title = "Sources & Addons",
                                value = "${addons.count { it.enabled }} active",
                                onClick = onOpenAddons,
                            )
                        }
                    }
                    item("grp_main") {
                        GroupedSection(header = "General") {
                            SettingsNavRow(
                                icon = AppIcons.Sliders,
                                title = "Playback",
                                value = if (sleepRemainingMs > 0L) formatDurationMs(sleepRemainingMs) else null,
                                onClick = { page = SettingsPage.PLAYBACK },
                            )
                            GroupedDivider()
                            SettingsNavRow(
                                icon = AppIcons.GridView,
                                title = "Appearance",
                                value = if (liveBlurEnabled) "Live Glass" else "Solid",
                                onClick = { page = SettingsPage.APPEARANCE },
                            )
                            GroupedDivider()
                            SettingsNavRow(
                                icon = AppIcons.MusicNote,
                                title = "Lyrics",
                                value = "${fontSize.toInt()} sp",
                                onClick = { page = SettingsPage.LYRICS },
                            )
                        }
                    }
                    item("grp_data") {
                        val dlMb = downloads.sumOf { it.sizeBytes } / (1024.0 * 1024.0)
                        GroupedSection(header = "Data") {
                            SettingsNavRow(
                                icon = AppIcons.Download,
                                title = "Storage",
                                value = "%.1f MB".format(dlMb),
                                onClick = { page = SettingsPage.STORAGE },
                            )
                            GroupedDivider()
                            SettingsNavRow(
                                icon = AppIcons.Folder,
                                title = "Local files",
                                value = if (hasLocalPermission) "${localTracks.size}" else "Off",
                                onClick = { page = SettingsPage.LOCAL },
                            )
                        }
                    }
                    item("version") {
                        Text(
                            "Lyrq Player · 0.1.0-alpha",
                            style = MaterialTheme.typography.bodySmall,
                            color = PlayerColors.TextMuted,
                            modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                            textAlign = TextAlign.Center,
                        )
                    }
                }

                SettingsPage.PLAYBACK -> {
                    item("pb_toggles") {
                        GroupedSection(header = "Audio") {
                            GroupedSwitchRow(
                                title = "Skip silence",
                                subtitle = "Trim quiet gaps between parts",
                                checked = skipSilence,
                                onCheckedChange = { PlayerService.instance?.setSkipSilenceEnabled(it) },
                            )
                            GroupedDivider(indentStart = 16.dp)
                            GroupedSwitchRow(
                                title = "Autoplay radio",
                                subtitle = "Append similar tracks near queue end",
                                checked = queueState.autoRadioEnabled,
                                onCheckedChange = { PlayerService.instance?.setAutoRadioEnabled(it) },
                            )
                        }
                    }
                    item("pb_sleep") {
                        GroupedSection(header = "Sleep timer") {
                            Column(modifier = Modifier.padding(16.dp)) {
                                if (sleepRemainingMs > 0L) {
                                    Text(
                                        "Pausing in ${formatDurationMs(sleepRemainingMs)}",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = Color.White,
                                        modifier = Modifier.padding(bottom = 10.dp),
                                    )
                                }
                                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    listOf(0 to "Off", 15 to "15m", 30 to "30m", 45 to "45m", 60 to "60m").forEach { (mins, label) ->
                                        val selected = mins == 0 && sleepRemainingMs == 0L
                                        Text(
                                            text = label,
                                            style = MaterialTheme.typography.labelMedium,
                                            color = if (selected) PlayerColors.Bg else Color.White,
                                            textAlign = TextAlign.Center,
                                            modifier = Modifier
                                                .weight(1f)
                                                .clip(CircleShape)
                                                .background(if (selected) Color.White else PlayerColors.SurfaceElevated)
                                                .clickable {
                                                    if (mins == 0) PlayerService.instance?.cancelSleepTimer()
                                                    else PlayerService.instance?.startSleepTimer(mins)
                                                }
                                                .padding(vertical = 8.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                    item("pb_eq") {
                        GroupedSection {
                            SettingsNavRow(
                                icon = AppIcons.Sliders,
                                title = "System equalizer",
                                value = null,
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
                }

                SettingsPage.APPEARANCE -> {
                    item("ap_glass") {
                        GroupedSection(header = "Glass & motion") {
                            GroupedSwitchRow(
                                title = "Live blurred glass",
                                subtitle = "Real-time RenderEffect blur behind bars",
                                checked = liveBlurEnabled,
                                onCheckedChange = { GlassPrefs.setLiveBlurEnabled(it) },
                            )
                            GroupedDivider(indentStart = 16.dp)
                            GroupedSwitchRow(
                                title = "Performance mode",
                                subtitle = "Disable live video artwork for lower GPU load",
                                checked = perfMode,
                                onCheckedChange = { SettingsStore.setPerformanceModeEnabled(it) },
                            )
                        }
                    }
                    item("ap_bg") {
                        GroupedSection(header = "Now playing background") {
                            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    BackgroundStyle.entries.forEach { st ->
                                        val active = st == bgStyle
                                        Text(
                                            text = st.name.lowercase().replace('_', ' ').replaceFirstChar { it.uppercase() },
                                            style = MaterialTheme.typography.labelMedium,
                                            color = if (active) PlayerColors.Bg else Color.White,
                                            modifier = Modifier
                                                .clip(CircleShape)
                                                .background(if (active) Color.White else PlayerColors.SurfaceElevated)
                                                .clickable { SettingsStore.setBackgroundStyle(st) }
                                                .padding(horizontal = 12.dp, vertical = 8.dp),
                                        )
                                    }
                                }
                                MonoSliderRow("Blur", "%.1f".format(blurIntensity), blurIntensity, 0f..5f) {
                                    SettingsStore.setBlurIntensity(it)
                                }
                                MonoSliderRow("Speed", "%.1fx".format(animSpeed), animSpeed, 0.2f..2.5f) {
                                    SettingsStore.setBlurAnimationSpeed(it)
                                }
                            }
                        }
                    }
                    item("ap_motion") {
                        GroupedSection(header = "Motion artwork priority") {
                            MotionArtworkSource.entries.forEachIndexed { idx, src ->
                                val active = src == motionSource
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { SettingsStore.setMotionArtworkSource(src) }
                                        .padding(horizontal = 16.dp, vertical = 14.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        src.name.lowercase().replace('_', ' ').replaceFirstChar { it.uppercase() },
                                        style = MaterialTheme.typography.bodyLarge,
                                        color = if (active) Color.White else PlayerColors.TextSecondary,
                                    )
                                    if (active) Icon(AppIcons.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                                }
                                if (idx < MotionArtworkSource.entries.lastIndex) GroupedDivider(indentStart = 16.dp)
                            }
                        }
                    }
                    item("ap_extra") {
                        GroupedSection(header = "Accents") {
                            GroupedSwitchRow("Background in full-screen art", null, showBgInFullScreen) {
                                SettingsStore.setShowBackgroundInFullScreenArtwork(it)
                            }
                            GroupedDivider(indentStart = 16.dp)
                            GroupedSwitchRow("Adaptive artwork accent", null, adaptiveAccent) {
                                SettingsStore.setAdaptiveAccentEnabled(it)
                            }
                            GroupedDivider(indentStart = 16.dp)
                            GroupedSwitchRow("Color bloom", "Glow wash on song change", colorBloom) {
                                SettingsStore.setColorBloomEnabled(it)
                            }
                            if (colorBloom) {
                                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    MonoSliderRow("Intensity", "${(bloomIntensity * 100).toInt()}%", bloomIntensity, 0.2f..1f) {
                                        SettingsStore.setColorBloomIntensity(it)
                                    }
                                    MonoSliderRow("Speed", "%.1fx".format(bloomSpeed), bloomSpeed, 0.5f..2f) {
                                        SettingsStore.setColorBloomSpeed(it)
                                    }
                                    TextButton(onClick = { SettingsStore.resetBloomDefaults() }) {
                                        Text("Reset defaults", color = Color.White)
                                    }
                                }
                            }
                        }
                    }
                }

                SettingsPage.LYRICS -> {
                    item("ly_main") {
                        GroupedSection(header = "Display") {
                            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
                                MonoSliderRow("Font size", "${fontSize.toInt()} sp", fontSize, 20f..56f) {
                                    SettingsStore.setLyricsFontSize(it)
                                }
                            }
                            GroupedDivider(indentStart = 16.dp)
                            GroupedSwitchRow("Romanization", "Show transliterated lines", romanization) {
                                SettingsStore.setRomanizationEnabled(it)
                            }
                            GroupedDivider(indentStart = 16.dp)
                            GroupedSwitchRow("Up next outro", "Show next song in final 15s → 2s", upNextEnabled) {
                                SettingsStore.setUpNextEnabled(it)
                            }
                        }
                    }
                    item("ly_hap") {
                        GroupedSection(header = "Haptics") {
                            GroupedSwitchRow("Haptic lyrics", "Subtle pulse synced to vocals", hapticLyrics) {
                                SettingsStore.setHapticLyricsEnabled(it)
                            }
                            if (hapticLyrics) {
                                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
                                    MonoSliderRow("Intensity", "${(hapticIntensity * 100).toInt()}%", hapticIntensity, 0.1f..1f) {
                                        SettingsStore.setHapticIntensity(it)
                                    }
                                }
                                GroupedDivider(indentStart = 16.dp)
                                GroupedSwitchRow("Word-to-word haptics", null, wordHaptics) {
                                    SettingsStore.setWordToWordHapticsEnabled(it)
                                }
                            }
                        }
                    }
                }

                SettingsPage.STORAGE -> {
                    item("st_info") {
                        val dlBytes = downloads.sumOf { it.sizeBytes }
                        GroupedSection(header = "Usage") {
                            KeyValueRow("Lyrics & artwork cache", formatMbLocal(cacheBytes))
                            GroupedDivider(indentStart = 16.dp)
                            KeyValueRow("Offline downloads (${downloads.size})", formatMbLocal(dlBytes))
                        }
                    }
                    item("st_actions") {
                        Column(
                            modifier = Modifier.padding(horizontal = LayoutTokens.PageGutter),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            OutlinedButton(
                                onClick = {
                                    scope.launch(Dispatchers.IO) {
                                        context.cacheDir.listFiles()?.forEach { it.deleteRecursively() }
                                        cacheBytes = dirSize(context.cacheDir)
                                    }
                                    statusMsg = "Cache cleared."
                                },
                                shape = CircleShape,
                                modifier = Modifier.fillMaxWidth().height(46.dp),
                            ) { Text("Clear cache", color = Color.White) }
                            OutlinedButton(
                                onClick = {
                                    AppContainer.downloadManager.clearAll()
                                    statusMsg = "Downloads cleared."
                                },
                                shape = CircleShape,
                                modifier = Modifier.fillMaxWidth().height(46.dp),
                            ) { Text("Clear downloads", color = PlayerColors.Error) }
                            OutlinedButton(
                                onClick = {
                                    AppContainer.library.clearHistory()
                                    statusMsg = "Play history cleared."
                                },
                                shape = CircleShape,
                                modifier = Modifier.fillMaxWidth().height(46.dp),
                            ) { Text("Clear play history", color = PlayerColors.Error) }
                        }
                    }
                }

                SettingsPage.LOCAL -> {
                    if (!hasLocalPermission) {
                        item("loc_perm") {
                            GroupedSection(header = "Device audio") {
                                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                                    Text(
                                        "Allow access to play MP3, FLAC, M4A, Opus, OGG, and WAV files stored on your phone.",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = PlayerColors.TextSecondary,
                                    )
                                    Button(
                                        onClick = { permLauncher.launch(audioPermission) },
                                        shape = CircleShape,
                                        colors = ButtonDefaults.buttonColors(containerColor = PlayerColors.Primary, contentColor = PlayerColors.OnPrimary),
                                        modifier = Modifier.fillMaxWidth().height(46.dp),
                                    ) { Text("Allow audio access") }
                                }
                            }
                        }
                    } else {
                        item("loc_hdr") {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = LayoutTokens.PageGutter),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    if (scanningLocal) "Scanning…" else "${localTracks.size} tracks",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = PlayerColors.TextSecondary,
                                )
                                TextButton(onClick = {
                                    scanningLocal = true
                                    scope.launch {
                                        localTracks = LocalAudioScanner.scan(context)
                                        scanningLocal = false
                                    }
                                }) { Text("Rescan", color = Color.White) }
                            }
                        }
                        items(localTracks.size) { idx ->
                            TrackRow(
                                track = localTracks[idx],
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
private fun SettingsNavRow(
    icon: ImageVector,
    title: String,
    value: String?,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = PlayerColors.TextSecondary, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(16.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.bodyLarge,
            color = PlayerColors.TextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (!value.isNullOrBlank()) {
            Text(value, style = MaterialTheme.typography.bodyMedium, color = PlayerColors.TextSecondary)
            Spacer(Modifier.width(6.dp))
        }
        Icon(AppIcons.ChevronRight, contentDescription = null, tint = PlayerColors.TextMuted, modifier = Modifier.size(18.dp))
    }
}

@Composable
private fun GroupedSwitchRow(
    title: String,
    subtitle: String?,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, color = PlayerColors.TextPrimary)
            if (!subtitle.isNullOrBlank()) {
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = PlayerColors.TextSecondary)
            }
        }
        MonochromeSwitch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun KeyValueRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.bodyLarge, color = PlayerColors.TextPrimary)
        Text(value, style = MaterialTheme.typography.bodyMedium, color = PlayerColors.TextSecondary)
    }
}

@Composable
private fun MonoSliderRow(
    title: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit,
) {
    Column {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(title, style = MaterialTheme.typography.bodyMedium, color = PlayerColors.TextPrimary)
            Text(valueText, style = MaterialTheme.typography.bodySmall, color = PlayerColors.TextSecondary)
        }
        Slider(
            value = value,
            onValueChange = onValueChange,
            valueRange = range,
            colors = SliderDefaults.colors(
                thumbColor = Color.White,
                activeTrackColor = Color.White,
                inactiveTrackColor = PlayerColors.Outline,
            ),
        )
    }
}

private fun dirSize(dir: File?): Long {
    if (dir == null || !dir.exists()) return 0L
    var sum = 0L
    dir.walkTopDown().filter { it.isFile }.forEach { sum += it.length() }
    return sum
}

private fun formatMbLocal(bytes: Long): String = "%.1f MB".format(bytes / (1024.0 * 1024.0))
