package com.lyrq.player.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.lyrq.player.core.StreamInfo
import com.lyrq.player.playback.QueueState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QueueSheet(
    queueState: QueueState,
    activeStream: StreamInfo?,
    onDismiss: () -> Unit,
    onJumpTo: (Int) -> Unit,
    onMove: (Int, Int) -> Unit,
    onRemove: (Int) -> Unit,
    onClear: () -> Unit,
    onAutoRadioChanged: (Boolean) -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val artShape = RoundedCornerShape(LayoutTokens.RowArtRadius)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = PlayerColors.SurfaceGrouped,
        contentColor = Color.White,
        shape = RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp),
    ) {
        Column(modifier = Modifier.fillMaxWidth().fillMaxHeight(0.78f).padding(bottom = 16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = LayoutTokens.PageGutter),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column {
                    Text("Up Next", style = MaterialTheme.typography.titleLarge, color = Color.White)
                    Text(
                        "${queueState.items.size} tracks" + (activeStream?.let { " · ${it.qualityBadge}" }.orEmpty()),
                        style = MaterialTheme.typography.bodySmall,
                        color = PlayerColors.TextSecondary,
                    )
                }
                TextButton(onClick = onClear, enabled = !queueState.isEmpty) {
                    Text("Clear", color = PlayerColors.Error, style = MaterialTheme.typography.labelMedium)
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = LayoutTokens.PageGutter, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text("Autoplay radio", style = MaterialTheme.typography.bodyMedium, color = PlayerColors.TextSecondary)
                MonochromeSwitch(checked = queueState.autoRadioEnabled, onCheckedChange = onAutoRadioChanged)
            }

            HorizontalDivider(color = PlayerColors.Outline, thickness = 0.5.dp, modifier = Modifier.padding(vertical = 4.dp))

            if (queueState.isEmpty) {
                Text(
                    "Your queue is empty.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = PlayerColors.TextSecondary,
                    modifier = Modifier.padding(24.dp),
                )
            } else {
                LazyColumn(modifier = Modifier.fillMaxWidth()) {
                    itemsIndexed(queueState.items, key = { idx, t -> "${idx}_${t.stableKey}" }) { idx, track ->
                        val isCurrent = idx == queueState.currentIndex
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(if (isCurrent) Color.White.copy(alpha = 0.06f) else Color.Transparent)
                                .clickable { onJumpTo(idx) }
                                .padding(start = LayoutTokens.PageGutter, end = 6.dp, top = 7.dp, bottom = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            ArtworkImage(
                                url = track.artworkUrl,
                                contentDescription = track.title,
                                shape = artShape,
                                modifier = Modifier.size(44.dp).thumbnailBorder(artShape),
                            )
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    track.title,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = Color.White,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    track.artist,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = PlayerColors.TextSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            IconButton(onClick = { onMove(idx, idx - 1) }, enabled = idx > 0, modifier = Modifier.size(32.dp)) {
                                Icon(AppIcons.ArrowUp, contentDescription = "Move up", tint = if (idx > 0) PlayerColors.TextSecondary else Color.White.copy(alpha = 0.18f), modifier = Modifier.size(16.dp))
                            }
                            IconButton(onClick = { onMove(idx, idx + 1) }, enabled = idx < queueState.items.lastIndex, modifier = Modifier.size(32.dp)) {
                                Icon(AppIcons.ArrowDown, contentDescription = "Move down", tint = if (idx < queueState.items.lastIndex) PlayerColors.TextSecondary else Color.White.copy(alpha = 0.18f), modifier = Modifier.size(16.dp))
                            }
                            IconButton(onClick = { onRemove(idx) }, modifier = Modifier.size(32.dp)) {
                                Icon(AppIcons.Close, contentDescription = "Remove", tint = PlayerColors.TextMuted, modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}
