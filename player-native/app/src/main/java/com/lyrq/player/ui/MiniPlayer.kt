package com.lyrq.player.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lyrq.player.core.StreamInfo
import com.lyrq.player.core.Track
import com.lyrq.player.core.extractVibrantAccent
import com.lyrq.player.playback.RepeatMode

/**
 * Floating Mini-Player pill anchored above the bottom nav bar.
 * Swipe left/right to skip next/previous; tap to expand Now Playing preview.
 */
@Composable
fun MiniPlayerPill(
    track: Track,
    stream: StreamInfo?,
    isPlaying: Boolean,
    progress: Float,
    onTogglePlay: () -> Unit,
    onSkipNext: () -> Unit,
    onSkipPrev: () -> Unit,
    onOpenQueue: () -> Unit,
    onExpand: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var accent by remember(track.artworkUrl) { mutableStateOf(Color(0xFF28202A)) }
    var dragTotal by remember { mutableFloatStateOf(0f) }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(
                Brush.horizontalGradient(
                    colors = listOf(accent.copy(alpha = 0.42f), PlayerColors.SurfaceGlass),
                ),
            )
            .border(1.dp, Color.White.copy(alpha = 0.12f), RoundedCornerShape(18.dp))
            .pointerInput(track.stableKey) {
                detectHorizontalDragGestures(
                    onDragStart = { dragTotal = 0f },
                    onHorizontalDrag = { _, delta -> dragTotal += delta },
                    onDragEnd = {
                        when {
                            dragTotal < -90f -> onSkipNext()
                            dragTotal > 90f -> onSkipPrev()
                        }
                        dragTotal = 0f
                    },
                )
            }
            .clickable(onClick = onExpand),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            // Crisp top playback progress hairline
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.dp)
                    .background(Color.White.copy(alpha = 0.10f)),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(progress.coerceIn(0f, 1f))
                        .height(2.dp)
                        .background(PlayerColors.Accent),
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ArtworkImage(
                    url = track.artworkUrl,
                    contentDescription = track.title,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.size(44.dp),
                    onBitmapLoaded = { bmp -> extractVibrantAccent(bmp)?.let { accent = it } },
                )
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = track.title,
                        style = MaterialTheme.typography.titleSmall,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = buildString {
                            append(track.artist)
                            stream?.let { append(" • ${it.qualityBadge}") }
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = PlayerColors.TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                IconButton(onClick = onTogglePlay) {
                    Icon(
                        imageVector = if (isPlaying) AppIcons.Pause else AppIcons.Play,
                        contentDescription = if (isPlaying) "Pause" else "Play",
                        tint = Color.White,
                        modifier = Modifier.size(26.dp),
                    )
                }
                IconButton(onClick = onOpenQueue) {
                    Icon(
                        imageVector = AppIcons.Queue,
                        contentDescription = "Queue",
                        tint = PlayerColors.TextSecondary,
                        modifier = Modifier.size(22.dp),
                    )
                }
            }
        }
    }
}

