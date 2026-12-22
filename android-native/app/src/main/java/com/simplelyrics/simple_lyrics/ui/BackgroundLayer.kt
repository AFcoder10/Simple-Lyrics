package com.simplelyrics.simple_lyrics.ui

import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.simplelyrics.simple_lyrics.data.BackgroundStyle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random

/**
 * 1:1 Kotlin port of Flutter's SpinningBlurBackground, upgraded to 5 full-size
 * image layers (no radial masks):
 * - 128x128 adaptive smart vibrance (monochrome-safe, shadow lift, highlight compression)
 * - 2-pass clamped blur (skipped completely when blurIntensity <= 0.05)
 * - 5 independent BackgroundLayerDrift states with organic waypoint steering,
 *   random CW/CCW spin retargeting, and scale breathing
 * - Mathematical zero-gap cover bounds so corners can never enter the viewport
 * - 900ms crossfade + exact Flutter top/bottom contrast vignette
 */
@Composable
fun BackgroundLayer(
    artwork: Bitmap?,
    style: BackgroundStyle,
    blurIntensity: Float,
    animationSpeed: Float,
    staticVibrancy: Float = 1.8f,
    staticContrast: Float = 1f,
    performanceMode: Boolean,
    isPlaying: Boolean,
    modifier: Modifier = Modifier,
) {
    var processedBitmap by remember { mutableStateOf<ImageBitmap?>(null) }
    val driftState = remember { BackgroundDriftState5() }

    LaunchedEffect(artwork, blurIntensity, staticVibrancy, staticContrast) {
        if (artwork == null) {
            processedBitmap = null
            return@LaunchedEffect
        }
        val sigma = blurIntensity.coerceAtLeast(0f)
        val bmp = withContext(Dispatchers.Default) {
            buildSmartVibrantBlurredBitmap(
                source = artwork,
                targetSize = 128,
                blurSigma = sigma,
            )
        }
        processedBitmap = bmp?.asImageBitmap()
    }

    val filterQuality = if (blurIntensity >= 1.5f) FilterQuality.Low else FilterQuality.High

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color(0xFF0A0A0A)),
    ) {
        Crossfade(
            targetState = processedBitmap,
            animationSpec = tween(durationMillis = 900),
            label = "bg_artwork",
        ) { bmp ->
            if (bmp == null) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color(0xFF0A0A0A)),
                )
            } else if (performanceMode || style == BackgroundStyle.STATIC_COLOR) {
                StaticBlurredCanvas(bitmap = bmp, filterQuality = filterQuality)
            } else if (style == BackgroundStyle.ACRYLIC) {
                StaticBlurredCanvas(
                    bitmap = bmp,
                    filterQuality = filterQuality,
                    scrimAlpha = 0.22f,
                )
            } else {
                SpinningBlurred5LayerCanvas(
                    bitmap = bmp,
                    drift = driftState,
                    speed = animationSpeed,
                    isPlaying = isPlaying,
                    filterQuality = filterQuality,
                )
            }
        }

        // Exact Flutter contrast vignette: center stays vivid, top/bottom lyrics stay crisp
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0.0f to Color(0x2E000000),
                        0.28f to Color(0x0A000000),
                        0.72f to Color(0x0A000000),
                        1.0f to Color(0x32000000),
                    ),
                ),
        )
    }
}

@Composable
private fun StaticBlurredCanvas(
    bitmap: ImageBitmap,
    filterQuality: FilterQuality,
    scrimAlpha: Float = 0.08f,
) {
    Canvas(
        modifier = Modifier
            .fillMaxSize()
            .clipToBounds(),
    ) {
        val w = size.width
        val h = size.height
        val cover = maxOf(w, h) * 1.15f
        val left = ((w - cover) / 2f).roundToInt()
        val top = ((h - cover) / 2f).roundToInt()
        drawImage(
            image = bitmap,
            dstOffset = IntOffset(left, top),
            dstSize = IntSize(cover.roundToInt(), cover.roundToInt()),
            filterQuality = filterQuality,
        )
        drawRect(Color.Black.copy(alpha = scrimAlpha))
    }
}

