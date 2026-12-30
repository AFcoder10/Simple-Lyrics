package com.lyrq.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lyrq.app.data.ArtworkRepository
import com.lyrq.app.core.HapticsHelper
import com.lyrq.app.data.BackgroundStyle
import com.lyrq.app.data.CacheBreakdown
import com.lyrq.app.data.MotionArtworkSource
import com.lyrq.app.data.CacheIndexEntry
import com.lyrq.app.data.CacheManager
import com.lyrq.app.data.LyricsRepository
import com.lyrq.app.data.SettingsStore
import com.lyrq.app.data.providers.LyricsProviderCatalog
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.roundToInt

private val SettingsSurface = Color(0xFF0A0A0A)
private val SettingsCard = Color(0xFF161618)
private val SettingsAccent = Color(0xFF1DB954)
private val SettingsDivider = Color.White.copy(alpha = 0.08f)
private val SettingsBorder = Color.White.copy(alpha = 0.08f)
private val SettingsDestructive = Color(0xFFFF5252)

private val AccentPurple = Color(0xFFAB7DF8)
private val AccentPink = Color(0xFFFF5E7E)
private val AccentCyan = Color(0xFF4CC9F0)
private val AccentAmber = Color(0xFFFFB74D)
private val AccentTeal = Color(0xFF2EC4B6)

private enum class SettingsPage(val title: String) {
    Main("Settings"),
    Appearance("Appearance"),
    Background("Background Style"),
    MotionArtwork("Motion Artwork"),
    Immersive("Effects & Motion"),
    Bloom("Color Bloom"),
    Lyrics("Lyrics"),
    TimingSync("Timing & Sync"),
    LyricsSources("Lyrics Sources"),
    Haptics("Haptics"),
    DisplayPerf("Display & Performance"),
    Storage("Storage & Cache"),
    CacheBrowser("Cached Songs"),
}

private enum class BadgeIcon {
    Palette,
    Lyrics,
    Motion,
    Haptics,
    Storage,
    Wallpaper,
    AnimatedArt,
    Layers,
    Bolt,
    Blur,
    Speed,
    Grain,
    Contrast,
    Brightness,
    FontSize,
    Translate,
    Reset,
    Folder,
    Trash,
    WordPulse,
    Intensity,
    Sparkle,
}

@Composable
fun SettingsScreen(onBack: () -> Unit) {
    var page by remember { mutableStateOf(SettingsPage.Main) }

    val navigateBack: () -> Unit = {
        page = when (page) {
            SettingsPage.Main -> {
                onBack()
                SettingsPage.Main
            }
            SettingsPage.Background, SettingsPage.MotionArtwork -> SettingsPage.Appearance
            SettingsPage.Bloom -> SettingsPage.Immersive
            SettingsPage.TimingSync, SettingsPage.LyricsSources -> SettingsPage.Lyrics
            SettingsPage.CacheBrowser -> SettingsPage.Storage
            else -> SettingsPage.Main
        }
    }

    BackHandler(enabled = true) { navigateBack() }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(SettingsSurface)
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        SettingsTopBar(
            title = page.title,
            isRoot = page == SettingsPage.Main,
            onBack = navigateBack,
        )

        AnimatedContent(
            targetState = page,
            modifier = Modifier.weight(1f),
            transitionSpec = {
                val forward = targetState.ordinal > initialState.ordinal
                val slideIn = slideInHorizontally(tween(220)) { if (forward) it / 6 else -it / 6 }
                val slideOut = slideOutHorizontally(tween(180)) { if (forward) -it / 8 else it / 8 }
                (fadeIn(tween(220)) + slideIn) togetherWith (fadeOut(tween(160)) + slideOut)
            },
            label = "settings_nav",
        ) { current ->
            when (current) {
                SettingsPage.Main -> SettingsMainPage(onNavigate = { page = it })
                SettingsPage.Appearance -> AppearanceSettingsPage(
                    onOpenBackground = { page = SettingsPage.Background },
                    onOpenMotionArtwork = { page = SettingsPage.MotionArtwork },
                )
                SettingsPage.Background -> BackgroundSettingsPage()
                SettingsPage.MotionArtwork -> MotionArtworkSettingsPage()
                SettingsPage.Immersive -> ImmersiveSettingsPage(
                    onOpenBloom = { page = SettingsPage.Bloom },
                )
                SettingsPage.Bloom -> BloomSettingsPage()
                SettingsPage.Lyrics -> LyricsSettingsPage(
                    onOpenTimingSync = { page = SettingsPage.TimingSync },
                    onOpenSources = { page = SettingsPage.LyricsSources },
                )
                SettingsPage.TimingSync -> TimingSyncSettingsPage()
                SettingsPage.LyricsSources -> LyricsSourcesSettingsPage()
                SettingsPage.Haptics -> HapticsSettingsPage()
                SettingsPage.DisplayPerf -> DisplayPerformanceSettingsPage()
                SettingsPage.Storage -> StorageSettingsPage(
                    onOpenCacheBrowser = { page = SettingsPage.CacheBrowser },
                )
                SettingsPage.CacheBrowser -> CacheBrowserPage()
            }
        }
    }
}

@Composable
private fun SettingsTopBar(
    title: String,
    isRoot: Boolean,
    onBack: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (!isRoot) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onBack),
                contentAlignment = Alignment.Center,
            ) {
                BackChevronIcon(color = Color.White.copy(alpha = 0.78f))
            }
            Spacer(Modifier.width(4.dp))
        } else {
            Spacer(Modifier.width(8.dp))
        }

        Text(
            text = title,
            fontFamily = DisplayFont,
            fontWeight = FontWeight.Bold,
            fontSize = if (isRoot) 24.sp else 20.sp,
            letterSpacing = (-0.3).sp,
            color = Color.White,
            modifier = Modifier.weight(1f),
        )

        if (isRoot) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = 0.08f))
                    .clickable(onClick = onBack),
                contentAlignment = Alignment.Center,
            ) {
                CloseIcon(color = Color.White.copy(alpha = 0.75f))
            }
            Spacer(Modifier.width(6.dp))
        }
    }
}

