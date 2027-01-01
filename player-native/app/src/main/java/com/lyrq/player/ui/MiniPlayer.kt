package com.lyrq.player.ui

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.lyrq.player.core.Track

/**
 * BitChord-inspired floating live-blurred glass Mini-Player capsule.
 * - Artwork is dead-centered vertically inside the 62.dp capsule and cleared from the left arc.
 * - Progress hairline overlays cleanly in draw-phase (zero recomposition, zero vertical shift).
 * - Swipe left/right to skip next/previous; tap to fluidly expand artwork into Now Playing.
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
    val artShape = RoundedCornerShape(10.dp)
    var dragTotal by remember { mutableFloatStateOf(0f) }
    val currentProgress = rememberUpdatedState(progressProvider)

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
            .height(62.dp)
            .pressScale(interaction, 0.975f)
            .liveGlassPill(
                backdrop = backdrop,
                shape = capsuleShape,
                blurEnabled = blurOn,
                tintAlpha = 0.44f,
                blurRadiusDp = 22f,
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
                .padding(start = 11.dp, end = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            // Outer Box owns sharedBounds so inner ArtworkImage clip/border never mismatches during morph.
            Box(
                modifier = Modifier
                    .size(42.dp)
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
                Text(
                    text = track.title,
                    style = MaterialTheme.typography.titleSmall,
                    color = PlayerColors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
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
                    .size(40.dp)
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
                    .size(40.dp)
                    .pressScale(nextInteraction, 0.86f),
            ) {
                Icon(
                    imageVector = AppIcons.SkipNext,
                    contentDescription = "Next",
                    tint = Color.White,
                    modifier = Modifier.size(20.dp),
                )
            }
        }

        // Whisper-thin progress hairline drawn strictly in draw phase at bottom without shifting content.
        Canvas(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .padding(start = 65.dp, end = 24.dp, bottom = 3.dp)
                .height(2.dp),
        ) {
            val r = CornerRadius(size.height * 0.5f, size.height * 0.5f)
            drawRoundRect(
                color = Color.White.copy(alpha = 0.14f),
                topLeft = Offset.Zero,
                size = size,
                cornerRadius = r,
            )
            val p = currentProgress.value().coerceIn(0f, 1f)
            if (p > 0.002f) {
                drawRoundRect(
                    color = Color.White.copy(alpha = 0.90f),
                    topLeft = Offset.Zero,
                    size = Size(size.width * p, size.height),
                    cornerRadius = r,
                )
            }
        }
    }
}