@Composable
private fun SpinningBlurred5LayerCanvas(
    bitmap: ImageBitmap,
    drift: BackgroundDriftState5,
    speed: Float,
    isPlaying: Boolean,
    filterQuality: FilterQuality,
) {
    var frameTick by remember { mutableLongStateOf(0L) }

    LaunchedEffect(isPlaying, speed) {
        var momentum = if (isPlaying) 1f else 0.14f
        var lastNs = 0L
        while (true) {
            withFrameNanos { frameNs ->
                if (lastNs != 0L) {
                    val dt = ((frameNs - lastNs) / 1_000_000_000f).coerceIn(0f, 0.25f)
                    val targetMomentum = if (isPlaying) 1f else 0.14f
                    val damp = 1f - exp(-dt * 2.4f)
                    momentum += (targetMomentum - momentum) * damp
                    if (kotlin.math.abs(targetMomentum - momentum) < 0.002f) {
                        momentum = targetMomentum
                    }
                    drift.step(dt * speed.coerceIn(0.1f, 10f) * momentum)
                    frameTick = frameNs
                }
                lastNs = frameNs
            }
        }
    }

    Canvas(
        modifier = Modifier
            .fillMaxSize()
            .clipToBounds(),
    ) {
        // Read frameTick so Canvas redraws smoothly every frame without recomposing parent UI
        if (frameTick < 0L) return@Canvas

        val imgW = bitmap.width.toFloat()
        val imgH = bitmap.height.toFloat()
        if (size.width <= 0f || size.height <= 0f || imgW <= 0f || imgH <= 0f) return@Canvas

        val minImgDim = minOf(imgW, imgH)
        val coverRadius = hypot(size.width, size.height) / 2f
        val safety = 1.10f
        val panBudget = coverRadius * 0.24f
        val neededRadius = coverRadius * safety + panBudget
        val baseScale = (neededRadius * 2f) / minImgDim

        fun drawLayer(
            layer: BackgroundLayerDrift,
            alpha: Float,
            scaleXSign: Float = 1f,
            scaleYSign: Float = 1f,
            blendMode: BlendMode = BlendMode.SrcOver,
        ) {
            var nx = layer.nx
            var ny = layer.ny
            val mag = sqrt(nx * nx + ny * ny)
            if (mag > 1f) {
                nx /= mag
                ny /= mag
            }
            val tx = size.width / 2f + nx * panBudget
            val ty = size.height / 2f + ny * panBudget
            val s = baseScale * maxOf(1f, layer.breath)
            val angleDeg = (layer.angle * 180.0 / Math.PI).toFloat()

            withTransform({
                translate(left = tx, top = ty)
                rotate(degrees = angleDeg, pivot = Offset.Zero)
                scale(scaleX = s * scaleXSign, scaleY = s * scaleYSign, pivot = Offset.Zero)
                translate(left = -imgW / 2f, top = -imgH / 2f)
            }) {
                drawImage(
                    image = bitmap,
                    dstOffset = IntOffset.Zero,
                    dstSize = IntSize(imgW.roundToInt(), imgH.roundToInt()),
                    alpha = alpha.coerceIn(0f, 1f),
                    filterQuality = filterQuality,
                    blendMode = blendMode,
                )
            }
        }

        // 5 full-size image layers with guaranteed zero-gap bounds:
        // 1. Primary opaque base layer
        drawLayer(drift.layer1, alpha = 1.00f)
        // 2. Horizontally mirrored secondary layer
        drawLayer(drift.layer2, alpha = 0.48f, scaleXSign = -1f)
        // 3. Vertically mirrored tertiary layer
        drawLayer(drift.layer3, alpha = 0.34f, scaleYSign = -1f)
        // 4. Dual-mirrored quaternary layer
        drawLayer(drift.layer4, alpha = 0.26f, scaleXSign = -1f, scaleYSign = -1f)
        // 5. Additive chromatic glow accent layer (BlendMode.Plus)
        drawLayer(drift.layer5, alpha = 0.18f, scaleYSign = -1f, blendMode = BlendMode.Plus)
    }
}