@Composable
private fun SettingsMainPage(onNavigate: (SettingsPage) -> Unit) {
    val bgStyle by SettingsStore.backgroundStyle.collectAsState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 6.dp),
    ) {
        SettingsSectionHeader("Experience")
        SettingsCardGroup {
            SettingsNavRow(
                title = "Appearance",
                subtitle = "${bgStyle.label()} · Artwork & accent",
                icon = BadgeIcon.Palette,
                iconColor = AccentPurple,
                onClick = { onNavigate(SettingsPage.Appearance) },
            )
            GroupDivider()
            SettingsNavRow(
                title = "Effects & Motion",
                subtitle = "Color Bloom, 3D parallax & Up Next",
                icon = BadgeIcon.Motion,
                iconColor = AccentCyan,
                onClick = { onNavigate(SettingsPage.Immersive) },
            )
            GroupDivider()
            SettingsNavRow(
                title = "Lyrics",
                subtitle = "Display, timing sync & sources",
                icon = BadgeIcon.Lyrics,
                iconColor = AccentPink,
                onClick = { onNavigate(SettingsPage.Lyrics) },
            )
            GroupDivider()
            SettingsNavRow(
                title = "Haptics",
                subtitle = "Intensity and word-level vibrations",
                icon = BadgeIcon.Haptics,
                iconColor = AccentAmber,
                onClick = { onNavigate(SettingsPage.Haptics) },
            )
        }

        SettingsSectionHeader("System")
        SettingsCardGroup {
            SettingsNavRow(
                title = "Display & Performance",
                subtitle = "Keep awake & battery saver mode",
                icon = BadgeIcon.Bolt,
                iconColor = AccentAmber,
                onClick = { onNavigate(SettingsPage.DisplayPerf) },
            )
            GroupDivider()
            SettingsNavRow(
                title = "Storage & Cache",
                subtitle = "Manage saved lyrics and artwork",
                icon = BadgeIcon.Storage,
                iconColor = AccentTeal,
                onClick = { onNavigate(SettingsPage.Storage) },
            )
        }

        Spacer(Modifier.height(12.dp))
        Text(
            text = "Lyrq",
            fontFamily = DisplayFont,
            fontWeight = FontWeight.Medium,
            fontSize = 12.sp,
            color = Color.White.copy(alpha = 0.25f),
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun AppearanceSettingsPage(
    onOpenBackground: () -> Unit,
    onOpenMotionArtwork: () -> Unit,
) {
    val bgStyle by SettingsStore.backgroundStyle.collectAsState()
    val motionSource by SettingsStore.motionArtworkSource.collectAsState()
    val showBgFullScreen by SettingsStore.showBackgroundInFullScreenArtwork.collectAsState()
    val adaptiveAccent by SettingsStore.adaptiveAccentEnabled.collectAsState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 6.dp),
    ) {
        SettingsSectionHeader("Background & Artwork")
        SettingsCardGroup {
            SettingsNavRow(
                title = "Background Style",
                subtitle = "Customize the lyrics background atmosphere",
                icon = BadgeIcon.Wallpaper,
                iconColor = AccentPurple,
                trailingText = bgStyle.label(),
                onClick = onOpenBackground,
            )
            GroupDivider()
            SettingsNavRow(
                title = "Motion Artwork",
                subtitle = "Apple animated art and Spotify Canvas priority",
                icon = BadgeIcon.AnimatedArt,
                iconColor = AccentPink,
                trailingText = motionSource.label(),
                onClick = onOpenMotionArtwork,
            )
            GroupDivider()
            SettingsToggleRow(
                title = "Full-Screen Background",
                subtitle = "Show ambient background behind full-screen artwork",
                icon = BadgeIcon.Layers,
                iconColor = AccentCyan,
                checked = showBgFullScreen,
                onCheckedChange = SettingsStore::setShowBackgroundInFullScreenArtwork,
            )
            GroupDivider()
            SettingsToggleRow(
                title = "Adaptive Artwork Accent",
                subtitle = "Subtly tint progress bar, countdown dots & Up Next",
                icon = BadgeIcon.Palette,
                iconColor = AccentPurple,
                checked = adaptiveAccent,
                onCheckedChange = SettingsStore::setAdaptiveAccentEnabled,
            )
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun BackgroundSettingsPage() {
    val currentStyle by SettingsStore.backgroundStyle.collectAsState()
    val blurIntensity by SettingsStore.blurIntensity.collectAsState()
    val animationSpeed by SettingsStore.blurAnimationSpeed.collectAsState()
    val grainIntensity by SettingsStore.grainIntensity.collectAsState()
    val staticVibrancy by SettingsStore.staticVibrancy.collectAsState()
    val staticContrast by SettingsStore.staticContrast.collectAsState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 6.dp),
    ) {
        SettingsSectionHeader("Select Style")
        SettingsCardGroup {
            BackgroundStyle.entries.forEachIndexed { index, style ->
                StyleOptionRow(
                    style = style,
                    selected = style == currentStyle,
                    onClick = { SettingsStore.setBackgroundStyle(style) },
                )
                if (index < BackgroundStyle.entries.lastIndex) {
                    GroupDivider()
                }
            }
        }

        AnimatedContent(
            targetState = currentStyle,
            transitionSpec = { fadeIn(tween(180)) togetherWith fadeOut(tween(140)) },
            label = "bg_style_options",
        ) { style ->
            Column {
                when (style) {
                    BackgroundStyle.SPINNING_BLUR -> {
                        SettingsSectionHeader("Dynamic Blur Settings")
                        SettingsCardGroup {
                            SettingsSliderRow(
                                label = "Blur Intensity",
                                icon = BadgeIcon.Blur,
                                iconColor = AccentPurple,
                                value = blurIntensity,
                                valueRange = 0f..80f,
                                formattedValue = String.format(Locale.US, "%.1f", blurIntensity),
                                onValueChange = SettingsStore::setBlurIntensity,
                            )
                            GroupDivider()
                            SettingsSliderRow(
                                label = "Animation Speed",
                                icon = BadgeIcon.Speed,
                                iconColor = AccentCyan,
                                value = animationSpeed,
                                valueRange = 0.2f..3.0f,
                                formattedValue = String.format(Locale.US, "%.1fx", animationSpeed),
                                onValueChange = SettingsStore::setBlurAnimationSpeed,
                            )
                            GroupDivider()
                            ResetDefaultsRow {
                                SettingsStore.setBlurIntensity(3.0f)
                                SettingsStore.setBlurAnimationSpeed(1f)
                            }
                        }
                    }

                    BackgroundStyle.ACRYLIC -> {
                        SettingsSectionHeader("Acrylic Texture Settings")
                        SettingsCardGroup {
                            SettingsSliderRow(
                                label = "Grain Intensity",
                                icon = BadgeIcon.Grain,
                                iconColor = AccentCyan,
                                value = grainIntensity,
                                valueRange = 0f..0.15f,
                                formattedValue = String.format(Locale.US, "%.2f", grainIntensity),
                                onValueChange = SettingsStore::setGrainIntensity,
                            )
                            GroupDivider()
                            ResetDefaultsRow {
                                SettingsStore.setGrainIntensity(0.04f)
                            }
                        }
                    }

                    BackgroundStyle.STATIC_COLOR -> {
                        SettingsSectionHeader("Static Color Settings")
                        SettingsCardGroup {
                            SettingsSliderRow(
                                label = "Vibrancy",
                                icon = BadgeIcon.Contrast,
                                iconColor = AccentPink,
                                value = staticVibrancy,
                                valueRange = 0f..3.0f,
                                formattedValue = String.format(Locale.US, "%.1fx", staticVibrancy),
                                onValueChange = SettingsStore::setStaticVibrancy,
                            )
                            GroupDivider()
                            SettingsSliderRow(
                                label = "Contrast",
                                icon = BadgeIcon.Brightness,
                                iconColor = AccentAmber,
                                value = staticContrast,
                                valueRange = 0.2f..2.5f,
                                formattedValue = String.format(Locale.US, "%.1fx", staticContrast),
                                onValueChange = SettingsStore::setStaticContrast,
                            )
                            GroupDivider()
                            ResetDefaultsRow {
                                SettingsStore.setStaticVibrancy(1.8f)
                                SettingsStore.setStaticContrast(1f)
                            }
                        }
                    }
                }
            }
        }

        SettingsInfoNote(
            "Each style adapts brightness automatically to the current cover to keep lyrics readable.",
        )
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun LyricsSettingsPage(
    onOpenTimingSync: () -> Unit,
    onOpenSources: () -> Unit,
) {
    val fontSize by SettingsStore.lyricsFontSize.collectAsState()
    val offsetMs by SettingsStore.lyricsOffsetMs.collectAsState()
    val playerOffsetMs by SettingsStore.playerOffsetMs.collectAsState()
    val activeOutput by SettingsStore.activeAudioOutputLabel.collectAsState()
    val activePlayer by SettingsStore.activePlayerLabel.collectAsState()
    val romanization by SettingsStore.romanizationEnabled.collectAsState()
    val providerOrder by SettingsStore.providerOrder.collectAsState()
    val disabledProviders by SettingsStore.disabledProviders.collectAsState()
    val enabledCount = providerOrder.count { it !in disabledProviders }
    val totalOffsetMs = offsetMs + playerOffsetMs
    val offsetLabel = if (totalOffsetMs > 0) "+$totalOffsetMs ms" else "$totalOffsetMs ms"
    val syncSubtitle = if (playerOffsetMs != 0 && activePlayer != "No Player Active") {
        "$activeOutput + $activePlayer"
    } else {
        "Saved automatically for $activeOutput"
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 6.dp),
    ) {
        SettingsSectionHeader("Preview")
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 18.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(
                    Brush.linearGradient(
                        listOf(
                            AccentPink.copy(alpha = 0.14f),
                            AccentCyan.copy(alpha = 0.08f),
                            Color.White.copy(alpha = 0.04f),
                        ),
                    ),
                )
                .border(1.dp, SettingsBorder, RoundedCornerShape(16.dp))
                .padding(horizontal = 20.dp, vertical = 18.dp),
        ) {
            Column {
                Text(
                    text = "Dancing in the ambient glow",
                    fontFamily = HeavyFont,
                    fontWeight = FontWeight.Black,
                    fontSize = (fontSize * 0.68f).coerceIn(16f, 34f).sp,
                    letterSpacing = (-0.5).sp,
                    color = Color.White,
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "Every word lands right on beat",
                    fontFamily = HeavyFont,
                    fontWeight = FontWeight.Black,
                    fontSize = (fontSize * 0.64f).coerceIn(15f, 32f).sp,
                    letterSpacing = (-0.5).sp,
                    color = Color.White.copy(alpha = 0.34f),
                )
            }
        }

        SettingsSectionHeader("Display & Language")
        SettingsCardGroup {
            SettingsSliderRow(
                label = "Font Size",
                icon = BadgeIcon.FontSize,
                iconColor = AccentPink,
                value = fontSize,
                valueRange = 20f..60f,
                formattedValue = "${fontSize.roundToInt()} sp",
                onValueChange = { SettingsStore.setLyricsFontSize(it.roundToInt().toFloat()) },
            )
            GroupDivider()
            SettingsToggleRow(
                title = "Romanization",
                subtitle = "Show transliterated lyrics when available",
                icon = BadgeIcon.Translate,
                iconColor = AccentCyan,
                checked = romanization,
                onCheckedChange = SettingsStore::setRomanizationEnabled,
            )
        }

        SettingsSectionHeader("Sync & Sources")
        SettingsCardGroup {
            SettingsNavRow(
                title = "Timing & Sync",
                subtitle = syncSubtitle,
                icon = BadgeIcon.Speed,
                iconColor = AccentAmber,
                trailingText = offsetLabel,
                onClick = onOpenTimingSync,
            )
            GroupDivider()
            SettingsNavRow(
                title = "Lyrics Sources",
                subtitle = "$enabledCount of ${providerOrder.size} sources enabled",
                icon = BadgeIcon.Layers,
                iconColor = AccentPurple,
                onClick = onOpenSources,
            )
        }

        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun TimingSyncSettingsPage() {
    val offsetMs by SettingsStore.lyricsOffsetMs.collectAsState()
    val playerOffsetMs by SettingsStore.playerOffsetMs.collectAsState()
    val activeOutput by SettingsStore.activeAudioOutputLabel.collectAsState()
    val activePlayerPkg by SettingsStore.activePlayerPackage.collectAsState()
    val activePlayerLabel by SettingsStore.activePlayerLabel.collectAsState()
    val clampedOffset = offsetMs.coerceIn(-1000, 1000)
    val clampedPlayerOffset = playerOffsetMs.coerceIn(-1000, 1000)
    val offsetLabel = if (offsetMs > 0) "+$offsetMs ms" else "$offsetMs ms"
    val playerOffsetLabel = if (playerOffsetMs > 0) "+$playerOffsetMs ms" else "$playerOffsetMs ms"
    val hasPlayer = activePlayerPkg.isNotBlank()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 6.dp),
    ) {
        SettingsSectionHeader("Per-Device Timing Offset")
        Text(
            text = "Saved automatically for $activeOutput",
            fontFamily = InterFont,
            fontSize = 12.sp,
            color = Color.White.copy(alpha = 0.48f),
            modifier = Modifier.padding(start = 4.dp, bottom = 8.dp),
        )
        SettingsCardGroup {
            SettingsSliderRow(
                label = "Device Offset",
                icon = BadgeIcon.Speed,
                iconColor = AccentAmber,
                value = clampedOffset.toFloat(),
                valueRange = -1000f..1000f,
                steps = 39,
                badgeWidth = 76.dp,
                formattedValue = offsetLabel,
                onValueChange = { raw ->
                    val snapped = ((raw / 50f).roundToInt() * 50).coerceIn(-1000, 1000)
                    SettingsStore.setLyricsOffsetMs(snapped)
                },
            )
            GroupDivider()
            val canReset = offsetMs != 0
            SettingsActionRow(
                title = "Reset Device Offset",
                subtitle = if (canReset) "Restore 0 ms for $activeOutput" else "Already at 0 ms for $activeOutput",
                icon = BadgeIcon.Reset,
                iconColor = Color.White,
                enabled = canReset,
                onClick = { SettingsStore.setLyricsOffsetMs(0) },
            )
        }

        Spacer(Modifier.height(14.dp))
        SettingsSectionHeader("Per-Player Timing Offset")
        Text(
            text = if (hasPlayer) "Saved automatically for $activePlayerLabel" else "Start playing music in any app to tune it",
            fontFamily = InterFont,
            fontSize = 12.sp,
            color = Color.White.copy(alpha = 0.48f),
            modifier = Modifier.padding(start = 4.dp, bottom = 8.dp),
        )
        SettingsCardGroup {
            SettingsSliderRow(
                label = "Player Offset",
                icon = BadgeIcon.Speed,
                iconColor = AccentCyan,
                value = clampedPlayerOffset.toFloat(),
                valueRange = -1000f..1000f,
                steps = 79,
                badgeWidth = 76.dp,
                formattedValue = playerOffsetLabel,
                onValueChange = { raw ->
                    if (!hasPlayer) return@SettingsSliderRow
                    val snapped = ((raw / 25f).roundToInt() * 25).coerceIn(-1000, 1000)
                    SettingsStore.setPlayerOffsetMs(snapped)
                },
            )
            GroupDivider()
            val canResetPlayer = hasPlayer && playerOffsetMs != 0
            SettingsActionRow(
                title = "Reset Player Offset",
                subtitle = when {
                    !hasPlayer -> "No active player detected"
                    canResetPlayer -> "Restore 0 ms for $activePlayerLabel"
                    else -> "Already at 0 ms for $activePlayerLabel"
                },
                icon = BadgeIcon.Reset,
                iconColor = Color.White,
                enabled = canResetPlayer,
                onClick = { SettingsStore.setPlayerOffsetMs(0) },
            )
        }
        SettingsInfoNote(
            "Both offsets stack automatically (Device + Player). Use positive values (+ms) to make lyrics appear earlier, negative (-ms) for later.",
        )
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun LyricsSourcesSettingsPage() {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 6.dp),
    ) {
        LyricsSourcesSection()
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun LyricsSourcesSection() {
    val providerOrder by SettingsStore.providerOrder.collectAsState()
    val disabledProviders by SettingsStore.disabledProviders.collectAsState()

    SettingsSectionHeader("Lyrics Sources (Fallback Order)")
    Text(
        text = "Tried from top to bottom. If a source misses or fails, the next enabled one is used.",
        fontFamily = InterFont,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        color = Color.White.copy(alpha = 0.45f),
        modifier = Modifier.padding(start = 4.dp, end = 4.dp, bottom = 10.dp),
    )

    SettingsCardGroup {
        providerOrder.forEachIndexed { index, id ->
            val meta = LyricsProviderCatalog.metaOf(id) ?: return@forEachIndexed
            val enabled = id !in disabledProviders
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(26.dp)
                        .clip(CircleShape)
                        .background(
                            if (enabled) SettingsAccent.copy(alpha = 0.22f)
                            else Color.White.copy(alpha = 0.06f),
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "${index + 1}",
                        fontFamily = InterFont,
                        fontWeight = FontWeight.Bold,
                        fontSize = 11.sp,
                        color = if (enabled) SettingsAccent else Color.White.copy(alpha = 0.4f),
                    )
                }

                Spacer(Modifier.width(10.dp))

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .alpha(if (enabled) 1f else 0.45f),
                ) {
                    Text(
                        text = meta.displayName,
                        fontFamily = DisplayFont,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 15.sp,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = meta.formats,
                        fontFamily = InterFont,
                        fontSize = 11.sp,
                        color = Color.White.copy(alpha = 0.52f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                Spacer(Modifier.width(6.dp))

                // Move up
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color.White.copy(alpha = if (index > 0) 0.08f else 0.03f))
                        .clickable(enabled = index > 0) {
                            val next = providerOrder.toMutableList()
                            val item = next.removeAt(index)
                            next.add(index - 1, item)
                            SettingsStore.setProviderOrder(next)
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "▲",
                        fontSize = 10.sp,
                        color = Color.White.copy(alpha = if (index > 0) 0.85f else 0.2f),
                    )
                }

                Spacer(Modifier.width(4.dp))

                // Move down
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color.White.copy(alpha = if (index < providerOrder.lastIndex) 0.08f else 0.03f))
                        .clickable(enabled = index < providerOrder.lastIndex) {
                            val next = providerOrder.toMutableList()
                            val item = next.removeAt(index)
                            next.add(index + 1, item)
                            SettingsStore.setProviderOrder(next)
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "▼",
                        fontSize = 10.sp,
                        color = Color.White.copy(alpha = if (index < providerOrder.lastIndex) 0.85f else 0.2f),
                    )
                }

                Spacer(Modifier.width(8.dp))

                Switch(
                    checked = enabled,
                    onCheckedChange = { SettingsStore.setProviderEnabled(id, it) },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color.White,
                        checkedTrackColor = SettingsAccent,
                        uncheckedThumbColor = Color.White.copy(alpha = 0.7f),
                        uncheckedTrackColor = Color.White.copy(alpha = 0.14f),
                    ),
                )
            }
            GroupDivider()
        }

        val isDefault = providerOrder == SettingsStore.defaultProviderOrder &&
            disabledProviders == SettingsStore.defaultDisabledProviders
        SettingsActionRow(
            title = "Reset Default Order",
            subtitle = if (isDefault) "Using recommended order" else "Restore default priority & toggles",
            icon = BadgeIcon.Reset,
            iconColor = Color.White,
            enabled = !isDefault,
            onClick = { SettingsStore.resetProviderDefaults() },
        )
    }
}

