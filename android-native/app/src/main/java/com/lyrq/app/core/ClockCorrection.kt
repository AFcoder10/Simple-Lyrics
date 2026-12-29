package com.lyrq.app.core

import kotlin.math.abs

/**
 * Reading a player's pause reports, which [LyricClock] can't take at their word.
 * Direct port of spicylyrics/mobile's ClockCorrection.
 */
object ClockCorrection {
    /** Smaller differences are report jitter, not worth a visible jump. */
    const val JITTER_MS = 150L
    /** A pause report at least this far behind the clock means the song really went back. */
    const val STALE_PAUSE_MAX_MS = 5_000L

    /**
     * Some players (e.g. YouTube Music) report a stale position on pause (up to ~1.3 s behind)
     * and keep counting from it after resume. Keep our stopped place and track the gap as bias.
     */
    fun reportBiasMs(rawMs: Long, predictedMs: Long, biasMs: Long, pauseReport: Boolean): Long {
        if (pauseReport) {
            val behind = predictedMs - rawMs
            return if (rawMs > 0L && behind >= JITTER_MS && behind < STALE_PAUSE_MAX_MS) behind else 0L
        }
        if (biasMs == 0L || rawMs == 0L) return 0L
        val asIs = abs(rawMs - predictedMs)
        val late = abs(rawMs + biasMs - predictedMs)
        return if (late < asIs && late < STALE_PAUSE_MAX_MS) biasMs else 0L
    }
}