private class BackgroundLayerDrift(
    private val rng: Random,
    private val minBreath: Float,
    private val maxBreath: Float,
) {
    private val desiredSpeed = 0.36f

    var nx: Float
    var ny: Float
    private var vx: Float
    private var vy: Float
    private var targetX: Float
    private var targetY: Float
    private var moveRetargetIn: Float

    var angle: Float
    var omega: Float
    private var targetOmega: Float
    private var spinRetargetIn: Float

    var breath: Float
    private var targetBreath: Float
    private var breathRetargetIn: Float

    init {
        val startPos = pickDiskPoint(0.7f)
        val firstTarget = pickDiskPoint(0.94f)
        nx = startPos.first
        ny = startPos.second
        targetX = firstTarget.first
        targetY = firstTarget.second
        val dx = targetX - nx
        val dy = targetY - ny
        val dist = sqrt(dx * dx + dy * dy)
        vx = if (dist > 1e-4f) (dx / dist) * desiredSpeed else 0f
        vy = if (dist > 1e-4f) (dy / dist) * desiredSpeed else 0f
        moveRetargetIn = 1.8f + rng.nextFloat() * 3.0f

        angle = rng.nextFloat() * (Math.PI.toFloat() * 2f)
        omega = pickRandomOmega()
        targetOmega = omega
        spinRetargetIn = 2.5f + rng.nextFloat() * 4.5f

        breath = lerp(minBreath, maxBreath, rng.nextFloat())
        targetBreath = lerp(minBreath, maxBreath, rng.nextFloat())
        breathRetargetIn = 2.0f + rng.nextFloat() * 4.0f
    }

    private fun pickDiskPoint(maxRadius: Float): Pair<Float, Float> {
        val theta = rng.nextFloat() * (Math.PI.toFloat() * 2f)
        val radius = sqrt(rng.nextFloat()) * maxRadius
        return (cos(theta) * radius) to (sin(theta) * radius)
    }

    private fun pickRandomOmega(): Float {
        val dir = if (rng.nextBoolean()) 1f else -1f
        return dir * (0.22f + rng.nextFloat() * 0.28f)
    }

    fun step(dt: Float) {
        if (dt <= 0f) return

        moveRetargetIn -= dt
        val distSq = (targetX - nx) * (targetX - nx) + (targetY - ny) * (targetY - ny)
        if (moveRetargetIn <= 0f || distSq < 0.04f) {
            val next = pickDiskPoint(0.94f)
            targetX = next.first
            targetY = next.second
            moveRetargetIn = 2.2f + rng.nextFloat() * 3.4f
        }

        spinRetargetIn -= dt
        if (spinRetargetIn <= 0f) {
            targetOmega = pickRandomOmega()
            spinRetargetIn = 3.0f + rng.nextFloat() * 4.2f
        }

        breathRetargetIn -= dt
        if (breathRetargetIn <= 0f) {
            targetBreath = lerp(minBreath, maxBreath, rng.nextFloat())
            breathRetargetIn = 2.6f + rng.nextFloat() * 3.8f
        }

        val dx = targetX - nx
        val dy = targetY - ny
        val dist = sqrt(dx * dx + dy * dy)
        val desiredVx = if (dist > 1e-4f) (dx / dist) * desiredSpeed else 0f
        val desiredVy = if (dist > 1e-4f) (dy / dist) * desiredSpeed else 0f

        val velBlend = 1f - exp(-dt * 1.65f)
        vx += (desiredVx - vx) * velBlend
        vy += (desiredVy - vy) * velBlend

        nx += vx * dt
        ny += vy * dt

        val r2 = nx * nx + ny * ny
        if (r2 > 1f) {
            val r = sqrt(r2)
            nx /= r
            ny /= r
            val radialDot = vx * nx + vy * ny
            if (radialDot > 0f) {
                vx -= 1.5f * radialDot * nx
                vy -= 1.5f * radialDot * ny
            }
        }

        val spinBlend = 1f - exp(-dt * 1.55f)
        omega += (targetOmega - omega) * spinBlend
        angle = (angle + omega * dt) % (Math.PI.toFloat() * 2f)

        val breathBlend = 1f - exp(-dt * 0.85f)
        breath = (breath + (targetBreath - breath) * breathBlend).coerceIn(minBreath, maxBreath)
    }
}

private class BackgroundDriftState5 {
    private val seed = Random(System.nanoTime())
    val layer1 = BackgroundLayerDrift(Random(seed.nextInt()), minBreath = 1.00f, maxBreath = 1.12f)
    val layer2 = BackgroundLayerDrift(Random(seed.nextInt()), minBreath = 1.04f, maxBreath = 1.18f)
    val layer3 = BackgroundLayerDrift(Random(seed.nextInt()), minBreath = 1.08f, maxBreath = 1.22f)
    val layer4 = BackgroundLayerDrift(Random(seed.nextInt()), minBreath = 1.06f, maxBreath = 1.24f)
    val layer5 = BackgroundLayerDrift(Random(seed.nextInt()), minBreath = 1.12f, maxBreath = 1.26f)