@Composable
private fun HapticsSettingsPage() {
    val context = LocalContext.current
    val enabled by SettingsStore.hapticLyricsEnabled.collectAsState()
    val intensity by SettingsStore.hapticIntensity.collectAsState()
    val wordToWord by SettingsStore.wordToWordHapticsEnabled.collectAsState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 6.dp),
    ) {
        SettingsSectionHeader("Tactile Feedback")
        SettingsCardGroup {
            SettingsToggleRow(
                title = "Haptic Lyrics",
                subtitle = "Feel the rhythm through subtle vibrations",
                icon = BadgeIcon.Haptics,
                iconColor = AccentAmber,
                checked = enabled,
                onCheckedChange = { next ->
                    SettingsStore.setHapticLyricsEnabled(next)
                    if (next) HapticsHelper.previewTick(context, intensity)
                },
            )
            AnimatedVisibility(
                visible = enabled,
                enter = expandVertically(tween(220)) + fadeIn(tween(220)),
                exit = shrinkVertically(tween(180)) + fadeOut(tween(160)),
            ) {
                Column {
                    GroupDivider()
                    SettingsSliderRow(
                        label = "Haptic Intensity",
                        icon = BadgeIcon.Intensity,
                        iconColor = AccentCyan,
                        value = intensity,
                        valueRange = 0f..1f,
                        formattedValue = "${(intensity * 100).roundToInt()}%",
                        onValueChange = SettingsStore::setHapticIntensity,
                        onValueChangeFinished = { HapticsHelper.previewTick(context, intensity) },
                    )
                    GroupDivider()
                    SettingsToggleRow(
                        title = "Word-to-Word Haptics",
                        subtitle = "Pulse gently for each individual word",
                        icon = BadgeIcon.WordPulse,
                        iconColor = AccentPink,
                        checked = wordToWord,
                        onCheckedChange = SettingsStore::setWordToWordHapticsEnabled,
                    )
                }
            }
        }

        SettingsInfoNote(
            "Also adds subtle ticks while scrolling through synced lyric lines.",
        )
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun ImmersiveSettingsPage(onOpenBloom: () -> Unit) {
    val enabled by SettingsStore.parallaxEnabled.collectAsState()
    val strength by SettingsStore.parallaxStrength.collectAsState()
    val colorBloom by SettingsStore.colorBloomEnabled.collectAsState()
    val upNextEnabled by SettingsStore.upNextEnabled.collectAsState()
    val perfMode by SettingsStore.performanceModeEnabled.collectAsState()

    val strengthLabel = when {
        strength < 0.82f -> "Subtle"
        strength > 1.18f -> "Strong"
        else -> "Medium"
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 6.dp),
    ) {
        SettingsSectionHeader("Transitions & Highlights")
        SettingsCardGroup {
            SettingsNavRow(
                title = "Color Bloom",
                subtitle = "Radial color wash when a new song starts",
                icon = BadgeIcon.Sparkle,
                iconColor = AccentPink,
                trailingText = if (colorBloom) "On" else "Off",
                onClick = onOpenBloom,
            )
            GroupDivider()
            SettingsToggleRow(
                title = "Up Next Preview",
                subtitle = "Show upcoming track during the last 15 seconds",
                icon = BadgeIcon.AnimatedArt,
                iconColor = AccentTeal,
                checked = upNextEnabled,
                onCheckedChange = SettingsStore::setUpNextEnabled,
            )
        }

        SettingsSectionHeader("Motion & Depth")
        SettingsCardGroup {
            SettingsToggleRow(
                title = "3D Parallax",
                subtitle = "Smooth floating depth reacting to device tilt",
                icon = BadgeIcon.Motion,
                iconColor = AccentCyan,
                checked = enabled,
                onCheckedChange = SettingsStore::setParallaxEnabled,
            )
            AnimatedVisibility(
                visible = enabled,
                enter = expandVertically(tween(220)) + fadeIn(tween(220)),
                exit = shrinkVertically(tween(180)) + fadeOut(tween(160)),
            ) {
                Column {
                    GroupDivider()
                    SettingsSliderRow(
                        label = "Parallax Strength",
                        icon = BadgeIcon.Speed,
                        iconColor = AccentPurple,
                        value = strength,
                        valueRange = 0.6f..1.4f,
                        steps = 7,
                        badgeWidth = 76.dp,
                        formattedValue = strengthLabel,
                        onValueChange = SettingsStore::setParallaxStrength,
                    )
                }
            }
        }

        SettingsInfoNote(
            if (perfMode) {
                "Effects are paused while Performance Mode is enabled in Display & Performance."
            } else {
                "Tilts the lyrics plane gently in 3D space using your device's motion sensors."
            },
        )
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun BloomSettingsPage() {
    val enabled by SettingsStore.colorBloomEnabled.collectAsState()
    val intensity by SettingsStore.colorBloomIntensity.collectAsState()
    val speed by SettingsStore.colorBloomSpeed.collectAsState()
    val scope = rememberCoroutineScope()
    val previewProgress = remember { Animatable(1f) }
    val speedLabel = when {
        speed < 0.80f -> "Slow"
        speed > 1.35f -> "Fast"
        else -> "Medium"
    }
    val durationMs = (1350f / speed.coerceIn(0.5f, 2.0f)).toInt().coerceIn(500, 3000)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 6.dp),
    ) {
        SettingsSectionHeader("Live Preview")
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(104.dp)
                .padding(bottom = 14.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(Color(0xFF14141A))
                .border(1.dp, SettingsBorder, RoundedCornerShape(16.dp))
                .clickable {
                    scope.launch {
                        previewProgress.snapTo(0f)
                        previewProgress.animateTo(
                            targetValue = 1f,
                            animationSpec = tween(
                                durationMillis = durationMs,
                                easing = CubicBezierEasing(0.18f, 0.9f, 0.30f, 1f),
                            ),
                        )
                    }
                },
            contentAlignment = Alignment.Center,
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val t = previewProgress.value
                if (t < 0.999f) {
                    val env = kotlin.math.sin(Math.PI * t).toFloat().coerceIn(0f, 1f)
                    val alpha = env * intensity.coerceIn(0.20f, 1.0f)
                    val maxDim = maxOf(size.width, size.height)
                    val radius = maxDim * (0.12f + 1.18f * t)
                    drawRect(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                AccentPink.copy(alpha = alpha),
                                AccentPurple.copy(alpha = alpha * 0.62f),
                                Color.Transparent,
                            ),
                            center = Offset(size.width * 0.5f, size.height * 0.48f),
                            radius = radius.coerceAtLeast(1f),
                        ),
                    )
                }
            }
            Text(
                text = "Tap to preview bloom",
                fontFamily = InterFont,
                fontWeight = FontWeight.Medium,
                fontSize = 13.sp,
                color = Color.White.copy(alpha = 0.65f),
            )
        }

        SettingsSectionHeader("Bloom Settings")
        SettingsCardGroup {
            SettingsToggleRow(
                title = "Song-Change Color Bloom",
                subtitle = "Expand a vibrant color wash when a new song starts",
                icon = BadgeIcon.Sparkle,
                iconColor = AccentPink,
                checked = enabled,
                onCheckedChange = SettingsStore::setColorBloomEnabled,
            )
            GroupDivider()
            SettingsSliderRow(
                label = "Bloom Intensity",
                icon = BadgeIcon.Brightness,
                iconColor = AccentPurple,
                value = intensity,
                valueRange = 0.20f..1.0f,
                badgeWidth = 62.dp,
                formattedValue = "${(intensity * 100f).roundToInt()}%",
                onValueChange = SettingsStore::setColorBloomIntensity,
            )
            GroupDivider()
            SettingsSliderRow(
                label = "Bloom Speed",
                icon = BadgeIcon.Speed,
                iconColor = AccentCyan,
                value = speed,
                valueRange = 0.5f..2.0f,
                badgeWidth = 72.dp,
                formattedValue = speedLabel,
                onValueChange = SettingsStore::setColorBloomSpeed,
            )
            GroupDivider()
            val isDefault = kotlin.math.abs(intensity - 0.70f) < 0.01f && kotlin.math.abs(speed - 1.0f) < 0.01f
            SettingsActionRow(
                title = "Reset Bloom Defaults",
                subtitle = if (isDefault) "Already at 70% · Medium" else "Restore 70% intensity & Medium speed",
                icon = BadgeIcon.Reset,
                iconColor = Color.White,
                enabled = !isDefault,
                onClick = SettingsStore::resetBloomDefaults,
            )
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun DisplayPerformanceSettingsPage() {
    val keepScreenOn by SettingsStore.keepScreenOnEnabled.collectAsState()
    val perfMode by SettingsStore.performanceModeEnabled.collectAsState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 6.dp),
    ) {
        SettingsSectionHeader("Display")
        SettingsCardGroup {
            SettingsToggleRow(
                title = "Keep Screen Awake",
                subtitle = "Prevent screen timeout while Lyrq is open",
                icon = BadgeIcon.Sparkle,
                iconColor = AccentAmber,
                checked = keepScreenOn,
                onCheckedChange = SettingsStore::setKeepScreenOnEnabled,
            )
        }

        SettingsSectionHeader("Performance")
        SettingsCardGroup {
            SettingsToggleRow(
                title = "Performance Mode",
                subtitle = "Use static backdrop & simplify fades to save battery",
                icon = BadgeIcon.Bolt,
                iconColor = AccentAmber,
                checked = perfMode,
                onCheckedChange = SettingsStore::setPerformanceModeEnabled,
            )
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun StorageSettingsPage(onOpenCacheBrowser: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var breakdown by remember { mutableStateOf<CacheBreakdown?>(null) }
    var songCount by remember { mutableStateOf(0) }
    var showConfirmDialog by remember { mutableStateOf(false) }

    suspend fun refreshStats() {
        breakdown = CacheManager.getCacheBreakdown(context)
        songCount = CacheManager.getIndex(context).size
    }

    LaunchedEffect(Unit) { refreshStats() }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 6.dp),
    ) {
        SettingsSectionHeader("Cache Breakdown")
        SettingsCardGroup {
            val stats = breakdown
            CacheStatRow(label = "Lyrics", value = stats?.let { formatBytes(it.lyricsBytes) } ?: "…")
            GroupDivider(indent = 16.dp)
            CacheStatRow(label = "Artwork Images", value = stats?.let { formatBytes(it.artworkImagesBytes) } ?: "…")
            GroupDivider(indent = 16.dp)
            CacheStatRow(label = "Live Artwork Links", value = stats?.let { formatBytes(it.liveArtworkLinkBytes) } ?: "…")
            GroupDivider(indent = 16.dp)
            CacheStatRow(
                label = "Total",
                value = stats?.let { formatBytes(it.totalBytes) } ?: "…",
                highlight = true,
            )
        }

        SettingsSectionHeader("Saved Library")
        SettingsCardGroup {
            SettingsNavRow(
                title = "Browse Cached Songs",
                subtitle = "$songCount saved ${if (songCount == 1) "song" else "songs"}",
                icon = BadgeIcon.Folder,
                iconColor = AccentTeal,
                onClick = onOpenCacheBrowser,
            )
        }

        SettingsSectionHeader("Cleanup")
        SettingsCardGroup {
            SettingsActionRow(
                title = "Clear All Cache",
                subtitle = "Delete all saved lyrics, artwork, and memory cache",
                icon = BadgeIcon.Trash,
                iconColor = SettingsDestructive,
                isDestructive = true,
                onClick = { showConfirmDialog = true },
            )
        }
        Spacer(Modifier.height(24.dp))
    }

    if (showConfirmDialog) {
        AlertDialog(
            onDismissRequest = { showConfirmDialog = false },
            containerColor = Color(0xFF18181B),
            shape = RoundedCornerShape(20.dp),
            title = {
                Text(
                    text = "Clear All Cache?",
                    fontFamily = DisplayFont,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                )
            },
            text = {
                Text(
                    text = "This will delete all saved lyrics and artwork from your device.",
                    fontFamily = InterFont,
                    color = Color.White.copy(alpha = 0.72f),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showConfirmDialog = false
                        scope.launch {
                            CacheManager.clearAll(context)
                            LyricsRepository.clearMemoryCache()
                            ArtworkRepository.clearMemoryCache()
                            refreshStats()
                        }
                    },
                ) {
                    Text(
                        text = "Clear",
                        fontFamily = DisplayFont,
                        fontWeight = FontWeight.Bold,
                        color = SettingsDestructive,
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { showConfirmDialog = false }) {
                    Text(
                        text = "Cancel",
                        fontFamily = InterFont,
                        color = Color.White.copy(alpha = 0.55f),
                    )
                }
            },
        )
    }
}

