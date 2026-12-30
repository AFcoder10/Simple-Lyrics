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
import androidx.compose.material3.Switch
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
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = PlayerColors.SurfaceElevated,
        contentColor = Color.White,
    ) {
        Column(modifier = Modifier.fillMaxWidth().fillMaxHeight(0.78f).padding(bottom = 16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column {
                    Text("Up Next", style = MaterialTheme.typography.titleLarge, color = Color.White)
                    Text(
                        "${queueState.items.size} track${if (queueState.items.size == 1) "" else "s"}" +
                            (activeStream?.let { " • ${it.sourceName} (${it.qualityBadge})" }.orEmpty()),
                        style = MaterialTheme.typography.bodySmall,
                        color = PlayerColors.TextMuted,
                    )
                }
                TextButton(onClick = onClear, enabled = !queueState.isEmpty) {
                    Text("Clear", color = PlayerColors.Error, style = MaterialTheme.typography.labelMedium)
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text("Autoplay radio continuation", style = MaterialTheme.typography.bodyMedium, color = PlayerColors.TextSecondary)
                Switch(checked = queueState.autoRadioEnabled, onCheckedChange = onAutoRadioChanged)
            }

            HorizontalDivider(color = PlayerColors.Hairline, modifier = Modifier.padding(vertical = 4.dp))

            if (queueState.isEmpty) {
                Text(
                    "Your queue is empty. Tap any song to start playing.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = PlayerColors.TextMuted,
                    modifier = Modifier.padding(24.dp),
                )
            } else {
                LazyColumn(modifier = Modifier.fillMaxWidth()) {
                    itemsIndexed(queueState.items, key = { idx, t -> "${idx}_${t.stableKey}" }) { idx, track ->
                        val isCurrent = idx == queueState.currentIndex
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 2.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(if (isCurrent) PlayerColors.Accent.copy(alpha = 0.16f) else Color.Transparent)
                                .clickable { onJumpTo(idx) }
                                .padding(start = 10.dp, end = 2.dp, top = 6.dp, bottom = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            ArtworkImage(
                                url = track.artworkUrl,
                                contentDescription = track.title,
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier.size(44.dp),
                            )
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    track.title,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = if (isCurrent) PlayerColors.Accent else Color.White,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    track.artist,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = PlayerColors.TextMuted,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            IconButton(onClick = { onMove(idx, idx - 1) }, enabled = idx > 0, modifier = Modifier.size(32.dp)) {
                                Icon(AppIcons.ArrowUp, contentDescription = "Move up", tint = if (idx > 0) PlayerColors.TextSecondary else Color.White.copy(alpha = 0.2f), modifier = Modifier.size(18.dp))
                            }
                            IconButton(onClick = { onMove(idx, idx + 1) }, enabled = idx < queueState.items.lastIndex, modifier = Modifier.size(32.dp)) {
                                Icon(AppIcons.ArrowDown, contentDescription = "Move down", tint = if (idx < queueState.items.lastIndex) PlayerColors.TextSecondary else Color.White.copy(alpha = 0.2f), modifier = Modifier.size(18.dp))
                            }
                            IconButton(onClick = { onRemove(idx) }, modifier = Modifier.size(32.dp)) {
                                Icon(AppIcons.Close, contentDescription = "Remove", tint = PlayerColors.Error, modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
        }
    }
}