    fun step(dt: Float) {
        layer1.step(dt)
        layer2.step(dt)
        layer3.step(dt)
        layer4.step(dt)
        layer5.step(dt)
    }
}

private fun buildSmartVibrantBlurredBitmap(
    source: Bitmap,
    targetSize: Int,
    blurSigma: Float,
): Bitmap? {
    return try {
        val scaled = Bitmap.createScaledBitmap(source, targetSize, targetSize, true)
            .copy(Bitmap.Config.ARGB_8888, true)
        val w = scaled.width
        val h = scaled.height
        val pixels = IntArray(w * h)
        scaled.getPixels(pixels, 0, w, 0, 0, w, h)

        processSmartVibrance(pixels)

        if (blurSigma > 0.05f) {
            val radius = (blurSigma * 1.6f).roundToInt().coerceIn(1, 24)
            // 2-pass clamped box blur matching Flutter's _preBlurFromVibrant
            val pass1 = boxBlur(pixels, w, h, radius)
            val pass2 = boxBlur(pass1, w, h, radius)
            scaled.setPixels(pass2, 0, w, 0, 0, w, h)
        } else {
            scaled.setPixels(pixels, 0, w, 0, 0, w, h)
        }
        scaled
    } catch (_: Exception) {
        null
    }
}

/** Exact port of Flutter's _processVibrantRgbaBytes adaptive smart vibrance. */
private fun processSmartVibrance(pixels: IntArray) {
    if (pixels.isEmpty()) return
    var totalLuma = 0.0
    var totalChroma = 0.0
    var maxChromaSeen = 0.0

    for (c in pixels) {
        val r = AndroidColor.red(c) / 255.0
        val g = AndroidColor.green(c) / 255.0
        val b = AndroidColor.blue(c) / 255.0
        totalLuma += luma(r, g, b)
        val maxc = maxOf(r, g, b)
        val minc = minOf(r, g, b)
        val ch = maxc - minc
        totalChroma += ch
        if (ch > maxChromaSeen) maxChromaSeen = ch
    }

    val avgLuma = totalLuma / pixels.size
    val avgChroma = totalChroma / pixels.size
    val brightFactor = smoothstep(0.22, 0.65, avgLuma)
    val darkFactor = 1.0 - smoothstep(0.08, 0.35, avgLuma)
    val mutedFactor = 1.0 - smoothstep(0.06, 0.34, avgChroma)
    val isMono = avgChroma < 0.032 && maxChromaSeen < 0.09
    val lumaCeiling = lerpDouble(0.68, 0.55, brightFactor)

    for (i in pixels.indices) {
        val c = pixels[i]
        val or = AndroidColor.red(c) / 255.0
        val og = AndroidColor.green(c) / 255.0
        val ob = AndroidColor.blue(c) / 255.0

        val l = luma(or, og, ob)
        val maxc = maxOf(or, og, ob)
        val minc = minOf(or, og, ob)
        val chroma = maxc - minc

        if (isMono) {
            val target = compressHighlights(midtoneContrast(l, 0.22), 0.28, lumaCeiling)
            val s = if (l > 1e-5) target / l else 0.0
            pixels[i] = AndroidColor.argb(
                255,
                ((or * s).coerceIn(0.0, 1.0) * 255).roundToInt(),
                ((og * s).coerceIn(0.0, 1.0) * 255).roundToInt(),
                ((ob * s).coerceIn(0.0, 1.0) * 255).roundToInt(),
            )
            continue
        }

        val toneProtect = smoothstep(0.015, 0.09, l) * (1.0 - smoothstep(0.88, 0.97, l))
        val colorProtect = smoothstep(0.018, 0.09, chroma)
        val protect = toneProtect * colorProtect

        val dynamicBoost = 2.0 + 0.95 * mutedFactor + 0.40 * brightFactor
        val baseSatLift = 0.24 + 0.22 * mutedFactor
        val vibrance = 1.0 + (dynamicBoost * (1.0 - chroma) + baseSatLift) * protect

        var r = (l + (or - l) * vibrance).coerceIn(0.0, 1.0)
        var g = (l + (og - l) * vibrance).coerceIn(0.0, 1.0)
        var b = (l + (ob - l) * vibrance).coerceIn(0.0, 1.0)

        val newL = luma(r, g, b)
        if (newL > 1e-5) {
            val s = l / newL
            r = (r * s).coerceIn(0.0, 1.0)
            g = (g * s).coerceIn(0.0, 1.0)
            b = (b * s).coerceIn(0.0, 1.0)
        }

        var workingL = l
        if (darkFactor > 0.01 && protect > 0.01) {
            val lifted = l.coerceIn(0.0, 1.0).pow(0.80)
            workingL = lerpDouble(l, lifted, darkFactor * protect * 0.65)
        }

        val contrasted = midtoneContrast(workingL, 0.38 * protect)
        val targetL = compressHighlights(contrasted, 0.28, lumaCeiling)
        if (l > 1e-5) {
            val s = targetL / l
            r = (r * s).coerceIn(0.0, 1.0)
            g = (g * s).coerceIn(0.0, 1.0)
            b = (b * s).coerceIn(0.0, 1.0)
        }

        pixels[i] = AndroidColor.argb(
            255,
            (r * 255).roundToInt(),
            (g * 255).roundToInt(),
            (b * 255).roundToInt(),
        )
    }
}