@Composable
private fun CacheBrowserPage() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var entries by remember { mutableStateOf<List<CacheIndexEntry>?>(null) }

    LaunchedEffect(Unit) {
        entries = CacheManager.getIndex(context)
    }

    val list = entries
    if (list == null) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(
                text = "Loading cached songs…",
                fontFamily = InterFont,
                fontSize = 14.sp,
                color = Color.White.copy(alpha = 0.5f),
            )
        }
        return
    }

    if (list.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(
                text = "No cached songs yet",
                fontFamily = DisplayFont,
                fontWeight = FontWeight.SemiBold,
                fontSize = 16.sp,
                color = Color.White.copy(alpha = 0.45f),
            )
        }
        return
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 10.dp),
    ) {
        item {
            SettingsSectionHeader("${list.size} Cached ${if (list.size == 1) "Song" else "Songs"}")
        }
        items(list, key = { it.key }) { entry ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(SettingsCard)
                    .border(1.dp, SettingsBorder, RoundedCornerShape(16.dp))
                    .padding(horizontal = 16.dp, vertical = 13.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = entry.title.ifBlank { "Untitled" },
                        fontFamily = DisplayFont,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 15.sp,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = entry.artist.ifBlank { "Unknown Artist" },
                        fontFamily = InterFont,
                        fontSize = 12.5.sp,
                        color = Color.White.copy(alpha = 0.5f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                Spacer(Modifier.width(12.dp))
                Box(
                    modifier = Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(SettingsDestructive.copy(alpha = 0.14f))
                        .clickable {
                            scope.launch {
                                CacheManager.clearSong(context, entry.key)
                                entries = CacheManager.getIndex(context)
                            }
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    BadgeVectorIcon(
                        icon = BadgeIcon.Trash,
                        color = SettingsDestructive,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        }
        item { Spacer(Modifier.height(20.dp)) }
    }
}

// ---------------------------------------------------------------------------
// Reusable Apple-Music-style grouped components
// ---------------------------------------------------------------------------

@Composable
private fun SettingsSectionHeader(title: String) {
    Text(
        text = title.uppercase(Locale.US),
        fontFamily = DisplayFont,
        fontWeight = FontWeight.Bold,
        fontSize = 11.5.sp,
        letterSpacing = 1.15.sp,
        color = Color.White.copy(alpha = 0.42f),
        modifier = Modifier.padding(start = 6.dp, top = 12.dp, bottom = 8.dp),
    )
}

@Composable
private fun SettingsCardGroup(content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 14.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(SettingsCard)
            .border(1.dp, SettingsBorder, RoundedCornerShape(16.dp)),
        content = content,
    )
}

@Composable
private fun GroupDivider(indent: Dp = 66.dp) {
    HorizontalDivider(
        modifier = Modifier.padding(start = indent, end = 16.dp),
        thickness = 1.dp,
        color = SettingsDivider,
    )
}

@Composable
private fun SettingsNavRow(
    title: String,
    subtitle: String,
    icon: BadgeIcon,
    iconColor: Color,
    trailingText: String? = null,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SettingsIconBadge(icon = icon, color = iconColor)
        Spacer(Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                fontFamily = DisplayFont,
                fontWeight = FontWeight.SemiBold,
                fontSize = 15.5.sp,
                color = Color.White,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = subtitle,
                fontFamily = InterFont,
                fontSize = 12.5.sp,
                color = Color.White.copy(alpha = 0.50f),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (trailingText != null) {
            Spacer(Modifier.width(8.dp))
            Text(
                text = trailingText,
                fontFamily = InterFont,
                fontSize = 12.5.sp,
                color = Color.White.copy(alpha = 0.45f),
            )
        }
        Spacer(Modifier.width(8.dp))
        ForwardChevronIcon(color = Color.White.copy(alpha = 0.28f))
    }
}

@Composable
private fun SettingsToggleRow(
    title: String,
    subtitle: String,
    icon: BadgeIcon,
    iconColor: Color,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SettingsIconBadge(icon = icon, color = iconColor)
        Spacer(Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                fontFamily = DisplayFont,
                fontWeight = FontWeight.SemiBold,
                fontSize = 15.5.sp,
                color = Color.White,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = subtitle,
                fontFamily = InterFont,
                fontSize = 12.5.sp,
                color = Color.White.copy(alpha = 0.50f),
            )
        }
        Spacer(Modifier.width(10.dp))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = SettingsAccent,
                uncheckedThumbColor = Color.White.copy(alpha = 0.72f),
                uncheckedTrackColor = Color.White.copy(alpha = 0.14f),
                uncheckedBorderColor = Color.Transparent,
            ),
        )
    }
}

