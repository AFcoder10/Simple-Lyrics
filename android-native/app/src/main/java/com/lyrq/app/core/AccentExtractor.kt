package com.lyrq.app.core

import android.graphics.Bitmap
import androidx.compose.ui.graphics.Color
import android.graphics.Color as AndroidColor

/**
 * Extracts a soft, legible vibrant accent color from album artwork for optional
 * Adaptive Artwork Accent tinting and Song-Change Color Bloom.
 * Returns null for monochrome/neutral covers so UI stays crisp white.
 */
fun extractVibrantAccent(bitmap: Bitmap?): Color? {
    if (bitmap == null || bitmap.isRecycled || bitmap.width <= 0 || bitmap.height <= 0) return null
    val scaled = runCatching { Bitmap.createScaledBitmap(bitmap, 24, 24, true) }.getOrNull() ?: return null
    val pixels = IntArray(24 * 24)
    return try {
        scaled.getPixels(pixels, 0, 24, 0, 0, 24, 24)
        val hsv = FloatArray(3)
        var bestScore = 0f
        var bestR = 255
        var bestG = 255
        var bestB = 255
        for (px in pixels) {
            val a = (px ushr 24) and 0xFF
            if (a < 180) continue
            AndroidColor.colorToHSV(px, hsv)
            val sat = hsv[1]
            val valBright = hsv[2]
            if (sat < 0.28f || valBright < 0.22f) continue
            val score = sat * valBright * (1f - kotlin.math.abs(valBright - 0.75f) * 0.6f)
            if (score > bestScore) {
                bestScore = score
                bestR = (px ushr 16) and 0xFF
                bestG = (px ushr 8) and 0xFF
                bestB = px and 0xFF
            }
        }
        if (bestScore <= 0.14f) return null
        val outHsv = FloatArray(3)
        AndroidColor.RGBToHSV(bestR, bestG, bestB, outHsv)
        outHsv[1] = outHsv[1].coerceIn(0.45f, 0.85f)
        outHsv[2] = outHsv[2].coerceIn(0.76f, 0.98f)
        Color(AndroidColor.HSVToColor(outHsv))
    } catch (_: Exception) {
        null
    } finally {
        if (scaled !== bitmap) scaled.recycle()
    }
}
