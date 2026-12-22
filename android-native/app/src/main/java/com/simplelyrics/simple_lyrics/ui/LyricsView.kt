package com.simplelyrics.simple_lyrics.ui

import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.BlurredEdgeTreatment
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.simplelyrics.simple_lyrics.core.LyricsData
import com.simplelyrics.simple_lyrics.core.LyricsLine
import com.simplelyrics.simple_lyrics.core.LyricsLineAlignment
import com.simplelyrics.simple_lyrics.core.LyricsTimingType
import com.simplelyrics.simple_lyrics.core.LyricsWord
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/** Smooth trigonometric 0 -> 1 ease-in-out curve (zero slope at both ends). */
private val CosineEaseInOut = Easing { t ->
    0.5f * (1f - cos(Math.PI * t).toFloat())
}

/** Smooth trigonometric 0 -> 1 -> 0 bell curve (sin²(πt)). */
private fun smoothBell010(t: Float): Float {
    if (t <= 0f || t >= 1f) return 0f
    val s = sin(Math.PI * t).toFloat()
    return s * s
}

/**
 * Asymmetric bounce envelope: smooth rise over the word/letter duration,
 * followed by a slow, calm 2.0s cosine settle back to 0.
 */
private fun slowSettlePulse(
    posSeconds: Double,
    startTime: Double,
    endTime: Double,
    settleSeconds: Double = 2.0,
): Float {
    val dur = (endTime - startTime).coerceAtLeast(0.08)
    val elapsed = posSeconds - startTime
    if (elapsed <= 0.0) return 0f
    if (elapsed < dur) {
        val t = (elapsed / dur).toFloat().coerceIn(0f, 1f)
        return 0.5f * (1f - cos(Math.PI * t).toFloat())
    }
    val after = elapsed - dur
    if (after >= settleSeconds) return 0f
    val t = (after / settleSeconds).toFloat().coerceIn(0f, 1f)
    return 0.5f * (1f + cos(Math.PI * t).toFloat())
}

/** Weighty, smooth critically-damped spring matching Flutter auto-scroll. */
private val AutoScrollSpring = spring<Float>(
    dampingRatio = 0.98f,
    stiffness = 46f,
)

private const val SCROLL_LEAD_SEC = 0.30
private const val FILL_LEAD_SEC = 0.0
private const val UNBLUR_LEAD_SEC = 0.20
private const val LOCK_ZONE_FRACTION = 0.18f

private const val WAVE_STAGGER_SEC = 0.045f
private const val WAVE_MAX_LINES = 6
private const val WAVE_MAX_POS_AMP = 42f
private const val WAVE_MAX_NEG_AMP = 28f
private const val WAVE_MAX_HISTORY_SEC = 0.65f

private data class ScrollSample(val timeSec: Float, val offsetPx: Float)

/**
 * Non-blocking, discontinuity-free scroll-history wave tracker matching Flutter's
 * _LyricsWaveController. Measures real scroll delta from matching visible items so
 * `firstVisibleItemIndex` crossings NEVER spike or jitter.
 */
private class DominoWaveTracker {
    private val samples = ArrayDeque<ScrollSample>()
    private val prevItemOffsets = mutableMapOf<Int, Int>()
    private var cumulativeScrollPx = 0f
    private var lastScrollMoveSec = -10f
    private var startNs = System.nanoTime()
    private val smoothedDy = mutableMapOf<Int, Float>()

    fun nowSec(): Float = (System.nanoTime() - startNs) / 1_000_000_000f

    fun recordVisibleItems(
        visibleItems: List<androidx.compose.foundation.lazy.LazyListItemInfo>,
        timeSec: Float,
    ) {
        if (visibleItems.isEmpty()) return

        // Compute true frame-to-frame scroll delta from ANY item visible in both frames
        // (avoids the jump caused by multiplying firstVisibleItemIndex * constant height).
        var deltaSum = 0f
        var matchCount = 0
        for (item in visibleItems) {
            val prevOffset = prevItemOffsets[item.index]
            if (prevOffset != null) {
                deltaSum += (prevOffset - item.offset).toFloat()
                matchCount++
            }
        }

        prevItemOffsets.clear()
        for (item in visibleItems) {
            prevItemOffsets[item.index] = item.offset
        }

        if (matchCount > 0) {
            val frameDelta = deltaSum / matchCount
            // Ignore impossible teleport jumps (e.g. initial seek / scrollToItem)
            if (abs(frameDelta) < 250f) {
                cumulativeScrollPx += frameDelta
                if (abs(frameDelta) > 0.25f) {
                    lastScrollMoveSec = timeSec
                }
            } else {
                samples.clear()
                smoothedDy.clear()
            }
        }

        samples.addLast(ScrollSample(timeSec, cumulativeScrollPx))
        val cutoff = timeSec - WAVE_MAX_HISTORY_SEC
        while (samples.size > 2 && samples[1].timeSec <= cutoff) {
            samples.removeFirst()
        }
    }