@Composable
private fun SettingsActionRow(
    title: String,
    subtitle: String,
    icon: BadgeIcon,
    iconColor: Color,
    enabled: Boolean = true,
    isDestructive: Boolean = false,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 13.dp)
            .alpha(if (enabled) 1f else 0.42f),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SettingsIconBadge(
            icon = icon,
            color = if (isDestructive) SettingsDestructive else iconColor,
        )
        Spacer(Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                fontFamily = DisplayFont,
                fontWeight = FontWeight.SemiBold,
                fontSize = 15.5.sp,
                color = if (isDestructive) SettingsDestructive else Color.White,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = subtitle,
                fontFamily = InterFont,
                fontSize = 12.5.sp,
                color = Color.White.copy(alpha = 0.50f),
            )
        }
    }
}

@Composable
private fun SettingsSliderRow(
    label: String,
    icon: BadgeIcon,
    iconColor: Color,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    formattedValue: String,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: (() -> Unit)? = null,
    steps: Int = 0,
    badgeWidth: Dp = 62.dp,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, top = 13.dp, bottom = 10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            SettingsIconBadge(icon = icon, color = iconColor, size = 32.dp)
            Spacer(Modifier.width(12.dp))
            Text(
                text = label,
                fontFamily = DisplayFont,
                fontWeight = FontWeight.SemiBold,
                fontSize = 15.sp,
                color = Color.White,
            )
        }
        Spacer(Modifier.height(2.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Slider(
                value = value.coerceIn(valueRange.start, valueRange.endInclusive),
                onValueChange = onValueChange,
                onValueChangeFinished = onValueChangeFinished,
                valueRange = valueRange,
                steps = steps,
                modifier = Modifier.weight(1f),
                colors = SliderDefaults.colors(
                    thumbColor = Color.White,
                    activeTrackColor = SettingsAccent,
                    inactiveTrackColor = Color.White.copy(alpha = 0.14f),
                    activeTickColor = Color.Transparent,
                    inactiveTickColor = Color.Transparent,
                ),
            )
            Spacer(Modifier.width(10.dp))
            Box(
                modifier = Modifier
                    .width(badgeWidth)
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color.White.copy(alpha = 0.08f))
                    .border(1.dp, Color.White.copy(alpha = 0.06f), RoundedCornerShape(8.dp))
                    .padding(horizontal = 6.dp, vertical = 5.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = formattedValue,
                    fontFamily = InterFont,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 12.sp,
                    color = Color.White,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun StyleOptionRow(
    style: BackgroundStyle,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val icon = when (style) {
        BackgroundStyle.SPINNING_BLUR -> BadgeIcon.Sparkle
        BackgroundStyle.ACRYLIC -> BadgeIcon.Motion
        BackgroundStyle.STATIC_COLOR -> BadgeIcon.Palette
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(if (selected) SettingsAccent.copy(alpha = 0.10f) else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SettingsIconBadge(
            icon = icon,
            color = if (selected) SettingsAccent else Color.White,
            size = 38.dp,
        )
        Spacer(Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = style.label(),
                fontFamily = DisplayFont,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                fontSize = 15.5.sp,
                color = Color.White,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = style.description(),
                fontFamily = InterFont,
                fontSize = 12.5.sp,
                color = Color.White.copy(alpha = 0.48f),
            )
        }
        if (selected) {
            Spacer(Modifier.width(10.dp))
            CheckCircleIcon(color = SettingsAccent)
        }
    }
}

@Composable
private fun ResetDefaultsRow(onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 13.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BadgeVectorIcon(
            icon = BadgeIcon.Reset,
            color = Color.White.copy(alpha = 0.72f),
            modifier = Modifier.size(16.dp),
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = "Reset Defaults",
            fontFamily = DisplayFont,
            fontWeight = FontWeight.SemiBold,
            fontSize = 13.5.sp,
            color = Color.White.copy(alpha = 0.78f),
        )
    }
}

@Composable
private fun CacheStatRow(
    label: String,
    value: String,
    highlight: Boolean = false,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 13.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            fontFamily = if (highlight) DisplayFont else InterFont,
            fontWeight = if (highlight) FontWeight.Bold else FontWeight.Medium,
            fontSize = if (highlight) 15.sp else 14.sp,
            color = if (highlight) Color.White else Color.White.copy(alpha = 0.72f),
        )
        Text(
            text = value,
            fontFamily = InterFont,
            fontWeight = if (highlight) FontWeight.Bold else FontWeight.SemiBold,
            fontSize = if (highlight) 15.sp else 13.5.sp,
            color = if (highlight) SettingsAccent else Color.White,
        )
    }
}