/**
 * Clean Phase 3 Now Playing sheet (upgraded in Phase 4 with Lyrq's full word-synced LyricsView,
 * BackgroundLayer, and AnimatedArtworkPlayer).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NowPlayingPreviewSheet(
    track: Track,
    stream: StreamInfo?,
    isPlaying: Boolean,
    buffering: Boolean,
    positionMs: Long,
    durationMs: Long,
    shuffleEnabled: Boolean,
    repeatMode: RepeatMode,
    onDismiss: () -> Unit,
    onTogglePlay: () -> Unit,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onSeek: (Long) -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    onOpenQueue: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var accent by remember(track.artworkUrl) { mutableStateOf(Color(0xFF281D26)) }
    var scrubbingPos by remember { mutableStateOf<Long?>(null) }

    val shownPos = scrubbingPos ?: positionMs
    val progress = if (durationMs > 0L) (shownPos.toFloat() / durationMs).coerceIn(0f, 1f) else 0f

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = PlayerColors.Bg,
        contentColor = Color.White,
        dragHandle = null,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(accent.copy(alpha = 0.62f), PlayerColors.Bg, PlayerColors.Bg),
                    ),
                )
                .padding(horizontal = 24.dp, vertical = 18.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // Top bar
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onDismiss) {
                    Icon(AppIcons.ChevronDown, contentDescription = "Close", tint = Color.White, modifier = Modifier.size(26.dp))
                }
                Text("NOW PLAYING", style = MaterialTheme.typography.labelSmall, color = PlayerColors.TextSecondary, letterSpacing = 1.4.sp)
                IconButton(onClick = { onDismiss(); onOpenQueue() }) {
                    Icon(AppIcons.Queue, contentDescription = "Queue", tint = Color.White, modifier = Modifier.size(22.dp))
                }
            }

            Spacer(Modifier.height(18.dp))

            ArtworkImage(
                url = track.artworkUrl,
                contentDescription = track.title,
                shape = RoundedCornerShape(22.dp),
                modifier = Modifier.size(300.dp),
                onBitmapLoaded = { bmp -> extractVibrantAccent(bmp)?.let { accent = it } },
            )

            Spacer(Modifier.height(26.dp))

            Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                    track.title,
                    style = MaterialTheme.typography.headlineMedium,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    track.artist,
                    style = MaterialTheme.typography.bodyLarge,
                    color = PlayerColors.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                stream?.let {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "${it.sourceName} • ${it.qualityBadge}",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White,
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.14f))
                            .padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                }
            }

            Spacer(Modifier.height(16.dp))

            Slider(
                value = progress,
                onValueChange = { f -> if (durationMs > 0L) scrubbingPos = (f * durationMs).toLong() },
                onValueChangeFinished = {
                    scrubbingPos?.let(onSeek)
                    scrubbingPos = null
                },
                colors = SliderDefaults.colors(
                    thumbColor = Color.White,
                    activeTrackColor = Color.White,
                    inactiveTrackColor = Color.White.copy(alpha = 0.2f),
                ),
            )

            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text(formatDurationMs(shownPos), fontFamily = FontFamily.Monospace, fontSize = 11.sp, color = PlayerColors.TextSecondary)
                Text(formatDurationMs(durationMs), fontFamily = FontFamily.Monospace, fontSize = 11.sp, color = PlayerColors.TextSecondary)
            }

            Spacer(Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onToggleShuffle) {
                    Icon(
                        AppIcons.Shuffle,
                        contentDescription = "Shuffle",
                        tint = if (shuffleEnabled) PlayerColors.Accent else PlayerColors.TextSecondary,
                        modifier = Modifier.size(22.dp),
                    )
                }
                IconButton(onClick = onPrev, modifier = Modifier.size(52.dp)) {
                    Icon(AppIcons.SkipPrev, contentDescription = "Previous", tint = Color.White, modifier = Modifier.size(34.dp))
                }
                Box(
                    modifier = Modifier
                        .size(68.dp)
                        .clip(CircleShape)
                        .background(Color.White)
                        .clickable(onClick = onTogglePlay),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = if (isPlaying && !buffering) AppIcons.Pause else AppIcons.Play,
                        contentDescription = if (isPlaying) "Pause" else "Play",
                        tint = PlayerColors.Bg,
                        modifier = Modifier.size(34.dp),
                    )
                }
                IconButton(onClick = onNext, modifier = Modifier.size(52.dp)) {
                    Icon(AppIcons.SkipNext, contentDescription = "Next", tint = Color.White, modifier = Modifier.size(34.dp))
                }
                Box(contentAlignment = Alignment.Center) {
                    IconButton(onClick = onCycleRepeat) {
                        Icon(
                            AppIcons.Repeat,
                            contentDescription = "Repeat",
                            tint = if (repeatMode != RepeatMode.OFF) PlayerColors.Accent else PlayerColors.TextSecondary,
                            modifier = Modifier.size(22.dp),
                        )
                    }
                    if (repeatMode == RepeatMode.ONE) {
                        Text("1", fontSize = 8.sp, color = PlayerColors.Accent, modifier = Modifier.align(Alignment.TopEnd).padding(6.dp))
                    }
                }
            }

            Spacer(Modifier.height(16.dp))
            Text(
                "Word-synced lyrics & animated artwork land in Phase 4",
                style = MaterialTheme.typography.bodySmall,
                color = PlayerColors.TextMuted,
            )
            Spacer(Modifier.height(20.dp))
        }
    }
}