    fun isSettled(timeSec: Float): Boolean =
        samples.isEmpty() || (timeSec - lastScrollMoveSec) > (WAVE_STAGGER_SEC * WAVE_MAX_LINES + 0.16f)

    fun reset() {
        samples.clear()
        prevItemOffsets.clear()
        smoothedDy.clear()
        cumulativeScrollPx = 0f
        lastScrollMoveSec = -10f
    }

    fun offsetForLine(itemIndex: Int, deltaLines: Int, timeSec: Float): Float {
        val rawTarget = if (deltaLines <= 0 || samples.size < 2 || isSettled(timeSec)) {
            0f
        } else {
            val clampedLines = deltaLines.coerceAtMost(WAVE_MAX_LINES)
            val delaySec = clampedLines * WAVE_STAGGER_SEC
            val currentOffset = samples.last().offsetPx
            val pastOffset = sampleAt(timeSec - delaySec)
            val rawDelta = currentOffset - pastOffset
            if (abs(rawDelta) < 0.15f) {
                0f
            } else {
                val limit = if (rawDelta >= 0f) WAVE_MAX_POS_AMP else WAVE_MAX_NEG_AMP
                (limit * rawDelta) / (limit + abs(rawDelta))
            }
        }

        // Exponentially smooth per-line output so delay transitions never jitter or snap
        val prev = smoothedDy[itemIndex] ?: 0f
        val next = prev + (rawTarget - prev) * 0.28f
        return if (abs(next) < 0.15f && abs(rawTarget) < 0.15f) {
            smoothedDy.remove(itemIndex)
            0f
        } else {
            smoothedDy[itemIndex] = next
            next
        }
    }

    private fun sampleAt(targetTime: Float): Float {
        if (targetTime <= samples.first().timeSec) return samples.first().offsetPx
        if (targetTime >= samples.last().timeSec) return samples.last().offsetPx
        for (i in samples.size - 2 downTo 0) {
            val a = samples[i]
            if (a.timeSec <= targetTime) {
                val b = samples[i + 1]
                val span = b.timeSec - a.timeSec
                val t = if (span > 1e-6f) (targetTime - a.timeSec) / span else 1f
                return a.offsetPx + (b.offsetPx - a.offsetPx) * t
            }
        }
        return samples.first().offsetPx
    }
}

private enum class LinePhase { PAST, ACTIVE, UPCOMING, FUTURE }