private fun boxBlur(src: IntArray, w: Int, h: Int, radius: Int): IntArray {
    if (radius <= 0) return src
    val temp = IntArray(src.size)
    val dst = IntArray(src.size)
    val div = radius * 2 + 1

    for (y in 0 until h) {
        val row = y * w
        var rSum = 0
        var gSum = 0
        var bSum = 0
        for (k in -radius..radius) {
            val px = src[row + k.coerceIn(0, w - 1)]
            rSum += (px shr 16) and 0xFF
            gSum += (px shr 8) and 0xFF
            bSum += px and 0xFF
        }
        for (x in 0 until w) {
            temp[row + x] = (0xFF shl 24) or ((rSum / div) shl 16) or ((gSum / div) shl 8) or (bSum / div)
            val removePx = src[row + (x - radius).coerceIn(0, w - 1)]
            val addPx = src[row + (x + radius + 1).coerceIn(0, w - 1)]
            rSum += ((addPx shr 16) and 0xFF) - ((removePx shr 16) and 0xFF)
            gSum += ((addPx shr 8) and 0xFF) - ((removePx shr 8) and 0xFF)
            bSum += (addPx and 0xFF) - (removePx and 0xFF)
        }
    }

    for (x in 0 until w) {
        var rSum = 0
        var gSum = 0
        var bSum = 0
        for (k in -radius..radius) {
            val px = temp[k.coerceIn(0, h - 1) * w + x]
            rSum += (px shr 16) and 0xFF
            gSum += (px shr 8) and 0xFF
            bSum += px and 0xFF
        }
        for (y in 0 until h) {
            dst[y * w + x] = (0xFF shl 24) or ((rSum / div) shl 16) or ((gSum / div) shl 8) or (bSum / div)
            val removePx = temp[(y - radius).coerceIn(0, h - 1) * w + x]
            val addPx = temp[(y + radius + 1).coerceIn(0, h - 1) * w + x]
            rSum += ((addPx shr 16) and 0xFF) - ((removePx shr 16) and 0xFF)
            gSum += ((addPx shr 8) and 0xFF) - ((removePx shr 8) and 0xFF)
            bSum += (addPx and 0xFF) - (removePx and 0xFF)
        }
    }

    return dst
}

private fun luma(r: Double, g: Double, b: Double): Double = 0.2126 * r + 0.7152 * g + 0.0722 * b
private fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t
private fun lerpDouble(a: Double, b: Double, t: Double): Double = a + (b - a) * t
private fun smoothstep(edge0: Double, edge1: Double, x: Double): Double {
    val t = ((x - edge0) / (edge1 - edge0)).coerceIn(0.0, 1.0)
    return t * t * (3.0 - 2.0 * t)
}
private fun midtoneContrast(x: Double, amount: Double): Double {
    if (amount <= 0.0) return x
    val curved = x * x * (3.0 - 2.0 * x)
    return lerpDouble(x, curved, amount.coerceIn(0.0, 1.0))
}
private fun compressHighlights(x: Double, knee: Double, ceiling: Double): Double {
    if (x <= knee) return x
    val headroom = (ceiling - knee).coerceIn(0.05, 1.0)
    val normalized = ((x - knee) / (1.0 - knee)).coerceIn(0.0, 1.0)
    val compressed = 1.0 - (1.0 - normalized).pow(2.2)
    return knee + headroom * compressed
}
