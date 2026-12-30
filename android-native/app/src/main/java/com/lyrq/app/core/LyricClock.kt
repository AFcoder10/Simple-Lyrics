package com.lyrq.app.core

import kotlin.math.abs

/**
 * Authoritative playback clock ported directly from spicylyrics/mobile's LyricClock.
 *
 * - Local players stamp each report when measured and agree within ~1-2 ms: any fresh report
 *   differing by [MIN_MOVE_MS] (15 ms) or more is applied immediately (no slow damping or
 *   backward deadzone).
 * - Remote/relayed sessions ([Report.relayed]) use a 2-vote filter at [AGREE_AFTER_MS] (300 ms)
 *   to ignore stray ahead reports while still snapping on seeks, jumps, and song starts.
 * - Pause reports run through [ClockCorrection.reportBiasMs] so players like YouTube Music
 *   that carry a stale pause sample never drag lyrics backward.
 */
class LyricClock(nowMs: Long) {
    data class Anchor(val positionMs: Long, val atMs: Long, val speed: Float, val isPlaying: Boolean)

    data class Report(
        val state: Int,
        val playing: Boolean,
        val positionMs: Long,
        val updatedAtMs: Long,
        val speed: Float,
        val relayed: Boolean = false,
    )

    data class Outcome(val driftMs: Long, val appliedMs: Long, val biasMs: Long)

    private class Vote(val atMs: Long, val positionMs: Long, val speed: Float) {
        fun positionAt(nowMs: Long) = positionMs + ((nowMs - atMs) * speed).toLong()
    }

    @Volatile
    var anchor = Anchor(0L, nowMs, 0f, false)
        private set

    private var lastReport: Report? = null

    var biasMs = 0L
        private set

    private var stalePauseAtMs = 0L
    private val votes = ArrayDeque<Vote>()

    val isPlaying get() = anchor.isPlaying

    fun positionAt(nowMs: Long): Long {
        val a = anchor
        val elapsed = if (a.isPlaying) (nowMs - a.atMs).coerceAtLeast(0L) else 0L
        return (a.positionMs + elapsed * a.speed).toLong().coerceAtLeast(0L)
    }

    fun isFresh(report: Report) = report != lastReport

    fun onReport(report: Report, nowMs: Long, snap: Boolean = false): Outcome {
        val fresh = isFresh(report)
        val wasPlaying = lastReport?.playing == true
        lastReport = report
        val elapsed = if (report.playing) (nowMs - report.updatedAtMs).coerceAtLeast(0L) else 0L
        val raw = (report.positionMs + elapsed * report.speed).toLong().coerceAtLeast(0L)
        val predicted = positionAt(nowMs)
        val pauseReport = fresh && wasPlaying && report.state == STATE_PAUSED
        val resuming = report.playing && !anchor.isPlaying
        if (resuming && abs(report.positionMs - stalePauseAtMs) >= RESUME_CARRIES_ON_MS) biasMs = 0L
        biasMs = when {
            snap -> 0L
            else -> ClockCorrection.reportBiasMs(
                rawMs = raw,
                predictedMs = predicted,
                biasMs = biasMs,
                pauseReport = pauseReport,
            )
        }
        if (pauseReport) stalePauseAtMs = report.positionMs
        val reported = raw + biasMs
        val drift = reported - predicted
        val speedChanged = report.playing && anchor.isPlaying && report.speed != anchor.speed
        val adjustment = when {
            pauseReport && !report.relayed && !snap && drift in -PAUSE_LAG_MAX_MS until 0L -> {
                votes.clear()
                0L
            }
            snap || speedChanged || !report.playing -> {
                votes.clear()
                drift
            }
            !report.relayed -> {
                votes.clear()
                if (abs(drift) >= LOCAL_MIN_MOVE_MS) drift else 0L
            }
            !anchor.isPlaying -> {
                votes.clear()
                vote(reported, drift, nowMs, report.speed)
            }
            else -> vote(reported, drift, nowMs, report.speed)
        }
        anchor = Anchor(
            positionMs = (predicted + adjustment).coerceAtLeast(0L),
            atMs = nowMs,
            speed = report.speed,
            isPlaying = report.playing,
        )
        return Outcome(drift, adjustment, biasMs)
    }

    private fun vote(reportedMs: Long, driftMs: Long, nowMs: Long, speed: Float): Long {
        while (votes.isNotEmpty() && (nowMs - votes.first().atMs > VOTE_WINDOW_MS || votes.size >= MAX_VOTES)) {
            votes.removeFirst()
        }
        val vote = Vote(nowMs, reportedMs, speed)
        if (abs(driftMs) >= JUMP_MS || (reportedMs < SONG_START_MS && abs(driftMs) >= MIN_MOVE_MS)) {
            votes.clear()
            votes.addLast(vote)
            return driftMs
        }
        votes.addLast(vote)
        if (abs(driftMs) < MIN_MOVE_MS) return 0L
        val agreeing = votes.filter { abs(it.positionAt(nowMs) - reportedMs) < AGREE_MS }
        if (agreeing.none { nowMs - it.atMs >= AGREE_AFTER_MS }) return 0L
        val positions = agreeing.map { it.positionAt(nowMs) }.sorted()
        val adjustment = positions[positions.size / 2] - (reportedMs - driftMs)
        return if (abs(adjustment) >= MIN_MOVE_MS) adjustment else 0L
    }

    fun seekTo(targetMs: Long, nowMs: Long) {
        anchor = anchor.copy(positionMs = targetMs.coerceAtLeast(0L), atMs = nowMs)
        biasMs = 0L
        votes.clear()
    }

    fun startTrack(nowMs: Long, speed: Float, playing: Boolean) {
        anchor = Anchor(0L, nowMs, speed, playing)
        biasMs = 0L
        votes.clear()
    }

    fun reset(nowMs: Long) {
        anchor = Anchor(0L, nowMs, 0f, false)
        lastReport = null
        biasMs = 0L
        stalePauseAtMs = 0L
        votes.clear()
    }

    companion object {
        fun playingSpeed(playing: Boolean, reported: Float): Float =
            if (playing && !(reported > 0f)) 1f else reported

        const val MIN_MOVE_MS = 15L
        const val LOCAL_MIN_MOVE_MS = 4L
        const val AGREE_MS = 30L
        const val JUMP_MS = 1_000L
        const val SONG_START_MS = 3_000L
        const val AGREE_AFTER_MS = 300L
        const val RESUME_CARRIES_ON_MS = 50L
        const val PAUSE_LAG_MAX_MS = 150L
        const val VOTE_WINDOW_MS = 5_000L
        private const val MAX_VOTES = 64
        private const val STATE_PAUSED = 2
    }
}