@Composable
fun LyricsView(
    trackKey: String,
    lyricsData: LyricsData?,
    positionMs: Long,
    isLoading: Boolean,
    errorMessage: String?,
    controlsVisible: Boolean,
    fontSizeSp: Float,
    romanizationEnabled: Boolean,
    performanceMode: Boolean,
    hapticEnabled: Boolean,
    onSeekMs: (Long) -> Unit,
    onLyricsInteraction: () -> Unit,
    modifier: Modifier = Modifier,
) {
    if (isLoading) {
        Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(
                color = Color.White.copy(alpha = 0.65f),
                strokeWidth = 2.5.dp,
            )
        }
        return
    }

    if (lyricsData == null || lyricsData.isEmpty) {
        Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(
                text = errorMessage ?: "Lyrics not found",
                fontFamily = InterFont,
                color = Color.White.copy(alpha = 0.45f),
                fontSize = 16.sp,
                fontWeight = FontWeight.Medium,
                textAlign = TextAlign.Center,
            )
        }
        return
    }

    val hasDuet = remember(lyricsData) {
        lyricsData.lines.any { it.alignment == LyricsLineAlignment.RIGHT }
    }

    val listState = rememberLazyListState()
    val isUserDragging by listState.interactionSource.collectIsDraggedAsState()
    val haptic = LocalHapticFeedback.current
    var viewportHeightPx by remember { mutableIntStateOf(0) }
    var manualScrollPause by remember { mutableStateOf(false) }
    var firstScroll by remember(trackKey, lyricsData) { mutableStateOf(true) }
    var lastScrolledLine by remember(trackKey, lyricsData) { mutableIntStateOf(-1) }

    // Non-blocking scroll-history domino wave tracker (only active while auto-scroll is active!)
    val waveTracker = remember(trackKey, lyricsData) { DominoWaveTracker() }
    var waveFrameTick by remember { mutableLongStateOf(0L) }
    val autoScrollActive = lyricsData.timingType != LyricsTimingType.NONE && !manualScrollPause && !firstScroll

    // Sample real scroll offset every frame while auto-scroll is active
    LaunchedEffect(autoScrollActive, trackKey, lyricsData) {
        if (!autoScrollActive) {
            waveTracker.reset()
            return@LaunchedEffect
        }
        while (true) {
            withFrameNanos { frameNs ->
                waveTracker.recordVisibleItems(
                    visibleItems = listState.layoutInfo.visibleItemsInfo,
                    timeSec = waveTracker.nowSec(),
                )
                waveFrameTick = frameNs
            }
        }
    }

    val posSeconds = positionMs / 1000.0
    val leadPosSeconds = posSeconds + SCROLL_LEAD_SEC

    val activeIndices = lyricsData.activeLineIndices(posSeconds)
    // Apply 0.30s early lead, strictly targeting main (non-background) lines for auto-scroll.
    val scrollFocusIndex = lyricsData.activeLineIndices(leadPosSeconds)
        .firstOrNull { !lyricsData.lines[it].isBackground }
        ?: lyricsData.lines.indexOfLast { !it.isBackground && it.startTime <= leadPosSeconds }
            .takeIf { it >= 0 }
        ?: lyricsData.lines.indexOfFirst { !it.isBackground }.coerceAtLeast(0)
    val visualFocusIndex = scrollFocusIndex

    // Only pause auto-scroll on real user finger drags — never on programmatic scroll.
    // Re-engage auto-scroll immediately if the active line enters the lock zone!
    LaunchedEffect(isUserDragging) {
        if (isUserDragging) {
            manualScrollPause = true
            onLyricsInteraction()
        } else if (manualScrollPause) {
            delay(2800L)
            manualScrollPause = false
        }
    }

    LaunchedEffect(manualScrollPause, scrollFocusIndex, viewportHeightPx) {
        if (!manualScrollPause || isUserDragging || viewportHeightPx <= 0) return@LaunchedEffect
        val item = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == scrollFocusIndex }
            ?: return@LaunchedEffect
        val topZone = viewportHeightPx * 0.08f
        val bottomZone = viewportHeightPx * 0.36f
        if (item.offset in topZone.toInt()..bottomZone.toInt()) {
            manualScrollPause = false
        }
    }

    // Reset scroll on track change
    LaunchedEffect(trackKey, lyricsData) {
        firstScroll = true
        lastScrolledLine = -1
        manualScrollPause = false
        listState.scrollToItem(0)
    }

    // Smooth early auto-scroll (0.3s lead) locking active line at 18% viewport height
    LaunchedEffect(lyricsData, scrollFocusIndex, manualScrollPause, viewportHeightPx) {
        if (lyricsData.timingType == LyricsTimingType.NONE) return@LaunchedEffect
        if (scrollFocusIndex < 0 || viewportHeightPx <= 0) return@LaunchedEffect
        if (manualScrollPause) return@LaunchedEffect
        if (!firstScroll && scrollFocusIndex == lastScrolledLine) return@LaunchedEffect

        val advancing = !firstScroll && scrollFocusIndex > lastScrolledLine
        if (hapticEnabled && !firstScroll && lastScrolledLine >= 0) {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
        lastScrolledLine = scrollFocusIndex

        val targetOffsetY = (viewportHeightPx * LOCK_ZONE_FRACTION).toInt()
        val visibleItem = listState.layoutInfo.visibleItemsInfo
            .firstOrNull { it.index == scrollFocusIndex }

        if (firstScroll) {
            firstScroll = false
            waveTracker.reset()
            listState.scrollToItem(
                index = scrollFocusIndex,
                scrollOffset = -targetOffsetY,
            )
            return@LaunchedEffect
        }

        // Scroll IMMEDIATELY at 0.3s lead — never blocked by wave animations!
        if (visibleItem != null) {
            val delta = (visibleItem.offset - targetOffsetY).toFloat()
            if (abs(delta) > 3f) {
                listState.animateScrollBy(
                    value = delta,
                    animationSpec = AutoScrollSpring,
                )
            }
        } else {
            listState.animateScrollToItem(
                index = scrollFocusIndex,
                scrollOffset = -targetOffsetY,
            )
        }
    }

    val bottomFadeAlpha by animateFloatAsState(
        targetValue = if (controlsVisible) 0f else 1f,
        animationSpec = tween(420, easing = CosineEaseInOut),
        label = "lyrics_bottom_fade",
    )

    Box(
        modifier = modifier
            .fillMaxSize()
            .onSizeChanged { viewportHeightPx = it.height }
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawWithContent {
                drawContent()
                val h = size.height.coerceAtLeast(1f)
                // Clean top fade just below the 136dp header artwork
                val topStop = 0.055f
                val fadeStart = ((h - 680f) / h).coerceIn(0.14f, 0.90f)
                val fadeEnd = ((h - 520f) / h).coerceIn(fadeStart, 0.98f)
                val bottomMask = Color.White.copy(alpha = bottomFadeAlpha)

                drawRect(
                    brush = Brush.verticalGradient(
                        0.0f to Color.Transparent,
                        topStop to Color.White,
                        fadeStart to Color.White,
                        fadeEnd to bottomMask,
                        1.0f to bottomMask,
                    ),
                    blendMode = BlendMode.DstIn,
                )
            },
    ) {
        LazyColumn(
            state = listState,
            contentPadding = PaddingValues(
                start = 28.dp,
                end = 28.dp,
                top = 36.dp,
                bottom = 260.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(24.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            itemsIndexed(
                items = lyricsData.lines,
                key = { idx, line -> "${idx}_${line.startTime}_${line.isBackground}" },
            ) { idx, line ->
                val isActive = idx in activeIndices ||
                    lyricsData.timingType == LyricsTimingType.NONE
                val isFocused = idx == visualFocusIndex
                val distance = abs(idx - visualFocusIndex)

                val phase = when {
                    isActive -> LinePhase.ACTIVE
                    posSeconds >= line.endTime -> LinePhase.PAST
                    distance <= 2 -> LinePhase.UPCOMING
                    else -> LinePhase.FUTURE
                }

                // Only blur while auto-scroll is active, and only AFTER a line ends or >0.2s ahead.
                val isWithinSharpWindow = posSeconds >= (line.startTime - UNBLUR_LEAD_SEC) &&
                    posSeconds < line.endTime
                val targetBlurDp = if (
                    autoScrollActive &&
                    !performanceMode &&
                    !isWithinSharpWindow &&
                    !isActive
                ) {
                    (distance * 2.5f).coerceIn(0f, 8f)
                } else {
                    0f
                }
                val blurDp by animateFloatAsState(
                    targetValue = targetBlurDp,
                    animationSpec = tween(680, easing = CosineEaseInOut),
                    label = "line_blur",
                )

                // Exact Flutter edge fade by distance (only while auto-scroll is active)
                val edgeFade = if (autoScrollActive) {
                    (1f - (distance / 15f)).coerceIn(0f, 1f)
                } else {
                    1f
                }

                // Non-blocking, discontinuity-free domino wave lag (ONLY while auto-scroll is active!)
                val dominoOffsetPx = if (autoScrollActive && idx > scrollFocusIndex && waveFrameTick >= 0L) {
                    waveTracker.offsetForLine(idx, idx - scrollFocusIndex, waveTracker.nowSec())
                } else {
                    0f
                }

                // Exact Flutter _InterludeDots before lines preceded by a >= 4.0s gap
                val prevEnd = if (idx > 0) lyricsData.lines[idx - 1].endTime else 0.0
                if (lyricsData.timingType != LyricsTimingType.NONE && line.startTime - prevEnd >= 4.0) {
                    InterludeDots(
                        posSeconds = posSeconds,
                        gapStart = prevEnd,
                        gapEnd = line.startTime,
                        hidden = manualScrollPause,
                    )
                }

                LyricsLineItem(
                    line = line,
                    timingType = lyricsData.timingType,
                    posSeconds = posSeconds,
                    isActive = isActive,
                    isFocused = isFocused,
                    phase = phase,
                    edgeFade = edgeFade,
                    hasDuet = hasDuet,
                    blurDp = blurDp,
                    dominoOffsetPx = dominoOffsetPx,
                    fontSizeSp = fontSizeSp,
                    romanizationEnabled = romanizationEnabled,
                    onClick = {
                        onLyricsInteraction()
                        if (lyricsData.timingType != LyricsTimingType.NONE) {
                            onSeekMs((line.startTime * 1000.0).toLong())
                        }
                    },
                )
            }

            if (lyricsData.songwriters.isNotEmpty() || !lyricsData.sourceProvider.isNullOrBlank()) {
                item(key = "songwriters_footer") {
                    Spacer(modifier = Modifier.height(16.dp))
                    if (lyricsData.songwriters.isNotEmpty()) {
                        Text(
                            text = "Written by: ${lyricsData.songwriters.joinToString(", ")}",
                            fontFamily = InterFont,
                            color = Color.White.copy(alpha = 0.50f),
                            fontSize = 16.sp,
                            fontWeight = FontWeight.SemiBold,
                            lineHeight = 22.sp,
                        )
                    }
                    if (!lyricsData.sourceProvider.isNullOrBlank()) {
                        if (lyricsData.songwriters.isNotEmpty()) {
                            Spacer(modifier = Modifier.height(6.dp))
                        }
                        Text(
                            text = "Lyrics by: ${lyricsData.sourceProvider}",
                            fontFamily = InterFont,
                            color = Color.White.copy(alpha = 0.36f),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            lineHeight = 18.sp,
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LyricsLineItem(
    line: LyricsLine,
    timingType: LyricsTimingType,
    posSeconds: Double,
    isActive: Boolean,
    isFocused: Boolean,
    phase: LinePhase,
    edgeFade: Float,
    hasDuet: Boolean,
    blurDp: Float,
    dominoOffsetPx: Float,
    fontSizeSp: Float,
    romanizationEnabled: Boolean,
    onClick: () -> Unit,
) {
    val isRight = line.alignment == LyricsLineAlignment.RIGHT
    val effectiveSize = if (line.isBackground) fontSizeSp * 0.72f else fontSizeSp
    val lineHeight = effectiveSize * 1.24f

    // Show romanized text IN PLACE of main lyrics when available and enabled
    val useRomanized = romanizationEnabled && !line.transliteratedText.isNullOrBlank()
    val displayText = if (useRomanized) line.transliteratedText!! else line.text
    val displayWords: List<LyricsWord> = if (useRomanized && !line.transliteratedWords.isNullOrEmpty()) {
        line.transliteratedWords
    } else if (useRomanized) {
        emptyList()
    } else {
        line.words
    }

    // Minimal subtle scale forward (1.008x) anchored to text side
    val targetScale = when {
        timingType == LyricsTimingType.NONE -> 1f
        isFocused && !line.isBackground -> 1.008f
        line.isBackground && phase == LinePhase.ACTIVE -> 1f
        line.isBackground -> 0.97f
        else -> 0.99f
    }
    val scale by animateFloatAsState(
        targetValue = targetScale,
        animationSpec = tween(720, easing = CosineEaseInOut),
        label = "line_scale",
    )

    val targetAlpha = when (phase) {
        LinePhase.ACTIVE -> if (line.isBackground) 0.88f else 1f
        LinePhase.UPCOMING -> (if (line.isBackground) 0.34f else 0.48f) * edgeFade
        LinePhase.FUTURE -> (if (line.isBackground) 0.20f else 0.32f) * edgeFade
        LinePhase.PAST -> (if (line.isBackground) 0.16f else 0.22f) * edgeFade
    }
    val lineAlpha by animateFloatAsState(
        targetValue = targetAlpha,
        animationSpec = tween(700, easing = CosineEaseInOut),
        label = "line_alpha",
    )

    val startPad = if (hasDuet && isRight) 44.dp else 0.dp
    val endPad = if (hasDuet && !isRight) 44.dp else 0.dp

    val interactionSource = remember { MutableInteractionSource() }

    Column(
        horizontalAlignment = if (isRight) Alignment.End else Alignment.Start,
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = startPad, end = endPad)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                translationY = dominoOffsetPx
                transformOrigin = TransformOrigin(if (isRight) 1f else 0f, 0.5f)
                clip = false
            }
            .then(
                if (blurDp > 0.15f) {
                    Modifier.blur(blurDp.dp, edgeTreatment = BlurredEdgeTreatment.Unbounded)
                } else {
                    Modifier
                },
            )
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
            ),
    ) {
    val fillPosSeconds = posSeconds + FILL_LEAD_SEC
    if (timingType == LyricsTimingType.WORD && displayWords.isNotEmpty()) {
            // Group consecutive syllable spans (no trailing space) into indivisible word units
            // so FlowRow never breaks a multi-syllable word across two lines, while each
            // syllable span still animates on its own timing.
            val wordGroups = remember(displayWords) {
                buildList {
                    var current = mutableListOf<LyricsWord>()
                    for (w in displayWords) {
                        current.add(w)
                        if (w.text.lastOrNull()?.isWhitespace() == true) {
                            add(current)
                            current = mutableListOf()
                        }
                    }
                    if (current.isNotEmpty()) add(current)
                }
            }

            FlowRow(
                horizontalArrangement = if (isRight) Arrangement.End else Arrangement.Start,
                verticalArrangement = Arrangement.spacedBy(2.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                for (group in wordGroups) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        for (word in group) {
                            val wordDur = (word.endTime - word.startTime).coerceAtLeast(0.05)
                            // Proportional micro-lead (at most 15% of word duration, capped at 30ms)
                            // keeps words responsive without EVER skipping short low-span words.
                            val wordLead = minOf(0.03, wordDur * 0.15)
                            val wordPos = fillPosSeconds + wordLead
                            val progress = when {
                                !isActive && posSeconds >= line.endTime -> 1f
                                !isActive -> 0f
                                posSeconds >= word.endTime -> 1f
                                wordPos <= word.startTime -> 0f
                                else -> ((wordPos - word.startTime) / wordDur).toFloat().coerceIn(0f, 1f)
                            }

                            // Slow 2.0s bounce-back pulse for word & letter animations
                            val pulse = slowSettlePulse(
                                posSeconds = wordPos,
                                startTime = word.startTime,
                                endTime = word.endTime,
                                settleSeconds = 2.0,
                            )

                            // Keep WaveKaraokeWord mounted continuously for held words (>1.0s) so
                            // switching between kerned Text and per-letter Row never changes width
                            // or pushes following words to the next line.
                            if (wordDur > 1.0) {
                                WaveKaraokeWord(
                                    text = word.text,
                                    progress = progress,
                                    posSeconds = if (isActive || pulse > 0.01f) wordPos else -10.0,
                                    wordStart = word.startTime,
                                    wordEnd = word.endTime,
                                    inactiveAlpha = if (isActive) 0.36f else targetAlpha,
                                    fontSizeSp = effectiveSize,
                                    lineHeightSp = lineHeight,
                                )
                            } else {
                                KaraokeWord(
                                    text = word.text,
                                    progress = progress,
                                    pulse = if (isActive || pulse > 0.01f) pulse else 0f,
                                    isLineActive = isActive,
                                    inactiveAlpha = targetAlpha,
                                    fontSizeSp = effectiveSize,
                                    lineHeightSp = lineHeight,
                                )
                            }
                        }
                    }
                }
            }
        } else {
            Text(
                text = displayText,
                fontFamily = HeavyFont,
                color = Color.White.copy(alpha = lineAlpha),
                fontSize = effectiveSize.sp,
                lineHeight = lineHeight.sp,
                fontWeight = FontWeight.ExtraBold,
                textAlign = if (isRight) TextAlign.End else TextAlign.Start,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

/**
 * Top-view wave + glow animation for held words > 1.0s span.
 * Smooth rise with a slow 2.0s bounce-back settle per letter (fill sweep unchanged).
 */
@Composable
private fun WaveKaraokeWord(
    text: String,
    progress: Float,
    posSeconds: Double,
    wordStart: Double,
    wordEnd: Double,
    inactiveAlpha: Float,
    fontSizeSp: Float,
    lineHeightSp: Float,
) {
    val len = text.length.coerceAtLeast(1)
    val wordDur = (wordEnd - wordStart).coerceAtLeast(0.1)
    val fadeIn = (progress / 0.15f).coerceIn(0f, 1f)
    val fadeOut = (1f - ((progress - 0.75f).coerceIn(0f, 0.25f) / 0.25f)).coerceIn(0f, 1f)
    val glow = fadeIn * fadeOut

    Row(verticalAlignment = Alignment.CenterVertically) {
        for (i in 0 until len) {
            val ch = text[i].toString()
            val letterStart = wordStart + (i.toDouble() / len) * wordDur * 0.72
            val letterEnd = letterStart + wordDur * 0.42
            val wave = slowSettlePulse(
                posSeconds = posSeconds,
                startTime = letterStart,
                endTime = letterEnd,
                settleSeconds = 2.0,
            )
            // Strictly zero leak on letters that haven't started yet!
            val spanStart = i.toFloat() / len
            val spanEnd = (i + 1).toFloat() / len
            val letterProgress = when {
                progress <= spanStart -> 0f
                progress >= spanEnd -> 1f
                else -> ((progress - spanStart) / (spanEnd - spanStart)).coerceIn(0f, 1f)
            }
            val letterGlow = (glow * wave * 0.85f).coerceIn(0f, 0.85f)

            // Render soft radial glow BEHIND the Offscreen SrcIn fill so it never gets clipped into a box.
            Box(
                modifier = Modifier.graphicsLayer {
                    val s = 1f + wave * 0.09f
                    scaleX = s
                    scaleY = s
                    translationY = -wave * 5.0f
                    clip = false
                },
            ) {
                if (letterGlow > 0.02f) {
                    Text(
                        text = ch,
                        style = TextStyle(
                            fontFamily = HeavyFont,
                            color = Color.Transparent,
                            fontSize = fontSizeSp.sp,
                            lineHeight = lineHeightSp.sp,
                            fontWeight = FontWeight.ExtraBold,
                            shadow = Shadow(
                                color = Color.White.copy(alpha = letterGlow),
                                offset = Offset.Zero,
                                blurRadius = 24f,
                            ),
                        ),
                    )
                }

                Text(
                    text = ch,
                    style = TextStyle(
                        fontFamily = HeavyFont,
                        color = Color.White,
                        fontSize = fontSizeSp.sp,
                        lineHeight = lineHeightSp.sp,
                        fontWeight = FontWeight.ExtraBold,
                    ),
                    modifier = Modifier
                        .graphicsLayer {
                            compositingStrategy = CompositingStrategy.Offscreen
                        }
                        .drawWithContent {
                            drawContent()
                            val brush = when {
                                letterProgress >= 1f -> Brush.horizontalGradient(listOf(Color.White, Color.White))
                                letterProgress <= 0f -> Brush.horizontalGradient(
                                    listOf(
                                        Color.White.copy(alpha = inactiveAlpha),
                                        Color.White.copy(alpha = inactiveAlpha),
                                    ),
                                )
                                else -> {
                                    val soft = 0.22f
                                    val start = letterProgress.coerceIn(0f, 0.998f)
                                    val end = (start + soft).coerceIn(start + 0.001f, 1.0f)
                                    Brush.horizontalGradient(
                                        0f to Color.White,
                                        start to Color.White,
                                        end to Color.White.copy(alpha = inactiveAlpha),
                                        1f to Color.White.copy(alpha = inactiveAlpha),
                                    )
                                }
                            }
                            drawRect(brush = brush, blendMode = BlendMode.SrcIn)
                        },
                )
            }
        }
    }
}

@Composable
private fun KaraokeWord(
    text: String,
    progress: Float,
    pulse: Float,
    isLineActive: Boolean,
    inactiveAlpha: Float,
    fontSizeSp: Float,
    lineHeightSp: Float,
) {
    val activeWordLift = -pulse * 3.0f
    val activeWordScale = 1f + pulse * 0.020f
    val glowAlpha = if (isLineActive) smoothBell010(progress) * 0.24f else 0f

    Box(
        modifier = Modifier.graphicsLayer {
            translationY = activeWordLift
            scaleX = activeWordScale
            scaleY = activeWordScale
            clip = false
        },
    ) {
        if (glowAlpha > 0.02f) {
            Text(
                text = text,
                style = TextStyle(
                    fontFamily = HeavyFont,
                    color = Color.Transparent,
                    fontSize = fontSizeSp.sp,
                    lineHeight = lineHeightSp.sp,
                    fontWeight = FontWeight.ExtraBold,
                    shadow = Shadow(
                        color = Color.White.copy(alpha = glowAlpha),
                        offset = Offset.Zero,
                        blurRadius = 14f,
                    ),
                ),
            )
        }

        Text(
            text = text,
            style = TextStyle(
                fontFamily = HeavyFont,
                color = Color.White,
                fontSize = fontSizeSp.sp,
                lineHeight = lineHeightSp.sp,
                fontWeight = FontWeight.ExtraBold,
            ),
            modifier = Modifier
                .graphicsLayer {
                    compositingStrategy = CompositingStrategy.Offscreen
                }
                .drawWithContent {
                    drawContent()
                    val baseAlpha = if (isLineActive) 0.36f else inactiveAlpha
                    val softEdge = 0.14f
                    val fadeStart = progress.coerceIn(0f, 0.998f)
                    val fadeEnd = (fadeStart + softEdge).coerceIn(fadeStart + 0.001f, 1.0f)

                    val brush = when {
                        progress >= 1f -> Brush.horizontalGradient(listOf(Color.White, Color.White))
                        progress <= 0f -> Brush.horizontalGradient(
                            listOf(Color.White.copy(alpha = baseAlpha), Color.White.copy(alpha = baseAlpha)),
                        )
                        else -> Brush.horizontalGradient(
                            0f to Color.White,
                            fadeStart to Color.White,
                            fadeEnd to Color.White.copy(alpha = baseAlpha),
                            1f to Color.White.copy(alpha = baseAlpha),
                        )
                    }

                    drawRect(brush = brush, blendMode = BlendMode.SrcIn)
                },
        )
    }
}

/**
 * Exact Kotlin port of Flutter's _InterludeDots three-dot instrumental gap indicator.
 */
@Composable
private fun InterludeDots(
    posSeconds: Double,
    gapStart: Double,
    gapEnd: Double,
    hidden: Boolean,
) {
    if (hidden || posSeconds < gapStart || posSeconds >= gapEnd) return
    val fadeDuration = 0.45
    val gapDuration = gapEnd - gapStart
    if (gapDuration <= 0.0) return

    val fadeInEnd = gapStart + fadeDuration
    val fadeOutStart = gapEnd - fadeDuration
    val rawOpacity = when {
        posSeconds < fadeInEnd -> ((posSeconds - gapStart) / fadeDuration).coerceIn(0.0, 1.0)
        posSeconds > fadeOutStart -> ((gapEnd - posSeconds) / fadeDuration).coerceIn(0.0, 1.0)
        else -> 1.0
    }.toFloat()

    // Curves.easeInOutCubic approximation via raised cosine
    val easedOpacity = 0.5f * (1f - cos(Math.PI * rawOpacity).toFloat())
    val heightDp = (56f * easedOpacity).dp

    val animDuration = fadeOutStart - fadeInEnd
    val animProgress = if (animDuration > 0.0) {
        ((posSeconds - fadeInEnd) / animDuration).coerceIn(0.0, 1.0).toFloat()
    } else {
        0f
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(heightDp)
            .padding(start = 4.dp)
            .graphicsLayer { alpha = easedOpacity },
        contentAlignment = Alignment.CenterStart,
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            for (i in 0 until 3) {
                val dotThreshold = i / 3f
                val dotBrightness = ((animProgress - dotThreshold) / 0.33f).coerceIn(0f, 1f)
                val lit = 1f - (1f - dotBrightness) * (1f - dotBrightness) * (1f - dotBrightness)
                val pulse = sin(lit * Math.PI).toFloat() * 0.16f
                val dotScale = 0.88f + 0.14f * lit + pulse
                val bobY = sin((posSeconds * 2.6) - (i * 0.9)).toFloat() * 4.5f * rawOpacity

                Box(
                    modifier = Modifier
                        .size(11.dp)
                        .graphicsLayer {
                            translationY = bobY
                            scaleX = dotScale
                            scaleY = dotScale
                            shadowElevation = if (lit > 0.2f) 10f * lit * easedOpacity else 0f
                            shape = CircleShape
                            clip = false
                        }
                        .background(
                            color = Color.White.copy(alpha = 0.18f + 0.82f * lit),
                            shape = CircleShape,
                        ),
                )
            }
        }
    }
}
