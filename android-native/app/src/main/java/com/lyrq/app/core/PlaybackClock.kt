package com.lyrq.app.core

import kotlin.math.abs
import kotlin.math.roundToLong

/**
 * Authoritative playback position clock for smooth frame-by-frame lyrics and
 * scrubber updates between ~250-500ms native MediaSession updates.
 */
class PlaybackClock(
    private val nativeLagMs: Long = 0L,
    private val nowUsProvider: (() -> Long)? = null,
) {
    companion object {
        private const val SEEK_HOLD_US = 1_200_000L
        private const val TRANSPORT_HOLD_US = 600_000L
        private const val HARD_SYNC_WINDOW_US = 4_000_000L
        private const val HARD_SYNC_TOLERANCE_US = 35_000L
        private const val SEEK_REDIRECT_VOTES = 1
        private const val SEEK_CONFIRM_TOLERANCE_US = 800_000L
        private const val NOISE_TOLERANCE_US = 40_000L
        private const val SOFT_CORRECT_TOLERANCE_US = 180_000L
        private const val SOFT_CORRECT_GAIN = 0.45
        private const val PAUSED_SEEK_TOLERANCE_US = 100_000L
        private const val RESUME_LAG_TOLERANCE_US = 35_000L
    }

    private var positionUs = 0L
    private var anchorUs = 0L
    private var playing = false
    private var rate = 1f
    private var durationUs = 0L
    private var lastNativePosUs: Long? = null
    private var lastSampleTimeMs: Long = -1L

    private var previewing = false
    private var previewPosUs = 0L

    private var seekTargetUs: Long? = null
    private var seekExpiresUs = 0L
    private var seekRedirectCount = 0

    private var wantedAdvancing: Boolean? = null
    private var transportExpiresUs = 0L
    private var hardSyncUntilUs = 0L

    private val nowUs: Long
        get() = nowUsProvider?.invoke() ?: (System.nanoTime() / 1_000L)

    val positionMs: Long
        get() = currentPositionUs / 1_000L

    val currentPositionUs: Long
        get() = if (previewing) previewPosUs else advancingPositionUs

    private val advancingPositionUs: Long
        get() {
            if (!playing) return positionUs
            val elapsed = nowUs - anchorUs
            if (elapsed <= 0L) return positionUs
            val scaled = if (rate == 1f) elapsed else (elapsed * rate.toDouble()).roundToLong()
            val next = positionUs + scaled
            return if (durationUs > 0L && next > durationUs) durationUs else next
        }

    val isPreviewing: Boolean
        get() = previewing

    fun sync(
        positionMs: Long,
        isPlaying: Boolean,
        durationMs: Long = 0L,
        playbackRate: Float = 1f,
        songChanged: Boolean = false,
        sampleTimeMs: Long = 0L,
    ) {
        val deliveryLagMs = if (isPlaying && sampleTimeMs > 0L) {
            val rawLag = android.os.SystemClock.elapsedRealtime() - sampleTimeMs
            if (rawLag in 1L..500L) (rawLag * (if (playbackRate > 0f) playbackRate else 1f)).toLong() else 0L
        } else {
            0L
        }
        var nativeUs = (positionMs + deliveryLagMs + nativeLagMs).coerceAtLeast(0L) * 1_000L
        val durUs = durationMs.coerceAtLeast(0L) * 1_000L
        if (durUs > 0L && nativeUs > durUs) nativeUs = durUs

        if (songChanged) {
            reset()
            durationUs = durUs
            positionUs = nativeUs
            anchorUs = nowUs
            playing = isPlaying
            rate = if (playbackRate > 0f && isPlaying) playbackRate else 1f
            lastNativePosUs = if (sampleTimeMs > 0L) nativeUs else null
            lastSampleTimeMs = sampleTimeMs
            hardSyncUntilUs = nowUs + HARD_SYNC_WINDOW_US
            return
        }

        // Ignore duplicate re-emits of the exact same sample (e.g. async album art / queue copy)
        if (sampleTimeMs > 0L &&
            sampleTimeMs == lastSampleTimeMs &&
            isPlaying == playing &&
            seekTargetUs == null
        ) {
            durationUs = durUs
            return
        }

        durationUs = durUs
        val advancing = resolveAdvancing(isPlaying)
        val effectiveRate = if (playbackRate > 0f && advancing) playbackRate else 1f

        val derivedUs = advancingPositionUs
        positionUs = derivedUs
        anchorUs = nowUs
        rate = effectiveRate

        val wasPlaying = playing
        val prevNative = lastNativePosUs
        val sameSample = sampleTimeMs > 0L && sampleTimeMs == lastSampleTimeMs
        lastNativePosUs = nativeUs
        if (sampleTimeMs > 0L) lastSampleTimeMs = sampleTimeMs

        if (applySeekGate(nativeUs, derivedUs, advancing)) {
            playing = advancing
            return
        }

        if (wantedAdvancing != null) {
            playing = advancing
            if (abs(nativeUs - derivedUs) > RESUME_LAG_TOLERANCE_US) {
                positionUs = nativeUs
                anchorUs = nowUs
            }
            return
        }

        if (!advancing) {
            playing = false
            applyPausedSample(nativeUs, derivedUs, wasPlaying)
            return
        }

        playing = true

        if (!wasPlaying) {
            applyResumeSample(nativeUs, derivedUs)
            return
        }

        // Only skip identical nativeUs when it came from the same timestamped sample.
        // A fresh report (e.g. real pos=0 after a track switch) must ALWAYS be applied.
        if (sameSample && prevNative == nativeUs && nativeUs != derivedUs) {
            return
        }

        applyPlayingSample(nativeUs, derivedUs)
    }

    private fun resolveAdvancing(nativeAdvancing: Boolean): Boolean {
        val wanted = wantedAdvancing ?: return nativeAdvancing
        if (nativeAdvancing == wanted) {
            wantedAdvancing = null
            return nativeAdvancing
        }
        if (nowUs < transportExpiresUs) return wanted
        wantedAdvancing = null
        return nativeAdvancing
    }

    fun setAdvancing(advancing: Boolean) {
        positionUs = advancingPositionUs
        anchorUs = nowUs
        playing = advancing
        wantedAdvancing = advancing
        transportExpiresUs = nowUs + TRANSPORT_HOLD_US
    }

    private fun applySeekGate(nativeUs: Long, derivedUs: Long, isPlaying: Boolean): Boolean {
        val target = seekTargetUs ?: return false
        if (abs(nativeUs - target) <= SEEK_CONFIRM_TOLERANCE_US) {
            clearSeek()
            positionUs = nativeUs
            anchorUs = nowUs
            return true
        }
        if (nowUs < seekExpiresUs) {
            seekRedirectCount = 0
            return true
        }
        if (abs(nativeUs - derivedUs) > SEEK_CONFIRM_TOLERANCE_US) {
            seekRedirectCount++
            if (seekRedirectCount >= SEEK_REDIRECT_VOTES) {
                clearSeek()
                positionUs = nativeUs
                anchorUs = nowUs
                playing = isPlaying
                return true
            }
        } else {
            seekRedirectCount = 0
        }
        return true
    }

    private fun applyPausedSample(nativeUs: Long, derivedUs: Long, wasPlaying: Boolean) {
        if (wasPlaying) {
            if (abs(nativeUs - derivedUs) <= RESUME_LAG_TOLERANCE_US) return
            positionUs = nativeUs
            anchorUs = nowUs
            return
        }
        if (abs(nativeUs - derivedUs) <= PAUSED_SEEK_TOLERANCE_US) return
        positionUs = nativeUs
        anchorUs = nowUs
    }

    private fun applyResumeSample(nativeUs: Long, derivedUs: Long) {
        // Always allow both forward and backward snap on resume so play/pause
        // audio buffer rewind or Bluetooth latency never leaves lyrics drifted.
        hardSyncUntilUs = nowUs + HARD_SYNC_WINDOW_US
        if (derivedUs > 0L && abs(nativeUs - derivedUs) <= RESUME_LAG_TOLERANCE_US) return
        positionUs = nativeUs
        anchorUs = nowUs
    }

    private fun applyPlayingSample(nativeUs: Long, derivedUs: Long) {
        val errorUs = nativeUs - derivedUs
        val absErr = abs(errorUs)
        if (nowUs < hardSyncUntilUs) {
            if (absErr <= HARD_SYNC_TOLERANCE_US) return
            positionUs = nativeUs
            anchorUs = nowUs
            return
        }
        if (absErr <= NOISE_TOLERANCE_US) return

        positionUs = if (absErr <= SOFT_CORRECT_TOLERANCE_US) {
            derivedUs + (errorUs * SOFT_CORRECT_GAIN).roundToLong()
        } else {
            nativeUs
        }
        anchorUs = nowUs
    }

    private fun clearSeek() {
        seekTargetUs = null
        seekExpiresUs = 0L
        seekRedirectCount = 0
    }

    fun beginPreview() {
        previewPosUs = currentPositionUs
        previewing = true
    }

    fun updatePreview(positionMs: Long) {
        if (!previewing) return
        previewPosUs = positionMs.coerceAtLeast(0L) * 1_000L
    }

    fun endPreview() {
        if (!previewing) return
        previewing = false
        beginSeek(previewPosUs / 1_000L)
    }

    fun beginSeek(targetMs: Long) {
        val targetUs = targetMs.coerceAtLeast(0L) * 1_000L
        positionUs = targetUs
        anchorUs = nowUs
        seekTargetUs = targetUs
        seekExpiresUs = nowUs + SEEK_HOLD_US
        seekRedirectCount = 0
        lastNativePosUs = null
    }

    /**
     * Hard-snaps the clock directly to the latest native MediaSession report,
     * bypassing noise tolerance, backward-wobble hold, soft damping, and pending seek gates.
     */
    fun forceSnap(
        positionMs: Long,
        isPlaying: Boolean,
        durationMs: Long = 0L,
        playbackRate: Float = 1f,
        sampleTimeMs: Long = 0L,
    ) {
        val deliveryLagMs = if (isPlaying && sampleTimeMs > 0L) {
            val rawLag = android.os.SystemClock.elapsedRealtime() - sampleTimeMs
            if (rawLag in 1L..500L) (rawLag * (if (playbackRate > 0f) playbackRate else 1f)).toLong() else 0L
        } else {
            0L
        }
        var nativeUs = (positionMs + deliveryLagMs + nativeLagMs).coerceAtLeast(0L) * 1_000L
        val durUs = durationMs.coerceAtLeast(0L) * 1_000L
        if (durUs > 0L && nativeUs > durUs) nativeUs = durUs
        clearSeek()
        wantedAdvancing = null
        transportExpiresUs = 0L
        previewing = false
        durationUs = durUs
        positionUs = nativeUs
        anchorUs = nowUs
        playing = isPlaying
        rate = if (playbackRate > 0f && isPlaying) playbackRate else 1f
        lastNativePosUs = if (sampleTimeMs > 0L) nativeUs else null
        lastSampleTimeMs = sampleTimeMs
        hardSyncUntilUs = nowUs + HARD_SYNC_WINDOW_US
    }

    /**
     * Smart per-active-line drift check: leaves playback untouched within [toleranceMs] (default 10ms),
     * smoothly slews moderate drift (10..120ms), and snaps directly above 120ms.
     */
    fun smoothAlignIfDrifted(
        positionMs: Long,
        isPlaying: Boolean,
        durationMs: Long = 0L,
        playbackRate: Float = 1f,
        sampleTimeMs: Long = 0L,
        toleranceMs: Long = 10L,
    ): Boolean {
        if (!isPlaying || previewing || seekTargetUs != null) return false
        val deliveryLagMs = if (sampleTimeMs > 0L) {
            val rawLag = android.os.SystemClock.elapsedRealtime() - sampleTimeMs
            if (rawLag in 1L..500L) (rawLag * (if (playbackRate > 0f) playbackRate else 1f)).toLong() else 0L
        } else {
            0L
        }
        var nativeUs = (positionMs + deliveryLagMs + nativeLagMs).coerceAtLeast(0L) * 1_000L
        val durUs = durationMs.coerceAtLeast(0L) * 1_000L
        if (durUs > 0L && nativeUs > durUs) nativeUs = durUs

        val derivedUs = advancingPositionUs
        val errorUs = nativeUs - derivedUs
        val absErr = abs(errorUs)
        if (absErr <= toleranceMs * 1_000L) return false

        durationUs = durUs
        positionUs = if (absErr <= 120_000L) {
            derivedUs + (errorUs * 0.50).roundToLong()
        } else {
            nativeUs
        }
        anchorUs = nowUs
        playing = true
        rate = if (playbackRate > 0f) playbackRate else 1f
        lastNativePosUs = if (sampleTimeMs > 0L) nativeUs else null
        if (sampleTimeMs > 0L) lastSampleTimeMs = sampleTimeMs
        return true
    }

    fun reset() {
        positionUs = 0L
        anchorUs = nowUs
        playing = false
        rate = 1f
        durationUs = 0L
        lastNativePosUs = null
        lastSampleTimeMs = -1L
        previewing = false
        previewPosUs = 0L
        wantedAdvancing = null
        transportExpiresUs = 0L
        hardSyncUntilUs = 0L
        clearSeek()
    }
}