@Composable
private fun SettingsInfoNote(text: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(Color.White.copy(alpha = 0.03f))
            .border(1.dp, Color.White.copy(alpha = 0.05f), RoundedCornerShape(14.dp))
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.Top,
    ) {
        InfoIcon(color = Color.White.copy(alpha = 0.36f))
        Spacer(Modifier.width(10.dp))
        Text(
            text = text,
            fontFamily = InterFont,
            fontSize = 12.5.sp,
            lineHeight = 17.sp,
            color = Color.White.copy(alpha = 0.45f),
        )
    }
}

@Composable
private fun SettingsIconBadge(
    icon: BadgeIcon,
    color: Color,
    size: Dp = 36.dp,
) {
    val isNeutral = color == Color.White
    val shape = RoundedCornerShape(size * 0.28f)
    Box(
        modifier = Modifier
            .size(size)
            .clip(shape)
            .background(if (isNeutral) Color.White.copy(alpha = 0.08f) else color.copy(alpha = 0.16f))
            .border(
                1.dp,
                if (isNeutral) Color.White.copy(alpha = 0.08f) else color.copy(alpha = 0.30f),
                shape,
            ),
        contentAlignment = Alignment.Center,
    ) {
        BadgeVectorIcon(
            icon = icon,
            color = if (isNeutral) Color.White.copy(alpha = 0.72f) else color,
            modifier = Modifier.size(size * 0.52f),
        )
    }
}

