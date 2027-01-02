package com.lyrq.player.ui

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lyrq.player.core.Track

/**
 * Exact Apple Music floating live-blurred glass Mini-Player pill (`am_home.png`):
 * - 58.dp tall CircleShape pill, 42.dp cover (8.dp radius), Title + E badge + Artist,
 *   Play/Pause + double-triangle Next (no vertical bar), NO progress hairline.
 * - Swipe left/right to skip; tap to launch fluid spring artwork expansion into Now Playing.
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun MiniPlayerPill(
    track: Track,
    backdrop: AppBackdrop,
    isPlaying: Boolean,
    progressProvider: () -> Float,
    onTogglePlay: () -> Unit,
    onSkipNext: () -> Unit,
    onSkipPrev: () -> Unit,
    onExpand: () -> Unit,
    sharedTransitionScope: SharedTransitionScope? = null,
    animatedVisibilityScope: AnimatedVisibilityScope? = null,
    modifier: Modifier = Modifier,
) {
    val blurOn = LocalLiveBlurEnabled.current
    val interaction = remember { MutableInteractionSource() }
    val playInteraction = remember { MutableInteractionSource() }
    val nextInteraction = remember { MutableInteractionSource() }
    val capsuleShape = CircleShape
    val artShape = RoundedCornerShape(8.dp)
    var dragTotal by remember { mutableFloatStateOf(0f) }

    val artSharedMod = if (sharedTransitionScope != null && animatedVisibilityScope != null) {
        with(sharedTransitionScope) {
            Modifier.sharedBounds(
                sharedContentState = rememberSharedContentState(key = "np_album_art"),
                animatedVisibilityScope = animatedVisibilityScope,
                boundsTransform = { _, _ ->
                    spring(
                        dampingRatio = 0.88f,
                        stiffness = Spring.StiffnessMediumLow,
                        visibilityThreshold = Rect(0.5f, 0.5f, 0.5f, 0.5f),
                    )
                },
                resizeMode = SharedTransitionScope.ResizeMode.ScaleToBounds(ContentScale.Crop, Alignment.Center),
                clipInOverlayDuringTransition = OverlayClip(artShape),
            )
        }
    } else {
        Modifier
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(58.dp)
            .pressScale(interaction, 0.975f)
            .liveGlassPill(
                backdrop = backdrop,
                shape = capsuleShape,
                blurEnabled = blurOn,
                tintAlpha = 0.44f,
                blurRadiusDp = 24f,
            )
            .pointerInput(track.stableKey) {
                detectHorizontalDragGestures(
                    onDragStart = { dragTotal = 0f },
                    onHorizontalDrag = { _, delta -> dragTotal += delta },
                    onDragEnd = {
                        when {
                            dragTotal < -90f -> onSkipNext()
                            dragTotal > 90f -> onSkipPrev()
                        }
                        dragTotal = 0f
                    },
                )
            }
            .clickable(interactionSource = interaction, indication = null, onClick = onExpand),
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(start = 14.dp, end = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .then(artSharedMod),
            ) {
                ArtworkImage(
                    url = track.artworkUrl,
                    contentDescription = track.title,
                    shape = artShape,
                    modifier = Modifier
                        .fillMaxSize()
                        .thumbnailBorder(artShape),
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Text(
                        text = track.title,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = PlayerColors.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (track.explicit) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(3.dp))
                                .background(Color.White.copy(alpha = 0.48f))
                                .padding(horizontal = 3.5.dp, vertical = 0.5.dp),
                        ) {
                            Text("E", fontSize = 8.5.sp, fontWeight = FontWeight.Bold, color = Color.Black)
                        }
                    }
                }
                Text(
                    text = track.artist,
                    style = MaterialTheme.typography.bodySmall,
                    color = PlayerColors.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            IconButton(
                onClick = onTogglePlay,
                interactionSource = playInteraction,
                modifier = Modifier
                    .size(38.dp)
                    .pressScale(playInteraction, 0.86f),
            ) {
                Icon(
                    imageVector = if (isPlaying) AppIcons.Pause else AppIcons.Play,
                    contentDescription = if (isPlaying) "Pause" else "Play",
                    tint = Color.White,
                    modifier = Modifier.size(22.dp),
                )
            }
            IconButton(
                onClick = onSkipNext,
                interactionSource = nextInteraction,
                modifier = Modifier
                    .size(38.dp)
                    .pressScale(nextInteraction, 0.86f),
            ) {
                // Double-triangle fast-forward matching Apple Music's mini-player (no vertical bar)
                Canvas(modifier = Modifier.size(21.dp)) {
                    val w = size.width
                    val h = size.height
                    val stroke = Stroke(width = w * 0.085f, join = StrokeJoin.Round, cap = StrokeCap.Round)
                    val p1 = Path().apply {
                        moveTo(w * 0.10f, h * 0.24f)
                        lineTo(w * 0.49f, h * 0.50f)
                        lineTo(w * 0.10f, h * 0.76f)
                        close()
                    }
                    val p2 = Path().apply {
                        moveTo(w * 0.51f, h * 0.24f)
                        lineTo(w * 0.90f, h * 0.50f)
                        lineTo(w * 0.51f, h * 0.76f)
                        close()
                    }
                    drawPath(p1, Color.White)
                    drawPath(p1, Color.White, style = stroke)
                    drawPath(p2, Color.White)
                    drawPath(p2, Color.White, style = stroke)
                }
            }
        }
    }
}
