package com.lyrq.app.ui

import android.graphics.Bitmap
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.Crossfade
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lyrq.app.core.MediaState
import kotlin.math.cos
import kotlin.math.sin

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun NowPlayingHeader(
    mediaState: MediaState,
    artwork: Bitmap?,
    squareVideoUrl: String? = null,
    animatedArtworkEnabled: Boolean = false,
    onArtworkClick: () -> Unit,
    onSettingsClick: () -> Unit,
    sharedTransitionScope: SharedTransitionScope? = null,
    animatedVisibilityScope: AnimatedVisibilityScope? = null,
    modifier: Modifier = Modifier,
) {
    val imageBitmap = remember(artwork) { artwork?.asImageBitmap() }

    val artworkSharedMod = if (sharedTransitionScope != null && animatedVisibilityScope != null) {
        with(sharedTransitionScope) {
            Modifier.sharedBounds(
                sharedContentState = rememberSharedContentState(key = "album_art"),
                animatedVisibilityScope = animatedVisibilityScope,
                boundsTransform = { _, _ -> tween(durationMillis = 480) },
                resizeMode = SharedTransitionScope.ResizeMode.ScaleToBounds(ContentScale.Crop, Alignment.Center),
            )
        }
    } else {
        Modifier
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(start = 20.dp, end = 16.dp, top = 12.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Artwork thumbnail (200% larger: 136dp + minimal 6dp corner curve + live square video!)
        Box(
            modifier = Modifier
                .size(136.dp)
                .then(artworkSharedMod)
                .clip(RoundedCornerShape(6.dp))
                .background(Color.White.copy(alpha = 0.1f))
                .clickable(enabled = !mediaState.isEmpty, onClick = onArtworkClick),
            contentAlignment = Alignment.Center,
        ) {
            val staticContent: @Composable () -> Unit = {
                Crossfade(
                    targetState = imageBitmap,
                    animationSpec = tween(durationMillis = 520),
                    label = "header_art_fade",
                ) { bmp ->
                    if (bmp != null) {
                        Image(
                            bitmap = bmp,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize(),
                        )
                    } else {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text(
                                text = "♪",
                                color = Color.White.copy(alpha = 0.35f),
                                fontSize = 26.sp,
                            )
                        }
                    }
                }
            }

            if (animatedArtworkEnabled && !squareVideoUrl.isNullOrBlank()) {
                SquareAnimatedArtworkPlayer(
                    url = squareVideoUrl,
                    isPlaying = mediaState.isPlaying,
                    placeholder = staticContent,
                )
            } else {
                staticContent()
            }
        }

        Spacer(modifier = Modifier.width(14.dp))

        // Title + Artist
        AnimatedContent(
            targetState = mediaState.trackKey,
            transitionSpec = { fadeIn() togetherWith fadeOut() },
            modifier = Modifier.weight(1f),
            label = "header_track",
        ) { _ ->
            Column {
                Text(
                    text = if (mediaState.isEmpty) "Lyrq" else mediaState.title,
                    fontFamily = DisplayFont,
                    color = Color.White,
                    fontSize = 22.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.basicMarquee(iterations = Int.MAX_VALUE),
                )
                if (!mediaState.isEmpty && mediaState.artist.isNotBlank()) {
                    Text(
                        text = mediaState.artist,
                        fontFamily = InterFont,
                        color = Color.White.copy(alpha = 0.65f),
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        Spacer(modifier = Modifier.width(8.dp))

        // Settings gear button
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .clickable(onClick = onSettingsClick),
            contentAlignment = Alignment.Center,
        ) {
            GearIcon(
                color = Color.White.copy(alpha = 0.72f),
                modifier = Modifier.size(22.dp),
            )
        }
    }
}

@Composable
private fun GearIcon(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val cx = size.width / 2f
        val cy = size.height / 2f
        val rOuter = size.minDimension * 0.42f
        val rInner = size.minDimension * 0.28f
        val stroke = size.minDimension * 0.10f

        drawCircle(
            color = color,
            radius = rInner,
            center = Offset(cx, cy),
            style = Stroke(width = stroke),
        )
        for (i in 0 until 8) {
            val angle = (i * Math.PI / 4.0).toFloat()
            val start = Offset(
                cx + cos(angle) * (rInner + stroke * 0.35f),
                cy + sin(angle) * (rInner + stroke * 0.35f),
            )
            val end = Offset(cx + cos(angle) * rOuter, cy + sin(angle) * rOuter)
            drawLine(color = color, start = start, end = end, strokeWidth = stroke * 1.15f)
        }
    }
}