// ---------------------------------------------------------------------------
// Minimal Canvas icons (zero extra icon dependencies)
// ---------------------------------------------------------------------------

@Composable
private fun BackChevronIcon(color: Color) {
    Canvas(modifier = Modifier.size(18.dp)) {
        val stroke = Stroke(width = size.minDimension * 0.14f, cap = StrokeCap.Round, join = StrokeJoin.Round)
        val path = Path().apply {
            moveTo(size.width * 0.65f, size.height * 0.2f)
            lineTo(size.width * 0.32f, size.height * 0.5f)
            lineTo(size.width * 0.65f, size.height * 0.8f)
        }
        drawPath(path, color, style = stroke)
    }
}

@Composable
private fun ForwardChevronIcon(color: Color) {
    Canvas(modifier = Modifier.size(14.dp)) {
        val stroke = Stroke(width = size.minDimension * 0.15f, cap = StrokeCap.Round, join = StrokeJoin.Round)
        val path = Path().apply {
            moveTo(size.width * 0.35f, size.height * 0.2f)
            lineTo(size.width * 0.68f, size.height * 0.5f)
            lineTo(size.width * 0.35f, size.height * 0.8f)
        }
        drawPath(path, color, style = stroke)
    }
}

@Composable
private fun CloseIcon(color: Color) {
    Canvas(modifier = Modifier.size(14.dp)) {
        val w = size.minDimension * 0.15f
        drawLine(color, Offset(size.width * 0.22f, size.height * 0.22f), Offset(size.width * 0.78f, size.height * 0.78f), w, StrokeCap.Round)
        drawLine(color, Offset(size.width * 0.78f, size.height * 0.22f), Offset(size.width * 0.22f, size.height * 0.78f), w, StrokeCap.Round)
    }
}

@Composable
private fun CheckCircleIcon(color: Color) {
    Canvas(modifier = Modifier.size(20.dp)) {
        drawCircle(color = color, radius = size.minDimension * 0.45f)
        val path = Path().apply {
            moveTo(size.width * 0.3f, size.height * 0.52f)
            lineTo(size.width * 0.45f, size.height * 0.67f)
            lineTo(size.width * 0.72f, size.height * 0.36f)
        }
        drawPath(
            path = path,
            color = Color(0xFF0A0A0A),
            style = Stroke(width = size.minDimension * 0.11f, cap = StrokeCap.Round, join = StrokeJoin.Round),
        )
    }
}

@Composable
private fun InfoIcon(color: Color) {
    Canvas(modifier = Modifier.size(16.dp).padding(top = 1.dp)) {
        val sw = size.minDimension * 0.1f
        drawCircle(color = color, radius = size.minDimension * 0.44f, style = Stroke(width = sw))
        drawCircle(color = color, radius = sw * 0.65f, center = Offset(size.width * 0.5f, size.height * 0.32f))
        drawLine(color, Offset(size.width * 0.5f, size.height * 0.47f), Offset(size.width * 0.5f, size.height * 0.72f), sw, StrokeCap.Round)
    }
}

@Composable
private fun BadgeVectorIcon(
    icon: BadgeIcon,
    color: Color,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val s = size.minDimension
        val sw = s * 0.11f
        val stroke = Stroke(width = sw, cap = StrokeCap.Round, join = StrokeJoin.Round)

        when (icon) {
            BadgeIcon.Palette, BadgeIcon.Sparkle -> {
                drawCircle(color, radius = s * 0.40f, style = stroke)
                drawCircle(color, radius = s * 0.08f, center = Offset(w * 0.36f, h * 0.40f))
                drawCircle(color, radius = s * 0.08f, center = Offset(w * 0.62f, h * 0.36f))
                drawCircle(color, radius = s * 0.08f, center = Offset(w * 0.56f, h * 0.64f))
            }

            BadgeIcon.Lyrics -> {
                drawLine(color, Offset(w * 0.16f, h * 0.28f), Offset(w * 0.84f, h * 0.28f), sw, StrokeCap.Round)
                drawLine(color, Offset(w * 0.16f, h * 0.52f), Offset(w * 0.72f, h * 0.52f), sw, StrokeCap.Round)
                drawLine(color, Offset(w * 0.16f, h * 0.76f), Offset(w * 0.52f, h * 0.76f), sw, StrokeCap.Round)
            }

            BadgeIcon.Motion, BadgeIcon.Grain -> {
                drawCircle(color, radius = s * 0.12f, center = Offset(w * 0.5f, h * 0.5f))
                drawCircle(color, radius = s * 0.30f, style = Stroke(width = sw * 0.8f))
                drawCircle(color.copy(alpha = 0.5f), radius = s * 0.46f, style = Stroke(width = sw * 0.65f))
            }

            BadgeIcon.Haptics, BadgeIcon.Intensity -> {
                drawLine(color, Offset(w * 0.18f, h * 0.42f), Offset(w * 0.18f, h * 0.58f), sw, StrokeCap.Round)
                drawLine(color, Offset(w * 0.39f, h * 0.22f), Offset(w * 0.39f, h * 0.78f), sw, StrokeCap.Round)
                drawLine(color, Offset(w * 0.61f, h * 0.30f), Offset(w * 0.61f, h * 0.70f), sw, StrokeCap.Round)
                drawLine(color, Offset(w * 0.82f, h * 0.40f), Offset(w * 0.82f, h * 0.60f), sw, StrokeCap.Round)
            }

            BadgeIcon.Storage -> {
                drawRoundRect(color, Offset(w * 0.16f, h * 0.18f), Size(w * 0.68f, h * 0.24f), CornerRadius(s * 0.08f), stroke)
                drawRoundRect(color, Offset(w * 0.16f, h * 0.58f), Size(w * 0.68f, h * 0.24f), CornerRadius(s * 0.08f), stroke)
            }

            BadgeIcon.Wallpaper -> {
                drawRoundRect(color, Offset(w * 0.14f, h * 0.18f), Size(w * 0.72f, h * 0.64f), CornerRadius(s * 0.10f), stroke)
                val path = Path().apply {
                    moveTo(w * 0.22f, h * 0.68f)
                    lineTo(w * 0.44f, h * 0.46f)
                    lineTo(w * 0.60f, h * 0.62f)
                    lineTo(w * 0.78f, h * 0.42f)
                }
                drawPath(path, color, style = stroke)
            }

            BadgeIcon.AnimatedArt -> {
                drawCircle(color, radius = s * 0.42f, style = stroke)
                val tri = Path().apply {
                    moveTo(w * 0.42f, h * 0.32f)
                    lineTo(w * 0.70f, h * 0.50f)
                    lineTo(w * 0.42f, h * 0.68f)
                    close()
                }
                drawPath(tri, color)
            }

            BadgeIcon.Layers -> {
                drawDiamond(color, stroke, Offset(w * 0.5f, h * 0.34f), w * 0.36f, h * 0.18f)
                val lower = Path().apply {
                    moveTo(w * 0.16f, h * 0.58f)
                    lineTo(w * 0.50f, h * 0.76f)
                    lineTo(w * 0.84f, h * 0.58f)
                }
                drawPath(lower, color, style = stroke)
            }

            BadgeIcon.Bolt -> {
                val path = Path().apply {
                    moveTo(w * 0.56f, h * 0.12f)
                    lineTo(w * 0.24f, h * 0.54f)
                    lineTo(w * 0.50f, h * 0.54f)
                    lineTo(w * 0.44f, h * 0.88f)
                    lineTo(w * 0.76f, h * 0.44f)
                    lineTo(w * 0.50f, h * 0.44f)
                    close()
                }
                drawPath(path, color)
            }

            BadgeIcon.Blur -> {
                drawLine(color, Offset(w * 0.16f, h * 0.30f), Offset(w * 0.84f, h * 0.30f), sw, StrokeCap.Round)
                drawLine(color.copy(alpha = 0.65f), Offset(w * 0.24f, h * 0.52f), Offset(w * 0.76f, h * 0.52f), sw, StrokeCap.Round)
                drawLine(color.copy(alpha = 0.38f), Offset(w * 0.34f, h * 0.74f), Offset(w * 0.66f, h * 0.74f), sw, StrokeCap.Round)
            }

            BadgeIcon.Speed -> {
                drawArc(
                    color = color,
                    startAngle = 150f,
                    sweepAngle = 240f,
                    useCenter = false,
                    topLeft = Offset(w * 0.14f, h * 0.16f),
                    size = Size(w * 0.72f, h * 0.72f),
                    style = stroke,
                )
                drawLine(color, Offset(w * 0.5f, h * 0.54f), Offset(w * 0.72f, h * 0.34f), sw, StrokeCap.Round)
            }

            BadgeIcon.Contrast, BadgeIcon.Brightness -> {
                drawCircle(color, radius = s * 0.40f, style = stroke)
                drawArc(
                    color = color,
                    startAngle = -90f,
                    sweepAngle = 180f,
                    useCenter = true,
                    topLeft = Offset(w * 0.10f, h * 0.10f),
                    size = Size(w * 0.80f, h * 0.80f),
                )
            }

            BadgeIcon.FontSize, BadgeIcon.WordPulse -> {
                drawLine(color, Offset(w * 0.20f, h * 0.24f), Offset(w * 0.80f, h * 0.24f), sw, StrokeCap.Round)
                drawLine(color, Offset(w * 0.50f, h * 0.24f), Offset(w * 0.50f, h * 0.80f), sw, StrokeCap.Round)
            }

            BadgeIcon.Translate -> {
                drawCircle(color, radius = s * 0.40f, style = stroke)
                drawLine(color, Offset(w * 0.14f, h * 0.50f), Offset(w * 0.86f, h * 0.50f), sw * 0.85f, StrokeCap.Round)
                drawArc(
                    color = color,
                    startAngle = 0f,
                    sweepAngle = 360f,
                    useCenter = false,
                    topLeft = Offset(w * 0.32f, h * 0.12f),
                    size = Size(w * 0.36f, h * 0.76f),
                    style = Stroke(width = sw * 0.8f),
                )
            }

            BadgeIcon.Reset -> {
                drawArc(
                    color = color,
                    startAngle = 35f,
                    sweepAngle = 290f,
                    useCenter = false,
                    topLeft = Offset(w * 0.16f, h * 0.16f),
                    size = Size(w * 0.68f, h * 0.68f),
                    style = stroke,
                )
                drawLine(color, Offset(w * 0.62f, h * 0.16f), Offset(w * 0.82f, h * 0.24f), sw, StrokeCap.Round)
            }

            BadgeIcon.Folder -> {
                val path = Path().apply {
                    moveTo(w * 0.14f, h * 0.28f)
                    lineTo(w * 0.42f, h * 0.28f)
                    lineTo(w * 0.50f, h * 0.38f)
                    lineTo(w * 0.86f, h * 0.38f)
                    lineTo(w * 0.86f, h * 0.76f)
                    lineTo(w * 0.14f, h * 0.76f)
                    close()
                }
                drawPath(path, color, style = stroke)
            }

            BadgeIcon.Trash -> {
                drawLine(color, Offset(w * 0.20f, h * 0.28f), Offset(w * 0.80f, h * 0.28f), sw, StrokeCap.Round)
                drawLine(color, Offset(w * 0.38f, h * 0.18f), Offset(w * 0.62f, h * 0.18f), sw, StrokeCap.Round)
                drawRoundRect(color, Offset(w * 0.26f, h * 0.30f), Size(w * 0.48f, h * 0.52f), CornerRadius(s * 0.08f), stroke)
            }
        }
    }
}

