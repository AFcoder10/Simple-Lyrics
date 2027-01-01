package com.lyrq.player.ui.nowplaying

import android.graphics.Bitmap
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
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
import com.lyrq.player.core.QueueTrack

private val UpNextEase = CubicBezierEasing(0.32f, 0f, 0.22f, 1f)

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
    accentColor: Color? = null,
    modifier: Modifier = Modifier,
) {
    // Keep last track & artwork alive during fade-out so the exit never snaps blank.
    var displayTrack by remember { mutableStateOf(nextTrack) }
    var displayBmp by remember { mutableStateOf(artwork ?: nextTrack?.icon) }
    if (nextTrack != null) {
        displayTrack = nextTrack
        displayBmp = artwork ?: nextTrack.icon
    }

    AnimatedVisibility(
        visible = visible && displayTrack != null,
        enter = fadeIn(tween(durationMillis = 520, easing = UpNextEase)) +
            slideInVertically(tween(durationMillis = 520, easing = UpNextEase)) { -it / 4 },
        exit = fadeOut(tween(durationMillis = 420, easing = UpNextEase)) +
            slideOutVertically(tween(durationMillis = 420, easing = UpNextEase)) { -it / 5 },
        modifier = modifier,
    ) {
        val track = displayTrack ?: return@AnimatedVisibility
        val thumb = remember(displayBmp) { displayBmp?.asImageBitmap() }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 2.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(Color(0x66121216))
                .border(0.7.dp, Color(0x22FFFFFF), RoundedCornerShape(12.dp))
                .clickable { onClick(track) }
                .padding(horizontal = 10.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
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
                        fontSize = 16.sp,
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
                    fontSize = 8.5.sp,
                    letterSpacing = 0.9.sp,
                    color = accentColor?.copy(alpha = 0.88f) ?: Color.White.copy(alpha = 0.48f),
                    maxLines = 1,
                )
                FadingMarqueeText(
                    text = track.title,
                    style = TextStyle(
                        fontFamily = DisplayFont,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.5.sp,
                        color = Color.White,
                    ),
                )
                if (track.artist.isNotBlank()) {
                    FadingMarqueeText(
                        text = track.artist,
                        style = TextStyle(
                            fontFamily = InterFont,
                            fontWeight = FontWeight.Medium,
                            fontSize = 11.5.sp,
                            color = Color.White.copy(alpha = 0.64f),
                        ),
                    )
                }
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

/**
 * Balanced Up Next card sized to fill the landscape controls slot cleanly beneath the
 * shrunk hero artwork during the final 15s→2s outro window (unless controls are active).
 * Tapping skips straight to the upcoming track.
 */
@Composable
fun LandscapeUpNextCard(
    nextTrack: QueueTrack?,
    artwork: Bitmap?,
    visible: Boolean,
    onClick: (QueueTrack) -> Unit,
    accentColor: Color? = null,
    modifier: Modifier = Modifier,
) {
    // Keep last track & artwork alive during fade-out so the exit never snaps blank.
    var displayTrack by remember { mutableStateOf(nextTrack) }
    var displayBmp by remember { mutableStateOf(artwork ?: nextTrack?.icon) }
    if (nextTrack != null) {
        displayTrack = nextTrack
        displayBmp = artwork ?: nextTrack.icon
    }

    AnimatedVisibility(
        visible = visible && displayTrack != null,
        enter = fadeIn(tween(durationMillis = 480, delayMillis = 120, easing = UpNextEase)) +
            slideInVertically(tween(durationMillis = 480, delayMillis = 120, easing = UpNextEase)) { it / 6 },
        exit = fadeOut(tween(durationMillis = 380, easing = UpNextEase)) +
            slideOutVertically(tween(durationMillis = 380, easing = UpNextEase)) { it / 6 },
        modifier = modifier,
    ) {
        val track = displayTrack ?: return@AnimatedVisibility
        val thumb = remember(displayBmp) { displayBmp?.asImageBitmap() }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(114.dp)
                .padding(horizontal = 8.dp),
            contentAlignment = Alignment.Center,
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color(0x2E000000))
                    .border(0.8.dp, Color(0x1EFFFFFF), RoundedCornerShape(16.dp))
                    .clickable { onClick(track) }
                    .padding(horizontal = 12.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier
                        .size(56.dp)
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
                            color = Color.White.copy(alpha = 0.50f),
                            fontSize = 24.sp,
                        )
                    }
                }

                Spacer(Modifier.width(12.dp))

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = "UP NEXT",
                        fontFamily = InterFont,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 9.5.sp,
                        letterSpacing = 1.0.sp,
                        color = accentColor?.copy(alpha = 0.88f) ?: Color.White.copy(alpha = 0.50f),
                        maxLines = 1,
                    )
                    FadingMarqueeText(
                        text = track.title,
                        style = TextStyle(
                            fontFamily = DisplayFont,
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.5.sp,
                            color = Color.White,
                        ),
                    )
                    if (track.artist.isNotBlank()) {
                        FadingMarqueeText(
                            text = track.artist,
                            style = TextStyle(
                                fontFamily = InterFont,
                                fontWeight = FontWeight.Medium,
                                fontSize = 12.5.sp,
                                color = Color.White.copy(alpha = 0.66f),
                            ),
                        )
                    }
                }

                Spacer(Modifier.width(6.dp))

                Text(
                    text = "›",
                    fontFamily = InterFont,
                    fontWeight = FontWeight.Medium,
                    fontSize = 18.sp,
                    color = Color.White.copy(alpha = 0.45f),
                )
            }
        }
    }
}
