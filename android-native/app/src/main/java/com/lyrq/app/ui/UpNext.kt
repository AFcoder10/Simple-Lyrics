package com.lyrq.app.ui

import android.graphics.Bitmap
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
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
 * Overlay Up Next bar shown directly below NowPlayingHeader in portrait ONLY during the
 * song's final 15s→2s outro window. Never pushes lyrics down (LyricsView fades out beneath it)
 * and tapping immediately skips to the upcoming track.
 */
@Composable
fun PortraitUpNextOverlay(
    nextTrack: QueueTrack?,
    artwork: Bitmap?,
    visible: Boolean,
    onClick: (QueueTrack) -> Unit,
    modifier: Modifier = Modifier,
) {
    AnimatedVisibility(
        visible = visible && nextTrack != null,
        enter = fadeIn(tween(300)),
        exit = fadeOut(tween(240)),
        modifier = modifier,
    ) {
        if (nextTrack != null) {
            val effectiveBmp = artwork ?: nextTrack.icon
            val thumb = remember(effectiveBmp) { effectiveBmp?.asImageBitmap() }
            val lineText = if (nextTrack.artist.isNotBlank()) "${nextTrack.title} · ${nextTrack.artist}" else nextTrack.title
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 2.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0x22000000))
                    .border(0.7.dp, Color(0x18FFFFFF), RoundedCornerShape(12.dp))
                    .clickable { onClick(nextTrack) }
                    .padding(horizontal = 9.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(RoundedCornerShape(6.dp))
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
                            fontSize = 14.sp,
                        )
                    }
                }

                Spacer(Modifier.width(10.dp))

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(0.dp),
                ) {
                    Text(
                        text = "UP NEXT",
                        fontFamily = InterFont,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 9.sp,
                        letterSpacing = 0.9.sp,
                        color = Color.White.copy(alpha = 0.48f),
                        maxLines = 1,
                    )
                    FadingMarqueeText(
                        text = lineText,
                        style = TextStyle(
                            fontFamily = InterFont,
                            fontWeight = FontWeight.Medium,
                            fontSize = 12.5.sp,
                            color = Color.White.copy(alpha = 0.88f),
                        ),
                    )
                }

                Spacer(Modifier.width(6.dp))

                Text(
                    text = "›",
                    fontFamily = InterFont,
                    fontWeight = FontWeight.Medium,
                    fontSize = 16.sp,
                    color = Color.White.copy(alpha = 0.48f),
                )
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
    artwork: Bitmap?,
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
            val effectiveBmp = artwork ?: nextTrack.icon
            val thumb = remember(effectiveBmp) { effectiveBmp?.asImageBitmap() }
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
