package com.lyrq.player.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.lyrq.player.data.sources.AddonClient
import com.lyrq.player.data.sources.AddonStore
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddonsSheet(
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val addons by AddonStore.addons.collectAsState()
    val scope = rememberCoroutineScope()
    var urlInput by remember { mutableStateOf("") }
    var statusMsg by remember { mutableStateOf<String?>(null) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = PlayerColors.SurfaceGrouped,
        contentColor = Color.White,
        shape = RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp),
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = LayoutTokens.PageGutter, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Sources & Addons", style = MaterialTheme.typography.titleLarge, color = Color.White)
            Text(
                "Paste any open BitChord-compatible manifest.json URL. Enabled addons are tried by priority before YouTube Music.",
                style = MaterialTheme.typography.bodySmall,
                color = PlayerColors.TextSecondary,
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedTextField(
                    value = urlInput,
                    onValueChange = { urlInput = it },
                    placeholder = { Text("https://server/manifest.json", style = MaterialTheme.typography.bodySmall) },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
                Button(
                    onClick = {
                        val raw = urlInput.trim()
                        if (raw.isEmpty()) return@Button
                        statusMsg = "Checking manifest…"
                        scope.launch {
                            AddonClient.healthCheck(raw).onSuccess { health ->
                                AddonStore.upsert(health.manifest)
                                statusMsg = buildString {
                                    append("Added ${health.manifest.name} (${health.latencyMs} ms)")
                                    if (health.manifest.supportsAuth) {
                                        append(" · auth required")
                                    }
                                }
                                urlInput = ""
                            }.onFailure { e ->
                                statusMsg = "Failed: ${e.message}"
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = PlayerColors.Primary, contentColor = PlayerColors.OnPrimary),
                    shape = CircleShape,
                ) { Text("Add") }
            }

            statusMsg?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = PlayerColors.TextSecondary)
            }

            HorizontalDivider(color = PlayerColors.Outline, thickness = 0.5.dp)

            if (addons.isEmpty()) {
                Text("No addons configured. Streaming via YouTube Music.", style = MaterialTheme.typography.bodyMedium, color = PlayerColors.TextSecondary)
            } else {
                addons.forEachIndexed { idx, addon ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(PlayerColors.SurfaceElevated)
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                                Text(addon.name, style = MaterialTheme.typography.titleSmall, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    addon.baseUrl + if (addon.supportsAuth) " · auth required" else "",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (addon.supportsAuth) PlayerColors.Error else PlayerColors.TextSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            MonochromeSwitch(
                                checked = addon.enabled,
                                onCheckedChange = { AddonStore.setEnabled(addon.id, it) },
                            )
                        }
                        Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                            IconButton(onClick = { AddonStore.move(idx, idx - 1) }, enabled = idx > 0, modifier = Modifier.size(32.dp)) {
                                Icon(AppIcons.ArrowUp, contentDescription = "Higher priority", tint = if (idx > 0) PlayerColors.TextSecondary else Color.White.copy(alpha = 0.18f), modifier = Modifier.size(16.dp))
                            }
                            IconButton(onClick = { AddonStore.move(idx, idx + 1) }, enabled = idx < addons.lastIndex, modifier = Modifier.size(32.dp)) {
                                Icon(AppIcons.ArrowDown, contentDescription = "Lower priority", tint = if (idx < addons.lastIndex) PlayerColors.TextSecondary else Color.White.copy(alpha = 0.18f), modifier = Modifier.size(16.dp))
                            }
                            TextButton(onClick = { AddonStore.remove(addon.id) }) {
                                Text("Remove", color = PlayerColors.Error, style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(18.dp))
        }
    }
}
