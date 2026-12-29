package com.lyrq.app.ui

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
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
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
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.lyrq.app.core.HapticsHelper
import com.lyrq.app.core.LyricsData
import com.lyrq.app.core.LyricsLine
import com.lyrq.app.core.LyricsLineAlignment
import com.lyrq.app.core.LyricsTimingType
import com.lyrq.app.core.LyricsWord
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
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
 * Asymmetric smooth bounce envelope: cosine rise to exact peak (1.0) at endTime,
 * followed immediately by a calm cosine settle back to exact 0.0 (C1 continuous at peak).
 */
private fun slowSettlePulse(
    posSeconds: Double,
    startTime: Double,
    endTime: Double,
    settleSeconds: Double = 2.3,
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
private const val UNBLUR_LEAD_SEC = 0.40
private const val LINE_LEAD_SEC = 0.20
private const val LOCK_ZONE_FRACTION = 0.18f

/**
 * Latest timestamp where a line can still be animating word/letter settle-back.
 * Used to scope per-frame recomposition strictly to active, pre-active, and settling lines.
 */
private fun lineSettleEndSec(line: LyricsLine, timingType: LyricsTimingType): Double {
    if (timingType != LyricsTimingType.WORD) return line.endTime + 0.10
    var maxEnd = line.endTime + 2.45
    for (w in line.words) {
        val dur = (w.endTime - w.startTime).coerceAtLeast(0.05)
        if (dur > 1.0) {
            maxEnd = maxOf(maxEnd, w.startTime + dur * 1.14 + 2.45)
        } else {
            maxEnd = maxOf(maxEnd, w.endTime + 2.40)
        }
    }
    val translit = line.transliteratedWords
    if (translit != null) {
        for (w in translit) {
            val dur = (w.endTime - w.startTime).coerceAtLeast(0.05)
            if (dur > 1.0) {
                maxEnd = maxOf(maxEnd, w.startTime + dur * 1.14 + 2.45)
            } else {
                maxEnd = maxOf(maxEnd, w.endTime + 2.40)
            }
        }
    }
    return maxEnd
}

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
    val frameTick = mutableLongStateOf(0L)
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

    fun hasPendingOffsets(): Boolean = smoothedDy.isNotEmpty()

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
    positionProvider: () -> Long,
    isLoading: Boolean,
    errorMessage: String?,
    controlsVisible: Boolean,
    alwaysFadeBottom: Boolean = false,
    topFadeExtraDp: Dp = 0.dp,
    accentColor: Color? = null,
    fontSizeSp: Float,
    romanizationEnabled: Boolean,
    performanceMode: Boolean,
    isAppStarted: Boolean = true,
    hapticEnabled: Boolean,
    hapticIntensity: Float = 0.5f,
    wordToWordHapticsEnabled: Boolean = true,
    onSeekMs: (Long) -> Unit,
    onLyricsInteraction: () -> Unit,
    onActiveLineChanged: (() -> Unit)? = null,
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
    val context = androidx.compose.ui.platform.LocalContext.current
    var lastHapticWordKey by remember(trackKey, lyricsData) { mutableStateOf("") }
    var viewportHeightPx by remember { mutableIntStateOf(0) }
    var manualScrollPause by remember { mutableStateOf(false) }
    var firstScroll by remember(trackKey, lyricsData) { mutableStateOf(true) }
    var lastScrolledLine by remember(trackKey, lyricsData) { mutableIntStateOf(-1) }

    // Non-blocking scroll-history domino wave tracker (only active while auto-scroll & foregrounded).
    // Writes frameTick strictly for draw-phase graphicsLayer reads -> zero extra recomposition!
    val waveTracker = remember(trackKey, lyricsData) { DominoWaveTracker() }
    val autoScrollActive = lyricsData.timingType != LyricsTimingType.NONE && !manualScrollPause && !firstScroll

    LaunchedEffect(autoScrollActive, isAppStarted, trackKey, lyricsData) {
        if (!autoScrollActive || !isAppStarted) {
            if (!autoScrollActive) waveTracker.reset()
            return@LaunchedEffect
        }
        while (true) {
            val now = waveTracker.nowSec()
            if (!listState.isScrollInProgress &&
                waveTracker.isSettled(now) &&
                !waveTracker.hasPendingOffsets()
            ) {
                // Keep prevItemOffsets intact so waking up on the exact scroll frame never jumps.
                snapshotFlow { listState.isScrollInProgress }.first { it }
            }
            withFrameNanos { frameNs ->
                waveTracker.recordVisibleItems(
                    visibleItems = listState.layoutInfo.visibleItemsInfo,
                    timeSec = waveTracker.nowSec(),
                )
                waveTracker.frameTick.longValue = frameNs
            }
        }
    }

    val currentPosProviderState = rememberUpdatedState(positionProvider)

    val activeIndices by remember(lyricsData) {
        derivedStateOf {
            lyricsData.activeLineIndices(currentPosProviderState.value() / 1000.0)
        }
    }
    // Apply 0.30s early lead, strictly targeting main (non-background) lines for auto-scroll.
    val scrollFocusIndex by remember(lyricsData) {
        derivedStateOf {
            val leadPosSeconds = currentPosProviderState.value() / 1000.0 + SCROLL_LEAD_SEC
            lyricsData.activeLineIndices(leadPosSeconds)
                .firstOrNull { !lyricsData.lines[it].isBackground }
                ?: lyricsData.lines.indexOfLast { !it.isBackground && it.startTime <= leadPosSeconds }
                    .takeIf { it >= 0 }
                ?: lyricsData.lines.indexOfFirst { !it.isBackground }.coerceAtLeast(0)
        }
    }
    val visualFocusIndex = scrollFocusIndex
    val scrollFocusIndexState = rememberUpdatedState(scrollFocusIndex)
    val currentOnActiveLineChanged by rememberUpdatedState(onActiveLineChanged)
    var lastNotifiedActiveLine by remember(trackKey) { mutableIntStateOf(-1) }
    LaunchedEffect(trackKey, scrollFocusIndex) {
        if (scrollFocusIndex >= 0 && scrollFocusIndex != lastNotifiedActiveLine) {
            lastNotifiedActiveLine = scrollFocusIndex
            currentOnActiveLineChanged?.invoke()
        }
    }
    val autoScrollActiveState = rememberUpdatedState(autoScrollActive)

    // Trigger musical word-to-word haptics via LaunchedEffect (never as a LazyColumn composition side-effect).
    val currentActiveWordInfo by remember(lyricsData, hapticEnabled, wordToWordHapticsEnabled) {
        derivedStateOf {
            if (hapticEnabled && wordToWordHapticsEnabled && lyricsData.timingType == LyricsTimingType.WORD) {
                val posSeconds = currentPosProviderState.value() / 1000.0
                activeIndices.firstNotNullOfOrNull { lineIdx ->
                    val l = lyricsData.lines[lineIdx]
                    val w = l.words.firstOrNull { posSeconds >= it.startTime && posSeconds < it.endTime }
                    w?.let {
                        val dur = (it.endTime - it.startTime).coerceAtLeast(0.05)
                        Triple("$lineIdx:${it.startTime}", dur, l.isBackground)
                    }
                }
            } else {
                null
            }
        }
    }
    LaunchedEffect(currentActiveWordInfo?.first) {
        val info = currentActiveWordInfo ?: return@LaunchedEffect
        val (key, dur, isBg) = info
        if (key == lastHapticWordKey) return@LaunchedEffect
        lastHapticWordKey = key
        val fired = HapticsHelper.wordTick(
            context = context,
            intensity = hapticIntensity,
            isBackground = isBg,
            isHeld = dur > 1.0,
        )
        if (!fired) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
    }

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
        if (!manualScrollPause || isUserDragging || listState.isScrollInProgress || viewportHeightPx <= 0) return@LaunchedEffect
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
            val fired = HapticsHelper.lineTick(context, hapticIntensity)
            if (!fired) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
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
    val topFadeStop = 0.055f

    Box(
        modifier = modifier
            .fillMaxSize()
            .onSizeChanged { viewportHeightPx = it.height }
            .graphicsLayer { compositingStrategy = CompositingStrategy.Offscreen }
            .drawWithContent {
                drawContent()
                val h = size.height.coerceAtLeast(1f)
                val topStop = topFadeStop
                val fadeBrush = if (alwaysFadeBottom) {
                    // Landscape (or no bottom controls): soft proportional top & bottom fade touching both screen edges.
                    Brush.verticalGradient(
                        0.0f to Color.Transparent,
                        0.10f to Color.White,
                        0.80f to Color.White,
                        1.0f to Color.Transparent,
                    )
                } else {
                    val topClearStop = (topFadeExtraDp.toPx() / h).coerceIn(0f, 0.25f)
                    val topFullStop = (topClearStop + topStop).coerceIn(topClearStop + 0.01f, 0.35f)
                    val fadeStart = ((h - 680f) / h).coerceIn(0.14f, 0.86f)
                    val fadeEnd = ((h - 520f) / h).coerceIn(fadeStart, 0.91f)
                    val bottomMask = Color.White.copy(alpha = bottomFadeAlpha)
                    Brush.verticalGradient(
                        0.0f to Color.Transparent,
                        topClearStop to Color.Transparent,
                        topFullStop to Color.White,
                        fadeStart to Color.White,
                        fadeEnd to bottomMask,
                        1.0f to Color.Transparent,
                    )
                }

                drawRect(
                    brush = fadeBrush,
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
            verticalArrangement = Arrangement.spacedBy(28.dp),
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

                val isPastLine by remember(line) {
                    derivedStateOf {
                        (currentPosProviderState.value() / 1000.0) >= line.endTime
                    }
                }
                val isWithinSharpWindow by remember(line, lyricsData.timingType) {
                    derivedStateOf {
                        if (lyricsData.timingType == LyricsTimingType.NONE) return@derivedStateOf true
                        val p = currentPosProviderState.value() / 1000.0
                        p >= (line.startTime - UNBLUR_LEAD_SEC) && p < line.endTime
                    }
                }
                val linePreActive by remember(line, lyricsData.timingType) {
                    derivedStateOf {
                        if (lyricsData.timingType != LyricsTimingType.LINE) return@derivedStateOf false
                        val p = currentPosProviderState.value() / 1000.0
                        p >= (line.startTime - LINE_LEAD_SEC) && p < line.endTime
                    }
                }
                val bgPreActive by remember(line, lyricsData.timingType) {
                    derivedStateOf {
                        if (!line.isBackground || lyricsData.timingType == LyricsTimingType.NONE) {
                            return@derivedStateOf false
                        }
                        val p = currentPosProviderState.value() / 1000.0
                        p >= (line.startTime - 0.35) && p < line.endTime
                    }
                }
                val needsLiveWordTime by remember(line, lyricsData.timingType) {
                    derivedStateOf {
                        if (lyricsData.timingType != LyricsTimingType.WORD) return@derivedStateOf false
                        val p = currentPosProviderState.value() / 1000.0
                        p >= (line.startTime - UNBLUR_LEAD_SEC - 0.10) &&
                            p <= lineSettleEndSec(line, lyricsData.timingType)
                    }
                }

                val linePosSeconds = if (needsLiveWordTime) {
                    currentPosProviderState.value() / 1000.0
                } else if (isPastLine) {
                    line.endTime + 10.0
                } else {
                    line.startTime - 10.0
                }

                val phase = when {
                    isActive -> LinePhase.ACTIVE
                    isPastLine -> LinePhase.PAST
                    distance <= 2 -> LinePhase.UPCOMING
                    else -> LinePhase.FUTURE
                }

                // Only blur while auto-scroll is active, and only AFTER a line ends or >0.4s ahead.
                // Distance 3+ share a single 8dp ceiling so distant lines never churn blur radii on focus shifts.
                val targetBlurDp = if (
                    autoScrollActive &&
                    !performanceMode &&
                    !isWithinSharpWindow &&
                    !isActive
                ) {
                    when {
                        distance <= 0 -> 0f
                        distance == 1 -> 2.5f
                        distance == 2 -> 5.0f
                        else -> 8.0f
                    }
                } else {
                    0f
                }
                val blurDp by animateFloatAsState(
                    targetValue = targetBlurDp,
                    animationSpec = tween(
                        durationMillis = if (isWithinSharpWindow || isActive) 400 else 680,
                        easing = CosineEaseInOut,
                    ),
                    label = "line_blur",
                )

                // Exact Flutter edge fade by distance (only while auto-scroll is active)
                val edgeFade = if (autoScrollActive) {
                    (1f - (distance / 15f)).coerceIn(0f, 1f)
                } else {
                    1f
                }

                // Read domino wave offset strictly inside graphicsLayer -> zero extra recomposition!
                val dominoOffsetProvider = remember(waveTracker, idx) {
                    {
                        val tick = waveTracker.frameTick.longValue
                        val focus = scrollFocusIndexState.value
                        if (autoScrollActiveState.value && tick >= 0L && idx > focus) {
                            waveTracker.offsetForLine(idx, idx - focus, waveTracker.nowSec())
                        } else {
                            0f
                        }
                    }
                }

                // Exact Flutter _InterludeDots before lines preceded by a >= 4.0s gap
                val prevEnd = if (idx > 0) lyricsData.lines[idx - 1].endTime else 0.0
                if (lyricsData.timingType != LyricsTimingType.NONE && line.startTime - prevEnd >= 4.0) {
                    InterludeDotsSlot(
                        positionProviderState = currentPosProviderState,
                        gapStart = prevEnd,
                        gapEnd = line.startTime,
                        hidden = manualScrollPause,
                        accentColor = accentColor,
                    )
                }

                LyricsLineItem(
                    line = line,
                    timingType = lyricsData.timingType,
                    posSeconds = linePosSeconds,
                    isActive = isActive,
                    isFocused = isFocused,
                    linePreActive = linePreActive,
                    bgPreActive = bgPreActive,
                    phase = phase,
                    distance = distance,
                    edgeFade = edgeFade,
                    hasDuet = hasDuet,
                    blurDp = blurDp,
                    dominoOffsetProvider = dominoOffsetProvider,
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
    linePreActive: Boolean,
    bgPreActive: Boolean,
    phase: LinePhase,
    distance: Int,
    edgeFade: Float,
    hasDuet: Boolean,
    blurDp: Float,
    dominoOffsetProvider: () -> Float,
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
    val wordGroups: List<List<LyricsWord>> = if (useRomanized && !line.transliteratedWords.isNullOrEmpty()) {
        line.transliteratedWordGroups
    } else if (useRomanized) {
        emptyList()
    } else {
        line.wordGroups
    }

    val lineLit = timingType == LyricsTimingType.LINE && (phase == LinePhase.ACTIVE || linePreActive)
    val bgIsWordSynced = line.isBackground && timingType == LyricsTimingType.WORD && displayWords.isNotEmpty()

    // Smoothly interpolated scale (bg matches normal line gentleness + pre-active timing;
    // LINE-synced lines rise smoothly and fast 0.20s early as they scroll into focus).
    val targetScale = when {
        timingType == LyricsTimingType.NONE -> 1f
        lineLit && !line.isBackground -> 1.008f
        isFocused && !line.isBackground -> 1.008f
        line.isBackground && (phase == LinePhase.ACTIVE || bgPreActive || linePreActive) -> 1f
        line.isBackground -> 0.985f
        else -> 0.99f
    }
    val scale by animateFloatAsState(
        targetValue = targetScale,
        animationSpec = tween(
            durationMillis = if (lineLit) 360 else if (timingType == LyricsTimingType.LINE) 560 else 900,
            easing = CosineEaseInOut,
        ),
        label = "line_scale",
    )

    // For word-synced background lines, stay at unsungAlpha (0.42f) before/during active so
    // unsung words NEVER flash down from 0.88f -> 0.42f when isActive flips true.
    val targetAlpha = when {
        phase == LinePhase.ACTIVE || bgPreActive || linePreActive -> when {
            bgIsWordSynced -> 0.42f
            line.isBackground -> 0.88f
            else -> 1f
        }
        phase == LinePhase.PAST -> (if (line.isBackground) 0.16f else 0.22f) * edgeFade
        else -> {
            val t = ((distance - 1).coerceAtLeast(0) / 3f).coerceIn(0f, 1f)
            val base = if (line.isBackground) {
                0.34f + (0.20f - 0.34f) * t
            } else {
                0.48f + (0.32f - 0.48f) * t
            }
            base * edgeFade
        }
    }
    val lineAlpha by animateFloatAsState(
        targetValue = targetAlpha,
        animationSpec = tween(
            durationMillis = when {
                lineLit -> 320
                timingType == LyricsTimingType.LINE -> 560
                line.isBackground && (phase == LinePhase.ACTIVE || bgPreActive) -> 320
                else -> 900
            },
            easing = CosineEaseInOut,
        ),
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
                translationY = dominoOffsetProvider()
                transformOrigin = TransformOrigin(if (isRight) 1f else 0f, 0.5f)
                clip = false
            }
            .let { mod ->
                if (blurDp > 0.15f) {
                    mod.blur(blurDp.dp, edgeTreatment = BlurredEdgeTreatment.Unbounded)
                } else {
                    mod
                }
            }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick,
            ),
    ) {
    val fillPosSeconds = posSeconds + FILL_LEAD_SEC
    if (timingType == LyricsTimingType.WORD && displayWords.isNotEmpty()) {
            // Use pre-grouped syllable units built once at parse time (zero allocation during flings).
            FlowRow(
                horizontalArrangement = if (isRight) Arrangement.End else Arrangement.Start,
                verticalArrangement = Arrangement.spacedBy(2.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                val unsungAlpha = if (line.isBackground) 0.42f else 0.48f
                for (group in wordGroups) {
                    val groupStart = group.first().startTime
                    val groupEnd = group.last().endTime
                    val groupDur = (groupEnd - groupStart).coerceAtLeast(0.05)
                    val unifyGroup = group.size > 1 && (
                        groupDur <= 0.65 ||
                            group.any { (it.endTime - it.startTime) < 0.18 }
                        )

                    if (unifyGroup) {
                        val visualDur = maxOf(groupDur, 0.16)
                        val progress = when {
                            !isActive && posSeconds >= line.endTime -> 1f
                            !isActive -> 0f
                            fillPosSeconds >= groupStart + visualDur -> 1f
                            fillPosSeconds <= groupStart -> 0f
                            else -> ((fillPosSeconds - groupStart) / visualDur).toFloat().coerceIn(0f, 1f)
                        }
                        val pulse = slowSettlePulse(
                            posSeconds = fillPosSeconds,
                            startTime = groupStart,
                            endTime = groupEnd,
                            settleSeconds = 2.3,
                        )
                        KaraokeWord(
                            text = group.joinToString("") { it.text },
                            progress = progress,
                            pulse = pulse,
                            isLineActive = isActive,
                            inactiveAlpha = if (isActive) unsungAlpha else lineAlpha,
                            fontSizeSp = effectiveSize,
                            lineHeightSp = lineHeight,
                        )
                    } else {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            for (word in group) {
                                val wordDur = (word.endTime - word.startTime).coerceAtLeast(0.05)
                                // Uniform timing across all spans so adjacent parts never start differently.
                                val visualDur = maxOf(wordDur, 0.16)
                                val progress = when {
                                    !isActive && posSeconds >= line.endTime -> 1f
                                    !isActive -> 0f
                                    fillPosSeconds >= word.startTime + visualDur -> 1f
                                    fillPosSeconds <= word.startTime -> 0f
                                    else -> ((fillPosSeconds - word.startTime) / visualDur).toFloat().coerceIn(0f, 1f)
                                }

                                // Fixed 2.3s settle-down time starting from max forward peak.
                                val pulse = slowSettlePulse(
                                    posSeconds = fillPosSeconds,
                                    startTime = word.startTime,
                                    endTime = word.endTime,
                                    settleSeconds = 2.3,
                                )

                                // Keep WaveKaraokeWord mounted continuously for held words (>1.0s) so
                                // switching between kerned Text and per-letter Row never changes width
                                // or pushes following words to the next line.
                                if (wordDur > 1.0) {
                                    // Keep wave active until the LAST letter's full 2.3s settle finishes.
                                    val waveEnd = word.startTime + wordDur * 1.14 + 2.35
                                    val waveActive = fillPosSeconds in word.startTime..waveEnd
                                    WaveKaraokeWord(
                                        text = word.text,
                                        progress = progress,
                                        posSeconds = if (isActive || waveActive) fillPosSeconds else -10.0,
                                        wordStart = word.startTime,
                                        wordEnd = word.endTime,
                                        inactiveAlpha = if (isActive) unsungAlpha else lineAlpha,
                                        fontSizeSp = effectiveSize,
                                        lineHeightSp = lineHeight,
                                    )
                                } else {
                                    KaraokeWord(
                                        text = word.text,
                                        progress = progress,
                                        pulse = pulse,
                                        isLineActive = isActive,
                                        inactiveAlpha = if (isActive) unsungAlpha else lineAlpha,
                                        fontSizeSp = effectiveSize,
                                        lineHeightSp = lineHeight,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        } else if (timingType == LyricsTimingType.LINE) {
            // Dedicated line-synced LRC renderer: constant TextStyle (zero Shadow null-toggle rebuilds),
            // GPU-only alpha glow overlay, and Offscreen texture strictly while active/transitioning
            // (inside outer Column so Modifier.blur() stays unbounded — preserving the 7cfd7dc fix).
            val lineGlowAlpha by animateFloatAsState(
                targetValue = if (lineLit) 1f else 0f,
                animationSpec = tween(
                    durationMillis = if (lineLit) 360 else 560,
                    easing = CosineEaseInOut,
                ),
                label = "lrc_line_glow",
            )
            val cacheTexture = lineLit || lineGlowAlpha > 0.005f ||
                kotlin.math.abs(scale - targetScale) > 0.0005f ||
                kotlin.math.abs(lineAlpha - targetAlpha) > 0.005f
            val baseStyle = remember(effectiveSize, lineHeight) {
                TextStyle(
                    fontFamily = HeavyFont,
                    color = Color.White,
                    fontSize = effectiveSize.sp,
                    lineHeight = lineHeight.sp,
                    fontWeight = FontWeight.ExtraBold,
                )
            }
            val align = if (isRight) TextAlign.End else TextAlign.Start
            Box(modifier = Modifier.fillMaxWidth()) {
                if (lineGlowAlpha > 0.005f) {
                    Text(
                        text = displayText,
                        style = baseStyle.copy(
                            color = Color.Transparent,
                            shadow = Shadow(
                                color = Color.White.copy(alpha = 0.30f),
                                offset = Offset.Zero,
                                blurRadius = 18f,
                            ),
                        ),
                        textAlign = align,
                        modifier = Modifier
                            .fillMaxWidth()
                            .graphicsLayer { alpha = lineGlowAlpha },
                    )
                }
                Text(
                    text = displayText,
                    style = baseStyle,
                    textAlign = align,
                    modifier = Modifier
                        .fillMaxWidth()
                        .graphicsLayer {
                            alpha = lineAlpha
                            compositingStrategy = if (cacheTexture) {
                                CompositingStrategy.Offscreen
                            } else {
                                CompositingStrategy.Auto
                            }
                        },
                )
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
 * Single-tree held-word wave renderer (> 1.0s span).
 * Never swaps node trees mid-word (zero jiggle/re-layout) and keeps radial glow
 * strictly behind each letter's Offscreen SrcIn fill (zero blocky clipping).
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
    val core = text.trimEnd()
    val trailingSpace = if (core.length < text.length) text.substring(core.length) else ""
    val len = core.length.coerceAtLeast(1)
    val wordDur = (wordEnd - wordStart).coerceAtLeast(0.1)
    val fadeIn = (progress / 0.15f).coerceIn(0f, 1f)
    val fadeOut = (1f - ((progress - 0.75f).coerceIn(0f, 0.25f) / 0.25f)).coerceIn(0f, 1f)
    val glow = fadeIn * fadeOut

    Row(verticalAlignment = Alignment.CenterVertically) {
        for (i in 0 until core.length) {
            val ch = core[i].toString()
            // Restored from HEAD (8ca698f) letter-by-letter wave motion, keeping new smooth fill brush.
            val letterStart = wordStart + (i.toDouble() / len) * wordDur * 0.72
            val letterEnd = letterStart + wordDur * 0.42
            val wave = slowSettlePulse(
                posSeconds = posSeconds,
                startTime = letterStart,
                endTime = letterEnd,
                settleSeconds = 2.0,
            )

            val spanStart = i.toFloat() / len
            val spanEnd = (i + 1).toFloat() / len
            val letterProgress = when {
                progress <= spanStart -> 0f
                progress >= spanEnd -> 1f
                else -> ((progress - spanStart) / (spanEnd - spanStart)).coerceIn(0f, 1f)
            }
            val letterGlow = (glow * wave * 0.85f).coerceIn(0f, 0.85f)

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

                val letterMidFill = letterProgress > 0.001f && letterProgress < 0.999f
                // Keep Offscreen texture active while filling OR bouncing/settling so Skia scales
                // a cached bitmap instead of re-hinting vector glyphs bit-by-bit at 120 Hz.
                val letterNeedsLayer = letterMidFill || wave > 0.001f
                val letterColor = when {
                    letterMidFill || letterProgress >= 0.999f -> Color.White
                    else -> Color.White.copy(alpha = inactiveAlpha)
                }

                Text(
                    text = ch,
                    style = TextStyle(
                        fontFamily = HeavyFont,
                        color = letterColor,
                        fontSize = fontSizeSp.sp,
                        lineHeight = lineHeightSp.sp,
                        fontWeight = FontWeight.ExtraBold,
                    ),
                    modifier = Modifier
                        .graphicsLayer {
                            compositingStrategy = if (letterNeedsLayer) {
                                CompositingStrategy.Offscreen
                            } else {
                                CompositingStrategy.Auto
                            }
                        }
                        .drawWithContent {
                            drawContent()
                            if (letterMidFill) {
                                drawRect(
                                    brush = flutterFillBrush(letterProgress, inactiveAlpha),
                                    blendMode = BlendMode.SrcIn,
                                )
                            }
                        },
                )
            }
        }
        if (trailingSpace.isNotEmpty()) {
            Text(
                text = trailingSpace,
                style = TextStyle(
                    fontFamily = HeavyFont,
                    color = Color.Transparent,
                    fontSize = fontSizeSp.sp,
                    lineHeight = lineHeightSp.sp,
                    fontWeight = FontWeight.ExtraBold,
                ),
            )
        }
    }
}

/**
 * Single-tree word renderer (zero mid-word node swapping, subtle forward-only scale,
 * non-clipped glow behind the Offscreen SrcIn fill).
 */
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
    val activeWordScale = 1f + pulse * 0.030f
    val glowAlpha = if (isLineActive) smoothBell010(progress) * 0.24f else 0f

    Box(
        modifier = Modifier.graphicsLayer {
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

        val wordMidFill = progress > 0.001f && progress < 0.999f
        // Keep Offscreen texture active while filling OR bouncing/settling so Skia scales
        // a cached bitmap instead of re-hinting vector glyphs bit-by-bit at 120 Hz.
        val wordNeedsLayer = wordMidFill || pulse > 0.001f
        val wordColor = when {
            wordMidFill || progress >= 0.999f -> Color.White
            else -> Color.White.copy(alpha = inactiveAlpha)
        }

        Text(
            text = text,
            style = TextStyle(
                fontFamily = HeavyFont,
                color = wordColor,
                fontSize = fontSizeSp.sp,
                lineHeight = lineHeightSp.sp,
                fontWeight = FontWeight.ExtraBold,
            ),
            modifier = Modifier
                .graphicsLayer {
                    compositingStrategy = if (wordNeedsLayer) {
                        CompositingStrategy.Offscreen
                    } else {
                        CompositingStrategy.Auto
                    }
                }
                .drawWithContent {
                    drawContent()
                    if (wordMidFill) {
                        drawRect(
                            brush = flutterFillBrush(progress, inactiveAlpha),
                            blendMode = BlendMode.SrcIn,
                        )
                    }
                },
        )
    }
}

private val SolidWhiteBrush = Brush.horizontalGradient(listOf(Color.White, Color.White))

/**
 * Constant-width overscanned horizontal fill mask with a smooth cosine-feathered edge
 * (zero flash at 0, zero squish/snap at 1, cached solid brush when complete).
 */
private fun flutterFillBrush(progress: Float, baseAlpha: Float): Brush {
    if (progress >= 0.999f) return SolidWhiteBrush
    val unsung = Color.White.copy(alpha = baseAlpha)
    if (progress <= 0.001f) return Brush.horizontalGradient(listOf(unsung, unsung))
    val f = 0.22f
    val start = progress * (1f + f) - f
    val end = start + f

    fun alphaAt(x: Float): Float {
        if (x <= start) return 1f
        if (x >= end) return baseAlpha
        val t = ((x - start) / f).coerceIn(0f, 1f)
        val e = 0.5f * (1f + cos(Math.PI * t).toFloat())
        return baseAlpha + (1f - baseAlpha) * e
    }

    val s0 = start.coerceIn(0f, 1f)
    val s1 = end.coerceIn(0f, 1f)
    val mid = (s0 + s1) * 0.5f
    return Brush.horizontalGradient(
        0f to Color.White.copy(alpha = alphaAt(0f)),
        s0 to Color.White.copy(alpha = alphaAt(s0)),
        mid to Color.White.copy(alpha = alphaAt(mid)),
        s1 to Color.White.copy(alpha = alphaAt(s1)),
        1f to Color.White.copy(alpha = alphaAt(1f)),
    )
}

/**
 * Scoped wrapper so InterludeDots only reads live playback time while inside its gap.
 */
@Composable
private fun InterludeDotsSlot(
    positionProviderState: androidx.compose.runtime.State<() -> Long>,
    gapStart: Double,
    gapEnd: Double,
    hidden: Boolean,
    accentColor: Color? = null,
) {
    val inGap by remember(gapStart, gapEnd, hidden) {
        derivedStateOf {
            if (hidden) return@derivedStateOf false
            val p = positionProviderState.value() / 1000.0
            p >= gapStart && p < gapEnd
        }
    }
    if (!inGap) return
    InterludeDots(
        posSeconds = positionProviderState.value() / 1000.0,
        gapStart = gapStart,
        gapEnd = gapEnd,
        hidden = false,
        accentColor = accentColor,
    )
}

/**
 * Three-dot instrumental gap indicator with a final-3s breathing countdown glow
 * synced precisely to the upcoming vocal line.
 */
@Composable
private fun InterludeDots(
    posSeconds: Double,
    gapStart: Double,
    gapEnd: Double,
    hidden: Boolean,
    accentColor: Color? = null,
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

    // Countdown glow builds smoothly over the final 3.0s before the next vocal enters.
    val remainingSec = (gapEnd - posSeconds).coerceAtLeast(0.0)
    val countdownRaw = ((3.0 - remainingSec) / 3.0).coerceIn(0.0, 1.0).toFloat()
    val countdownEase = 0.5f * (1f - cos(Math.PI * countdownRaw).toFloat())
    val breath = if (countdownEase > 0.01f) {
        (0.5f + 0.5f * sin(posSeconds * 6.0).toFloat()) * countdownEase
    } else {
        0f
    }
    val dotBaseColor = if (accentColor != null) {
        lerp(Color.White, accentColor, 0.42f * (0.4f + 0.6f * countdownEase))
    } else {
        Color.White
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
                val dotScale = 0.88f + 0.14f * lit + pulse + 0.12f * breath
                val bobY = sin((posSeconds * 2.6) - (i * 0.9)).toFloat() * 4.5f * rawOpacity
                val glowAlpha = (0.18f + 0.82f * lit + 0.18f * breath).coerceAtMost(1f)

                Box(
                    modifier = Modifier
                        .size(11.dp)
                        .graphicsLayer {
                            translationY = bobY
                            scaleX = dotScale
                            scaleY = dotScale
                            shadowElevation = if (lit > 0.2f || countdownEase > 0.1f) {
                                (10f * lit + 10f * breath) * easedOpacity
                            } else {
                                0f
                            }
                            shape = CircleShape
                            clip = false
                        }
                        .background(
                            color = dotBaseColor.copy(alpha = glowAlpha),
                            shape = CircleShape,
                        ),
                )
            }
        }
    }
}
