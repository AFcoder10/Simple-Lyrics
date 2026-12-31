package com.lyrq.player.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lyrq.player.core.Track

@Composable
fun TrackRow(
    track: Track,
    isCurrent: Boolean,
    onClick: () -> Unit,
    onMoreClick: (() -> Unit)? = null,
    trackNumber: Int? = null,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(if (isCurrent) PlayerColors.Accent.copy(alpha = 0.14f) else Color.Transparent)
            .clickable(onClick = onClick)
            .padding(start = 16.dp, end = if (onMoreClick != null) 4.dp else 16.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (trackNumber != null) {
            Text(
                text = "$trackNumber",
                style = MaterialTheme.typography.bodyMedium,
                color = if (isCurrent) PlayerColors.Accent else PlayerColors.TextMuted,
                modifier = Modifier.width(28.dp),
            )
        } else {
            ArtworkImage(
                url = track.artworkUrl,
                contentDescription = track.title,
                modifier = Modifier.size(50.dp),
                shape = RoundedCornerShape(8.dp),
            )
            Spacer(Modifier.width(12.dp))
        }

        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                Text(
                    text = track.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = if (isCurrent) PlayerColors.Accent else PlayerColors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (track.explicit) {
                    Text(
                        text = "E",
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold,
                        color = PlayerColors.Bg,
                        modifier = Modifier
                            .background(PlayerColors.TextSecondary, RoundedCornerShape(3.dp))
                            .padding(horizontal = 4.dp, vertical = 1.dp),
                    )
                }
            }
            Spacer(Modifier.height(2.dp))
            Text(
                text = buildString {
                    append(track.artist)
                    if (track.album.isNotBlank() && trackNumber == null) append(" • ${track.album}")
                    if (track.durationMs > 0L) append(" • ${formatDurationMs(track.durationMs)}")
                },
                style = MaterialTheme.typography.bodyMedium,
                color = PlayerColors.TextMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        if (onMoreClick != null) {
            IconButton(onClick = onMoreClick) {
                Icon(
                    imageVector = AppIcons.MoreVert,
                    contentDescription = "More options",
                    tint = PlayerColors.TextSecondary,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}

@Composable
fun ShelfCard(
    title: String,
    subtitle: String,
    artworkUrl: String?,
    onClick: () -> Unit,
    isCircle: Boolean = false,
    size: Dp = 148.dp,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .width(size)
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick),
    ) {
        ArtworkImage(
            url = artworkUrl,
            contentDescription = title,
            shape = if (isCircle) CircleShape else RoundedCornerShape(12.dp),
            modifier = Modifier.size(size),
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            color = PlayerColors.TextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (subtitle.isNotBlank()) {
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = PlayerColors.TextMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
fun ShimmerBox(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(12.dp),
) {
    val transition = rememberInfiniteTransition(label = "shimmer")
    val alpha by transition.animateFloat(
        initialValue = 0.08f,
        targetValue = 0.18f,
        animationSpec = infiniteRepeatable(tween(900, easing = LinearEasing), RepeatMode.Reverse),
        label = "shimmerAlpha",
    )
    Box(modifier = modifier.clip(shape).background(Color.White.copy(alpha = alpha)))
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TrackActionSheet(
    track: Track,
    isLiked: Boolean = false,
    isDownloaded: Boolean = false,
    isDownloading: Boolean = false,
    onDismiss: () -> Unit,
    onPlayNow: () -> Unit,
    onPlayNext: () -> Unit,
    onAddToQueue: () -> Unit,
    onToggleLike: (() -> Unit)? = null,
    onAddToPlaylist: (() -> Unit)? = null,
    onDownloadToggle: (() -> Unit)? = null,
    onStartRadio: () -> Unit,
    onGoToAlbum: ((String) -> Unit)?,
    onGoToArtist: ((String) -> Unit)?,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = PlayerColors.SurfaceElevated,
        contentColor = PlayerColors.TextPrimary,
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(bottom = 28.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ArtworkImage(
                    url = track.artworkUrl,
                    contentDescription = track.title,
                    modifier = Modifier.size(52.dp),
                    shape = RoundedCornerShape(8.dp),
                )
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(track.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(track.artist, style = MaterialTheme.typography.bodyMedium, color = PlayerColors.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            HorizontalDivider(color = PlayerColors.Hairline, modifier = Modifier.padding(vertical = 8.dp))
            SheetActionRow("Play now", AppIcons.Play) { onPlayNow(); onDismiss() }
            if (onToggleLike != null) {
                SheetActionRow(
                    if (isLiked) "Remove from Liked" else "Like song",
                    if (isLiked) AppIcons.HeartFilled else AppIcons.HeartOutline,
                ) { onToggleLike(); onDismiss() }
            }
            if (onAddToPlaylist != null) {
                SheetActionRow("Add to playlist", AppIcons.Plus) { onDismiss(); onAddToPlaylist() }
            }
            if (onDownloadToggle != null) {
                SheetActionRow(
                    when {
                        isDownloaded -> "Delete download"
                        isDownloading -> "Downloading…"
                        else -> "Download offline"
                    },
                    if (isDownloaded) AppIcons.Check else AppIcons.Download,
                ) { if (!isDownloading) onDownloadToggle(); onDismiss() }
            }
            SheetActionRow("Play next", AppIcons.Queue) { onPlayNext(); onDismiss() }
            SheetActionRow("Add to queue", AppIcons.Queue) { onAddToQueue(); onDismiss() }
            SheetActionRow("Start radio", AppIcons.Shuffle) { onStartRadio(); onDismiss() }
            track.albumId?.takeIf { it.isNotBlank() }?.let { albumId ->
                if (onGoToAlbum != null) {
                    SheetActionRow("Go to album", AppIcons.MusicNote) { onGoToAlbum(albumId); onDismiss() }
                }
            }
            track.artistId?.takeIf { it.isNotBlank() }?.let { artistId ->
                if (onGoToArtist != null) {
                    SheetActionRow("Go to artist", AppIcons.Library) { onGoToArtist(artistId); onDismiss() }
                }
            }
        }
    }
}

@Composable
private fun SheetActionRow(
    label: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = PlayerColors.TextSecondary, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(16.dp))
        Text(label, style = MaterialTheme.typography.bodyLarge, color = PlayerColors.TextPrimary)
    }
}
