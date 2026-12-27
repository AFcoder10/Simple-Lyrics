package com.lyrq.app.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lyrq.app.core.QueueTrack

/**
 * Returns upcoming tracks strictly after the active queue item.
 * If the player does not mark an active item, returns an empty list so
 * we never accidentally show already-played history or the current song.
 */
fun upcomingQueueTracks(queue: List<QueueTrack>): List<QueueTrack> {
    if (queue.isEmpty()) return emptyList()
    val currentIdx = queue.indexOfFirst { it.isCurrent }
    if (currentIdx < 0) return emptyList()
    return queue.drop(currentIdx + 1).filter {
        it.title.isNotBlank() && it.title != "Unknown track"
    }
}

/**
 * Minimal full-width Up Next strip shown directly below NowPlayingHeader in portrait.
 * Auto-hides cleanly when there are no upcoming tracks.
 */
@Composable
fun UpNextStrip(
    upcoming: List<QueueTrack>,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val next = upcoming.firstOrNull()
    AnimatedVisibility(
        visible = next != null,
        enter = fadeIn(tween(220)) + expandVertically(tween(240)),
        exit = fadeOut(tween(180)) + shrinkVertically(tween(200)),
        modifier = modifier,
    ) {
        if (next != null) {
            val thumb = remember(next.icon) { next.icon?.asImageBitmap() }
            val lineText = if (next.artist.isNotBlank()) "${next.title} · ${next.artist}" else next.title
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 16.dp, bottom = 4.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(onClick = onClick)
                    .padding(horizontal = 6.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(20.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(Color(0x1EFFFFFF)),
                    contentAlignment = Alignment.Center,
                ) {
                    if (thumb != null) {
                        Image(
                            bitmap = thumb,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else {
                        Text(
                            text = "♪",
                            color = Color.White.copy(alpha = 0.55f),
                            fontSize = 11.sp,
                        )
                    }
                }

                Spacer(Modifier.width(8.dp))

                Text(
                    text = "UP NEXT",
                    fontFamily = InterFont,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 10.sp,
                    letterSpacing = 0.9.sp,
                    color = Color.White.copy(alpha = 0.44f),
                    maxLines = 1,
                )

                Spacer(Modifier.width(7.dp))

                Box(modifier = Modifier.weight(1f)) {
                    FadingMarqueeText(
                        text = lineText,
                        style = TextStyle(
                            fontFamily = InterFont,
                            fontWeight = FontWeight.Medium,
                            fontSize = 12.5.sp,
                            color = Color.White.copy(alpha = 0.80f),
                        ),
                    )
                }

                Spacer(Modifier.width(6.dp))

                Text(
                    text = if (upcoming.size > 1) "${upcoming.size} ›" else "›",
                    fontFamily = InterFont,
                    fontWeight = FontWeight.Medium,
                    fontSize = 12.sp,
                    color = Color.White.copy(alpha = 0.40f),
                )
            }
        }
    }
}

/**
 * Opaque dark modal sheet matching LyricsSourceSheet for browsing and jumping
 * to any upcoming track in the player's MediaSession queue.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UpNextSheet(
    upcoming: List<QueueTrack>,
    onSelectTrack: (QueueTrack) -> Unit,
    onDismiss: () -> Unit,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val cardBorder = Color(0x1CFFFFFF)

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
                text = "Up Next",
                fontFamily = DisplayFont,
                fontWeight = FontWeight.Bold,
                fontSize = 20.sp,
                color = Color.White,
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = if (upcoming.size == 1) "1 track upcoming" else "${upcoming.size} tracks upcoming",
                fontFamily = InterFont,
                fontSize = 12.sp,
                color = Color.White.copy(alpha = 0.5f),
            )
            Spacer(Modifier.height(14.dp))

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 420.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(bottom = 18.dp),
            ) {
                itemsIndexed(upcoming, key = { idx, item -> "${item.id}_$idx" }) { index, track ->
                    val thumb = remember(track.icon) { track.icon?.asImageBitmap() }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (index == 0) Color(0x20FFFFFF) else Color(0x12FFFFFF))
                            .border(0.8.dp, cardBorder, RoundedCornerShape(14.dp))
                            .clickable { onSelectTrack(track) }
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .size(42.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(Color(0x1CFFFFFF)),
                            contentAlignment = Alignment.Center,
                        ) {
                            if (thumb != null) {
                                Image(
                                    bitmap = thumb,
                                    contentDescription = null,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize(),
                                )
                            } else {
                                Text(
                                    text = "♪",
                                    color = Color.White.copy(alpha = 0.45f),
                                    fontSize = 18.sp,
                                )
                            }
                        }

                        Spacer(Modifier.width(12.dp))

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = track.title,
                                fontFamily = DisplayFont,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 14.5.sp,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            if (track.artist.isNotBlank()) {
                                Spacer(Modifier.height(1.dp))
                                Text(
                                    text = track.artist,
                                    fontFamily = InterFont,
                                    fontSize = 12.sp,
                                    color = Color.White.copy(alpha = 0.55f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }

                        if (index == 0) {
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "NEXT",
                                fontFamily = InterFont,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 10.sp,
                                letterSpacing = 0.8.sp,
                                color = Color.White.copy(alpha = 0.55f),
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Compact Up Next card rendered beneath the shrunk hero artwork in landscape
 * during the track's final 15s→2s outro window (unless playback controls are active).
 * Tapping skips straight to the upcoming track.
 */
@Composable
fun LandscapeUpNextCard(
    nextTrack: QueueTrack?,
    visible: Boolean,
    onClick: (QueueTrack) -> Unit,
    modifier: Modifier = Modifier,
) {
    AnimatedVisibility(
        visible = visible && nextTrack != null,
        enter = fadeIn(tween(320)),
        exit = fadeOut(tween(240)),
        modifier = modifier,
    ) {
        if (nextTrack != null) {
            val thumb = remember(nextTrack.icon) { nextTrack.icon?.asImageBitmap() }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 14.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color(0x28000000))
                    .border(0.8.dp, Color(0x1CFFFFFF), RoundedCornerShape(14.dp))
                    .clickable { onClick(nextTrack) }
                    .padding(horizontal = 10.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(7.dp))
                        .background(Color(0x1EFFFFFF)),
                    contentAlignment = Alignment.Center,
                ) {
                    if (thumb != null) {
                        Image(
                            bitmap = thumb,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else {
                        Text(
                            text = "♪",
                            color = Color.White.copy(alpha = 0.50f),
                            fontSize = 19.sp,
                        )
                    }
                }

                Spacer(Modifier.width(10.dp))

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(1.dp),
                ) {
                    Text(
                        text = "UP NEXT",
                        fontFamily = InterFont,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 9.5.sp,
                        letterSpacing = 0.9.sp,
                        color = Color.White.copy(alpha = 0.48f),
                        maxLines = 1,
                    )
                    FadingMarqueeText(
                        text = nextTrack.title,
                        style = TextStyle(
                            fontFamily = DisplayFont,
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp,
                            color = Color.White,
                        ),
                    )
                    if (nextTrack.artist.isNotBlank()) {
                        FadingMarqueeText(
                            text = nextTrack.artist,
                            style = TextStyle(
                                fontFamily = InterFont,
                                fontWeight = FontWeight.Medium,
                                fontSize = 11.5.sp,
                                color = Color.White.copy(alpha = 0.62f),
                            ),
                        )
                    }
                }
            }
        }
    }
}