private fun DrawScope.drawDiamond(color: Color, stroke: Stroke, center: Offset, rx: Float, ry: Float) {
    val path = Path().apply {
        moveTo(center.x, center.y - ry)
        lineTo(center.x + rx, center.y)
        lineTo(center.x, center.y + ry)
        lineTo(center.x - rx, center.y)
        close()
    }
    drawPath(path, color, style = stroke)
}

@Composable
private fun MotionArtworkSettingsPage() {
    val currentSource by SettingsStore.motionArtworkSource.collectAsState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 6.dp),
    ) {
        SettingsSectionHeader("Full-Screen Motion Source")
        SettingsCardGroup {
            MotionArtworkSource.entries.forEachIndexed { index, source ->
                MotionSourceOptionRow(
                    source = source,
                    selected = source == currentSource,
                    onClick = { SettingsStore.setMotionArtworkSource(source) },
                )
                if (index < MotionArtworkSource.entries.lastIndex) {
                    GroupDivider()
                }
            }
        }
        Spacer(Modifier.height(14.dp))
        Text(
            text = "Apple animated artwork keeps its exact 3:4 fade and square thumbnail. Spotify Canvas plays full-screen 9:16 with no bottom effect.",
            fontFamily = InterFont,
            fontSize = 12.5.sp,
            color = Color.White.copy(alpha = 0.45f),
            modifier = Modifier.padding(horizontal = 6.dp),
        )
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun MotionSourceOptionRow(
    source: MotionArtworkSource,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val icon = when (source) {
        MotionArtworkSource.APPLE_FIRST -> BadgeIcon.AnimatedArt
        MotionArtworkSource.CANVAS_FIRST -> BadgeIcon.Sparkle
        MotionArtworkSource.APPLE_ONLY -> BadgeIcon.Layers
        MotionArtworkSource.CANVAS_ONLY -> BadgeIcon.Motion
        MotionArtworkSource.OFF -> BadgeIcon.Contrast
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(if (selected) SettingsAccent.copy(alpha = 0.10f) else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        SettingsIconBadge(
            icon = icon,
            color = if (selected) SettingsAccent else Color.White,
            size = 38.dp,
        )
        Spacer(Modifier.width(14.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = source.label(),
                fontFamily = DisplayFont,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                fontSize = 15.5.sp,
                color = Color.White,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = source.description(),
                fontFamily = InterFont,
                fontSize = 12.5.sp,
                color = Color.White.copy(alpha = 0.48f),
            )
        }
        if (selected) {
            Spacer(Modifier.width(10.dp))
            CheckCircleIcon(color = SettingsAccent)
        }
    }
}

private fun BackgroundStyle.label(): String = when (this) {
    BackgroundStyle.SPINNING_BLUR -> "Dynamic Blur"
    BackgroundStyle.ACRYLIC -> "Acrylic Texture"
    BackgroundStyle.STATIC_COLOR -> "Static Color"
}

private fun BackgroundStyle.description(): String = when (this) {
    BackgroundStyle.SPINNING_BLUR -> "Flowing vibrant artwork colors"
    BackgroundStyle.ACRYLIC -> "Frosted glass sheen & fine grain"
    BackgroundStyle.STATIC_COLOR -> "Minimal color-matched gradient"
}

private fun MotionArtworkSource.label(): String = when (this) {
    MotionArtworkSource.APPLE_FIRST -> "Apple First"
    MotionArtworkSource.CANVAS_FIRST -> "Canvas First"
    MotionArtworkSource.APPLE_ONLY -> "Apple Only"
    MotionArtworkSource.CANVAS_ONLY -> "Canvas Only"
    MotionArtworkSource.OFF -> "Off"
}

private fun MotionArtworkSource.description(): String = when (this) {
    MotionArtworkSource.APPLE_FIRST -> "Apple animated art, falls back to Spotify Canvas"
    MotionArtworkSource.CANVAS_FIRST -> "Spotify Canvas full-screen, falls back to Apple"
    MotionArtworkSource.APPLE_ONLY -> "Only play Apple animated artwork"
    MotionArtworkSource.CANVAS_ONLY -> "Only play full-screen Spotify Canvas"
    MotionArtworkSource.OFF -> "Show static album artwork only"
}

private fun formatBytes(bytes: Long): String {
    if (bytes < 1024L) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024.0) return String.format(Locale.US, "%.1f KB", kb)
    return String.format(Locale.US, "%.1f MB", kb / 1024.0)
}
