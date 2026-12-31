package com.lyrq.player.ui.nowplaying

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lyrq.player.core.LyricsTimingType
import com.lyrq.player.data.providers.LyricsProviderCatalog

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LyricsSourceSheet(
    providerOrder: List<String>,
    activeProviderLabel: String?,
    activeTimingType: LyricsTimingType? = null,
    loadingProviderId: String?,
    statusMessage: String?,
    onSelectProvider: (String) -> Unit,
    onSelectAuto: () -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val glassCardBorder = Color(0x1CFFFFFF)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = Color(0xFF14141A),
        scrimColor = Color(0x66000000),
        tonalElevation = 0.dp,
        contentColor = Color.White,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp),
        ) {
            Text(
                text = "Switch Lyrics",
                fontFamily = DisplayFont,
                fontWeight = FontWeight.Bold,
                fontSize = 20.sp,
                color = Color.White,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = statusMessage ?: "Pick a source for this song. Your choice is saved in cache.",
                fontFamily = InterFont,
                fontSize = 12.sp,
                color = if (statusMessage != null) Color(0xFFFFB74D) else Color.White.copy(alpha = 0.5f),
            )
            Spacer(Modifier.height(14.dp))

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 420.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(bottom = 18.dp),
            ) {
                item(key = "auto_best") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color(0x1CFFFFFF))
                            .border(0.8.dp, glassCardBorder, RoundedCornerShape(14.dp))
                            .clickable(enabled = loadingProviderId == null, onClick = onSelectAuto)
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Auto (Best Sync)",
                                fontFamily = DisplayFont,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 15.sp,
                                color = Color.White,
                            )
                            Text(
                                text = "Clear override and pick best available lyrics",
                                fontFamily = InterFont,
                                fontSize = 11.sp,
                                color = Color.White.copy(alpha = 0.5f),
                            )
                        }
                        if (loadingProviderId == "auto") {
                            CircularProgressIndicator(
                                color = Color.White,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }

                items(providerOrder, key = { it }) { id ->
                    val meta = LyricsProviderCatalog.metaOf(id) ?: return@items
                    val isActive = activeProviderLabel == meta.displayName
                    val isLoading = loadingProviderId == id
                    val bg = if (isActive) Color(0x28FFFFFF) else Color(0x14FFFFFF)
                    val border = if (isActive) Color(0x381DB954) else Color(0x14FFFFFF)

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(bg)
                            .border(0.8.dp, border, RoundedCornerShape(14.dp))
                            .clickable(enabled = loadingProviderId == null) { onSelectProvider(id) }
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = meta.displayName,
                                fontFamily = DisplayFont,
                                fontWeight = if (isActive) FontWeight.Bold else FontWeight.SemiBold,
                                fontSize = 15.sp,
                                color = if (isActive) Color(0xFF1DB954) else Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = meta.formats,
                                fontFamily = InterFont,
                                fontSize = 11.sp,
                                color = Color.White.copy(alpha = 0.5f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }

                        Spacer(Modifier.width(8.dp))

                        if (isLoading) {
                            CircularProgressIndicator(
                                color = Color.White,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(18.dp),
                            )
                        } else if (isActive) {
                            val badgeLabel = when (activeTimingType) {
                                LyricsTimingType.WORD -> "WORD"
                                LyricsTimingType.LINE -> "LINE"
                                LyricsTimingType.NONE -> "PLAIN"
                                null -> null
                            }
                            if (badgeLabel != null) {
                                Box(
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(Color(0x261DB954))
                                        .padding(horizontal = 6.dp, vertical = 2.dp),
                                ) {
                                    Text(
                                        text = badgeLabel,
                                        fontFamily = InterFont,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 9.sp,
                                        color = Color(0xFF1DB954),
                                    )
                                }
                                Spacer(Modifier.width(6.dp))
                            }
                            Text(
                                text = "ACTIVE",
                                fontFamily = InterFont,
                                fontWeight = FontWeight.Bold,
                                fontSize = 10.sp,
                                color = Color(0xFF1DB954),
                            )
                        }
                    }
                }
            }
        }
    }
}
