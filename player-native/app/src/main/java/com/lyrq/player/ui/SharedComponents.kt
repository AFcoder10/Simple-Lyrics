package com.lyrq.player.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lyrq.player.core.Track

@Composable
fun SectionHeader(
    title: String,
    actionLabel: String? = null,
    onActionClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = LayoutTokens.PageGutter),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            color = PlayerColors.TextPrimary,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (actionLabel != null && onActionClick != null) {
            Text(
                text = actionLabel,
                style = MaterialTheme.typography.labelMedium,
                color = PlayerColors.TextSecondary,
                modifier = Modifier
                    .clip(CircleShape)
                    .clickable(onClick = onActionClick)
                    .padding(horizontal = 6.dp, vertical = 4.dp),
            )
        }
    }
}

@Composable
fun FilterPillRow(
    labels: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyRow(
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = LayoutTokens.PageGutter),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        items(labels.size) { idx ->
            val selected = idx == selectedIndex
            val interaction = remember { MutableInteractionSource() }
            Box(
                modifier = Modifier
                    .height(LayoutTokens.PillHeight)
                    .pressScale(interaction, 0.95f)
                    .clip(CircleShape)
                    .background(if (selected) PlayerColors.Primary else PlayerColors.SurfaceElevated)
                    .border(
                        width = 0.5.dp,
                        color = if (selected) Color.Transparent else PlayerColors.Hairline,
                        shape = CircleShape,
                    )
                    .clickable(interactionSource = interaction, indication = null) { onSelect(idx) }
                    .padding(horizontal = 16.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = labels[idx],
                    style = MaterialTheme.typography.labelMedium,
                    color = if (selected) PlayerColors.OnPrimary else PlayerColors.TextPrimary,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
fun GlassCircleButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    backdrop: AppBackdrop? = null,
    size: Dp = LayoutTokens.CircleBtnSize,
    modifier: Modifier = Modifier,
) {
    val blurOn = LocalLiveBlurEnabled.current && backdrop != null
    val interaction = remember { MutableInteractionSource() }
    val bgMod = if (blurOn) {
        Modifier.liveGlassPill(backdrop!!, CircleShape, blurEnabled = true, tintAlpha = 0.44f, blurRadiusDp = 18f)
    } else {
        Modifier
            .clip(CircleShape)
            .background(PlayerColors.SurfaceElevated)
            .border(0.5.dp, PlayerColors.Hairline, CircleShape)
    }
    Box(
        modifier = modifier
            .size(size)
            .pressScale(interaction, 0.92f)
            .then(bgMod)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = PlayerColors.TextPrimary,
            modifier = Modifier.size(19.dp),
        )
    }
}

@Composable
fun TrackRow(
    track: Track,
    isCurrent: Boolean,
    onClick: () -> Unit,
    onMoreClick: (() -> Unit)? = null,
    trackNumber: Int? = null,
    modifier: Modifier = Modifier,
) {
    val interaction = remember { MutableInteractionSource() }
    val artShape = RoundedCornerShape(LayoutTokens.RowArtRadius)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .pressScale(interaction, 0.985f)
            .background(if (isCurrent) Color.White.copy(alpha = 0.06f) else Color.Transparent)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(
                start = LayoutTokens.PageGutter,
                end = if (onMoreClick != null) 8.dp else LayoutTokens.PageGutter,
                top = 7.dp,
                bottom = 7.dp,
            ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (trackNumber != null) {
            Text(
                text = "$trackNumber",
                style = MaterialTheme.typography.bodyMedium,
                color = if (isCurrent) PlayerColors.Primary else PlayerColors.TextMuted,
                modifier = Modifier.width(30.dp),
            )
        } else {
            ArtworkImage(
                url = track.artworkUrl,
                contentDescription = track.title,
                shape = artShape,
                modifier = Modifier
                    .size(LayoutTokens.RowArtSize)
                    .thumbnailBorder(artShape),
            )
            Spacer(Modifier.width(12.dp))
        }

        Column(modifier = Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = track.title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.SemiBold,
                    color = PlayerColors.TextPrimary,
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
                    if (track.album.isNotBlank() && trackNumber == null) append(" · ${track.album}")
                    if (track.durationMs > 0L) append(" · ${formatDurationMs(track.durationMs)}")
                },
                style = MaterialTheme.typography.bodyMedium,
                color = PlayerColors.TextSecondary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        if (isCurrent) {
            Box(
                modifier = Modifier
                    .padding(end = 6.dp)
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(PlayerColors.Primary),
            )
        }

        if (onMoreClick != null) {
            IconButton(onClick = onMoreClick, modifier = Modifier.size(40.dp)) {
                Icon(
                    imageVector = AppIcons.MoreVert,
                    contentDescription = "More options",
                    tint = PlayerColors.TextSecondary,
                    modifier = Modifier.size(19.dp),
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
    size: Dp = LayoutTokens.ShelfCardWidth,
    modifier: Modifier = Modifier,
) {
    val interaction = remember { MutableInteractionSource() }
    val shape: Shape = if (isCircle) CircleShape else RoundedCornerShape(LayoutTokens.CardArtRadius)
    Column(
        modifier = modifier
            .width(size)
            .pressScale(interaction, 0.96f)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick),
    ) {
        ArtworkImage(
            url = artworkUrl,
            contentDescription = title,
            shape = shape,
            modifier = Modifier
                .size(size)
                .thumbnailBorder(shape),
        )
        Spacer(Modifier.height(8.dp))
        Column(modifier = Modifier.height(38.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = PlayerColors.TextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (subtitle.isNotBlank()) {
                Spacer(Modifier.height(1.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = PlayerColors.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
fun GroupedSection(
    header: String? = null,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(modifier = modifier.fillMaxWidth()) {
        if (!header.isNullOrBlank()) {
            Text(
                text = header,
                style = MaterialTheme.typography.labelMedium,
                color = PlayerColors.TextSecondary,
                modifier = Modifier.padding(start = LayoutTokens.PageGutter + 4.dp, bottom = 8.dp),
            )
        }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = LayoutTokens.PageGutter)
                .clip(RoundedCornerShape(16.dp))
                .background(PlayerColors.SurfaceGrouped)
                .border(0.5.dp, PlayerColors.Hairline, RoundedCornerShape(16.dp)),
            content = content,
        )
    }
}

@Composable
fun GroupedDivider(indentStart: Dp = 52.dp) {
    HorizontalDivider(
        color = PlayerColors.Outline,
        thickness = 0.5.dp,
        modifier = Modifier.padding(start = indentStart),
    )
}

@Composable
fun MonochromeSwitch(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Switch(
        checked = checked,
        onCheckedChange = onCheckedChange,
        colors = SwitchDefaults.colors(
            checkedThumbColor = PlayerColors.Bg,
            checkedTrackColor = PlayerColors.Primary,
            checkedBorderColor = Color.Transparent,
            uncheckedThumbColor = Color.White,
            uncheckedTrackColor = Color(0xFF39393D),
            uncheckedBorderColor = Color.Transparent,
        ),
    )
}

@Composable
fun ShimmerBox(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(LayoutTokens.CardArtRadius),
) {
    val transition = rememberInfiniteTransition(label = "shimmer")
    val alpha by transition.animateFloat(
        initialValue = 0.05f,
        targetValue = 0.12f,
        animationSpec = infiniteRepeatable(tween(950, easing = LinearEasing), RepeatMode.Reverse),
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
    val artShape = RoundedCornerShape(8.dp)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = Color(0xF218181B),
        contentColor = PlayerColors.TextPrimary,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(bottom = 26.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = LayoutTokens.PageGutter, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ArtworkImage(
                    url = track.artworkUrl,
                    contentDescription = track.title,
                    shape = artShape,
                    modifier = Modifier.size(60.dp).thumbnailBorder(artShape),
                )
                Spacer(Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            track.title,
                            style = MaterialTheme.typography.titleMedium.copy(fontSize = 17.sp, fontWeight = FontWeight.Bold),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        if (track.explicit) {
                            Text(
                                text = "E",
                                fontSize = 9.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.Black,
                                modifier = Modifier
                                    .background(Color.White.copy(alpha = 0.55f), RoundedCornerShape(3.dp))
                                    .padding(horizontal = 4.dp, vertical = 1.dp),
                            )
                        }
                    }
                    Text(track.artist, style = MaterialTheme.typography.bodyMedium, color = PlayerColors.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (track.album.isNotBlank()) {
                        Text(track.album, style = MaterialTheme.typography.bodySmall, color = PlayerColors.TextMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
            HorizontalDivider(color = PlayerColors.Outline, thickness = 0.5.dp, modifier = Modifier.padding(top = 6.dp, bottom = 4.dp))
            if (onDownloadToggle != null) {
                SheetActionRow(
                    when {
                        isDownloaded -> "Remove Download"
                        isDownloading -> "Downloading…"
                        else -> "Download Offline"
                    },
                    if (isDownloaded) AppIcons.Check else AppIcons.Download,
                ) { if (!isDownloading) onDownloadToggle(); onDismiss() }
            }
            if (onToggleLike != null) {
                SheetActionRow(
                    if (isLiked) "Remove Favourite" else "Favourite",
                    if (isLiked) AppIcons.StarFilled else AppIcons.StarOutline,
                ) { onToggleLike(); onDismiss() }
            }
            if (onAddToPlaylist != null) {
                SheetActionRow("Add to a Playlist…", AppIcons.Plus) { onDismiss(); onAddToPlaylist() }
            }
            SheetActionRow("Play Now", AppIcons.Play) { onPlayNow(); onDismiss() }
            SheetActionRow("Play Next", AppIcons.Queue) { onPlayNext(); onDismiss() }
            SheetActionRow("Add to Queue", AppIcons.Queue) { onAddToQueue(); onDismiss() }
            SheetActionRow("Create Station", AppIcons.Shuffle) { onStartRadio(); onDismiss() }
            track.albumId?.takeIf { it.isNotBlank() }?.let { albumId ->
                if (onGoToAlbum != null) {
                    SheetActionRow("Go to Album", AppIcons.MusicNote) { onGoToAlbum(albumId); onDismiss() }
                }
            }
            track.artistId?.takeIf { it.isNotBlank() }?.let { artistId ->
                if (onGoToArtist != null) {
                    SheetActionRow("Go to Artist", AppIcons.Library) { onGoToArtist(artistId); onDismiss() }
                }
            }
        }
    }
}

@Composable
private fun SheetActionRow(
    label: String,
    icon: ImageVector,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = LayoutTokens.PageGutter, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = PlayerColors.TextPrimary, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(16.dp))
        Text(label, style = MaterialTheme.typography.bodyLarge, color = PlayerColors.TextPrimary)
    }
}
