package com.lyrq.app.core

import android.app.Notification
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadata
import android.media.session.MediaController
import android.media.session.MediaSession
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.Executors
import kotlin.math.abs

/**
 * NotificationListenerService using the same session-selection and transport-control
 * model as spicylyrics/mobile:
 * - Exact ComponentName permission check + requestRebind on disconnect
 * - SessionStickiness (2s grace) + prefer playing local session
 * - Pure Android MediaController.transportControls (play/pause/next/prev/seekTo)
 * - ACTION_SEEK_TO check + fast 100ms confirmation polling while a seek is pending
 */
class MediaNotificationListener : NotificationListenerService() {

    companion object {
        private const val TAG = "MediaNotifListener"
        private const val APPLE_MUSIC_PACKAGE = "com.apple.android.music"
        private const val SESSION_SWITCH_GRACE_MS = 2_000L
        private const val SEEK_POLL_INTERVAL_MS = 100L
        private const val PERIODIC_CHECK_MS = 2_000L
        private const val TRACK_REPORT_FRESH_MS = 1_000L
        private const val END_BUFFERING_MS = 2_000L
        private const val AUTO_RESYNC_DELAY_MS = 1_200L
        private const val AUTO_RESYNC_MIN_POS_MS = 400L
        private const val AUTO_RESYNC_MAX_POS_MS = 12_000L
        private const val SEEK_CONFIRM_TIMEOUT_MS = 1_500L
        private const val SEEK_CONFIRM_TOLERANCE_MS = 750L

        private val IN_BETWEEN_STATES = setOf(
            PlaybackState.STATE_BUFFERING,
            PlaybackState.STATE_CONNECTING,
            PlaybackState.STATE_SKIPPING_TO_NEXT,
            PlaybackState.STATE_SKIPPING_TO_PREVIOUS,
            PlaybackState.STATE_SKIPPING_TO_QUEUE_ITEM,
        )

        @Volatile
        private var instance: MediaNotificationListener? = null

        private val _mediaState = MutableStateFlow(MediaState.Empty)
        val mediaState: StateFlow<MediaState> = _mediaState.asStateFlow()

        fun isPermissionGranted(context: Context): Boolean {
            val component = ComponentName(context, MediaNotificationListener::class.java)
            return Settings.Secure.getString(
                context.contentResolver,
                "enabled_notification_listeners",
            ).orEmpty()
                .split(':')
                .any { ComponentName.unflattenFromString(it) == component }
        }

        fun requestPermission(context: Context) {
            context.startActivity(
                Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                },
            )
        }

        /**
         * Reads the player's current live extrapolated playback time directly from the attached
         * MediaController without triggering state broadcasts or clearing pending commands.
         * Returns (positionMs, isAdvancing, durationMs, playbackRate, sampleTimeMs) or null.
         */
        fun readLivePosition(): LivePositionSample? {
            val svc = instance ?: return null
            val ctrl = svc.activeController ?: return null
            val st = ctrl.playbackState ?: return null
            val rawPos = st.position
            if (rawPos < 0L) return null
            val now = SystemClock.elapsedRealtime()
            val speed = st.playbackSpeed
            val advancing = st.state == PlaybackState.STATE_PLAYING && speed != 0f
            val pos = if (advancing && st.lastPositionUpdateTime > 0L) {
                rawPos + ((now - st.lastPositionUpdateTime).coerceAtLeast(0L) * speed).toLong()
            } else {
                rawPos
            }
            val duration = (ctrl.metadata?.getLong(MediaMetadata.METADATA_KEY_DURATION) ?: 0L).coerceAtLeast(0L)
            val clamped = if (duration > 0L) pos.coerceIn(0L, duration) else pos.coerceAtLeast(0L)
            return LivePositionSample(
                positionMs = clamped,
                isAdvancing = advancing,
                durationMs = duration,
                playbackRate = speed,
                sampleTimeMs = now,
            )
        }

        /**
         * Reads the authoritative LyricClock position lock-free (zero Binder IPC, zero alloc).
         * Direct match with spicylyrics/mobile's ExternalPlaybackViewModel.currentPositionMs().
         */
        fun currentPositionMs(): Long {
            val svc = instance ?: return 0L
            val pos = svc.lyricClock.positionAt(SystemClock.elapsedRealtime())
            val dur = _mediaState.value.durationMs
            return if (dur > 0L) pos.coerceIn(0L, dur) else pos.coerceAtLeast(0L)
        }

        /**
         * Exact spicylyrics/mobile resync(): on seekable players that haven't refused seeks,
         * sends seekTo(currentPositionMs()) to force the player to re-anchor and emit a fresh
         * PlaybackState report; otherwise snaps directly from the controller's live report.
         */
        fun resyncNow(): Boolean {
            val svc = instance ?: return false
            val active = svc.activeController ?: return false
            val seekable = ((active.playbackState?.actions ?: 0L) and PlaybackState.ACTION_SEEK_TO) != 0L
            val bySeek = seekable && active.packageName != svc.seekRefusedBy && svc.lyricClock.isPlaying
            val pos = currentPositionMs()
            Log.d("LyrqSync", "resync: pkg=${active.packageName} clock=$pos bias=${svc.lyricClock.biasMs} bySeek=$bySeek")
            if (bySeek) {
                svc.performSeekTo(pos, resync = true)
                return true
            }
            return resyncFromReports()
        }

        /**
         * Silent report-only resync (used on ON_START / ON_RESUME and non-seekable players).
         * Never sends transportControls.seekTo().
         */
        fun resyncFromReports(): Boolean {
            val svc = instance ?: return false
            val ctrl = svc.activeController ?: return false
            val st = ctrl.playbackState ?: return false
            svc.resyncOnNextReport = true
            val outcome = svc.reconcileClock(st, force = true, snap = st.state == PlaybackState.STATE_PLAYING) ?: return false
            return abs(outcome.appliedMs) >= LyricClock.LOCAL_MIN_MOVE_MS
        }

        fun forceRefreshState() {
            instance?.let { svc ->
                svc.awaitingTrackReport = false
                svc.pendingSeek = null
                svc.mainHandler.removeCallbacks(svc.seekPollRunnable)
                svc.activeController?.playbackState?.let { svc.reconcileClock(it, force = true, snap = true) }
                svc.publishState()
            }
        }

        fun refreshState() {
            instance?.publishState()
        }

        fun play() {
            instance?.performPlay()
        }

        fun pause() {
            instance?.performPause()
        }

        fun togglePlayPause() {
            instance?.performTogglePlayPause()
        }

        fun next() {
            instance?.performNext()
        }

        fun previous() {
            instance?.performPrevious()
        }

        fun seekTo(positionMs: Long) {
            instance?.performSeekTo(positionMs)
        }

        fun skipToQueueItem(id: Long) {
            instance?.performSkipToQueueItem(id)
        }
    }

    data class LivePositionSample(
        val positionMs: Long,
        val isAdvancing: Boolean,
        val durationMs: Long,
        val playbackRate: Float,
        val sampleTimeMs: Long,
    )

    private data class PendingSeek(
        val targetMs: Long,
        val startedAtElapsedMs: Long,
        val resync: Boolean = false,
    )

    private var mediaSessionManager: MediaSessionManager? = null
    private var activeController: MediaController? = null
    private var currentToken: MediaSession.Token? = null
    private var stickySinceMs: Long = Long.MIN_VALUE / 2
    private var pendingSeek: PendingSeek? = null
    private val mainHandler = Handler(Looper.getMainLooper())
    private val artExecutor = Executors.newSingleThreadExecutor()

    private var lastArtKey: String? = null
    private var cachedArt: Bitmap? = null
    private val lyricClock = LyricClock(SystemClock.elapsedRealtime())
    private var endBufferingReport: LyricClock.Report? = null
    private var lastReportAt = 0L
    private var lastReportedState: Int? = null
    private var lastReportedSpeed = 1f
    private var lastReportedTrackKey: String? = null
    private var lastReportedTrackIdentity: String? = null
    private var awaitingTrackReport = false
    private var autoResyncNeeded = false
    private var autoResyncScheduled = false
    private var resyncOnNextReport = false
    private var seekRefusedBy: String? = null
    private var lastBroadcastTime = 0L
    private var lastBroadcastPos = -1L
    private var listenerRegistered = false

    private val autoResyncRunnable = Runnable {
        autoResyncScheduled = false
        if (!autoResyncNeeded) return@Runnable
        val active = activeController ?: return@Runnable
        if (active.packageName != APPLE_MUSIC_PACKAGE || active.packageName == seekRefusedBy) {
            autoResyncNeeded = false
            return@Runnable
        }
        val st = active.playbackState ?: return@Runnable
        if (st.state != PlaybackState.STATE_PLAYING || pendingSeek != null) return@Runnable
        val canSeek = (st.actions and PlaybackState.ACTION_SEEK_TO) != 0L
        if (!canSeek) {
            autoResyncNeeded = false
            return@Runnable
        }
        val pos = lyricClock.positionAt(SystemClock.elapsedRealtime())
        if (pos !in AUTO_RESYNC_MIN_POS_MS..AUTO_RESYNC_MAX_POS_MS) {
            autoResyncNeeded = false
            return@Runnable
        }
        autoResyncNeeded = false
        Log.d("LyrqSync", "autoResync: pkg=${active.packageName} seekTo($pos)")
        performSeekTo(pos, resync = true)
    }

    private fun cancelAutoResync() {
        autoResyncNeeded = false
        autoResyncScheduled = false
        mainHandler.removeCallbacks(autoResyncRunnable)
    }

    private fun maybeScheduleAutoResync(stateCode: Int?) {
        if (!autoResyncNeeded || autoResyncScheduled) return
        if (activeController?.packageName != APPLE_MUSIC_PACKAGE) {
            autoResyncNeeded = false
            return
        }
        if (stateCode == PlaybackState.STATE_PLAYING) {
            autoResyncScheduled = true
            mainHandler.postDelayed(autoResyncRunnable, AUTO_RESYNC_DELAY_MS)
        }
    }

    private val sessionRecheck = Runnable {
        refreshSessions()
    }

    // Simple spicylyrics/mobile heartbeat: checks the active controller every 2s while playing
    // (100ms only during an active seek). Never fights LyricClock with rapid polling.
    private val syncPollRunnable = object : Runnable {
        override fun run() {
            val ctrl = activeController ?: return
            val st = ctrl.playbackState ?: return
            if (st.state != PlaybackState.STATE_PLAYING && st.state != PlaybackState.STATE_BUFFERING) {
                return
            }
            if (pendingSeek == null) {
                val now = SystemClock.elapsedRealtime()
                val outcome = reconcileClock(st, force = false)
                if (outcome != null) {
                    Log.d(
                        "LyrqSync",
                        "poll fresh state=${st.state} pos=${st.position} age=${now - st.lastPositionUpdateTime}ms " +
                            "drift=${outcome.driftMs}ms applied=${outcome.appliedMs}ms clock=${lyricClock.positionAt(now)}",
                    )
                    if (abs(outcome.appliedMs) >= LyricClock.LOCAL_MIN_MOVE_MS) {
                        publishState()
                    }
                } else {
                    Log.d(
                        "LyrqSync",
                        "poll stale state=${st.state} pos=${st.position} age=${now - st.lastPositionUpdateTime}ms " +
                            "clock=${lyricClock.positionAt(now)} dur=${activeController?.metadata?.getLong(MediaMetadata.METADATA_KEY_DURATION) ?: 0L}",
                    )
                }
            }
            mainHandler.postDelayed(this, PERIODIC_CHECK_MS)
        }
    }

    private fun updateSyncPolling(stateCode: Int?) {
        mainHandler.removeCallbacks(syncPollRunnable)
        if (stateCode == PlaybackState.STATE_PLAYING || stateCode == PlaybackState.STATE_BUFFERING) {
            mainHandler.postDelayed(syncPollRunnable, PERIODIC_CHECK_MS)
        }
    }

    private fun reconcileClock(
        playback: PlaybackState,
        force: Boolean = false,
        trackChanged: Boolean = false,
        snap: Boolean = trackChanged,
    ): LyricClock.Outcome? {
        if (playback.position < 0L) return null
        val playing = playback.state == PlaybackState.STATE_PLAYING
        val speed = LyricClock.playingSpeed(playing, playback.playbackSpeed)
        val relayed = activeController?.playbackInfo?.playbackType == MediaController.PlaybackInfo.PLAYBACK_TYPE_REMOTE
        val report = LyricClock.Report(
            state = playback.state,
            playing = playing,
            positionMs = playback.position,
            updatedAtMs = playback.lastPositionUpdateTime,
            speed = speed,
            relayed = relayed,
        )
        // Spotify reports STATE_BUFFERING at its end position ~1s before the next track starts.
        // Keep the clock running there and ignore that report for the incoming track too.
        val duration = (activeController?.metadata?.getLong(MediaMetadata.METADATA_KEY_DURATION) ?: 0L).coerceAtLeast(0L)
        if (!trackChanged && playback.state == PlaybackState.STATE_BUFFERING && lyricClock.isPlaying &&
            duration > 0L && playback.position >= duration - END_BUFFERING_MS
        ) {
            Log.d(
                "LyrqSync",
                "endBuffering pkg=${activeController?.packageName} pos=${playback.position} dur=$duration clock=${lyricClock.positionAt(SystemClock.elapsedRealtime())}",
            )
            endBufferingReport = report
            return null
        }
        val fresh = lyricClock.isFresh(report) && report != endBufferingReport
        val now = SystemClock.elapsedRealtime()
        if (trackChanged && (report == endBufferingReport || (!fresh && now - lastReportAt > TRACK_REPORT_FRESH_MS))) {
            Log.d(
                "LyrqSync",
                "startTrack(0) pkg=${activeController?.packageName} state=${playback.state} pos=${playback.position} " +
                    "age=${now - playback.lastPositionUpdateTime}ms fresh=$fresh endBuf=${report == endBufferingReport} sinceLast=${now - lastReportAt}ms",
            )
            lyricClock.startTrack(now, speed, playing)
            awaitingTrackReport = true
            return null
        }
        if (!force && !fresh) return null
        val resyncNext = resyncOnNextReport && fresh && playing
        if (resyncNext) resyncOnNextReport = false
        val firstOfTrack = awaitingTrackReport && fresh
        if (firstOfTrack) awaitingTrackReport = false
        if (fresh) lastReportAt = now
        val beforeClock = lyricClock.positionAt(now)
        val outcome = lyricClock.onReport(report, now, snap = snap || resyncNext || firstOfTrack)
        Log.d(
            "LyrqSync",
            "report pkg=${activeController?.packageName} state=${playback.state} pos=${playback.position} " +
                "age=${now - playback.lastPositionUpdateTime}ms speed=${playback.playbackSpeed} " +
                "drift=${outcome.driftMs}ms applied=${outcome.appliedMs}ms bias=${outcome.biasMs}ms " +
                "fresh=$fresh force=$force snap=${snap || resyncNext || firstOfTrack} tc=$trackChanged fot=$firstOfTrack " +
                "before=$beforeClock after=${lyricClock.positionAt(now)} relayed=$relayed",
        )
        return outcome
    }

    private val seekPollRunnable = object : Runnable {
        override fun run() {
            val pending = pendingSeek ?: return
            val elapsed = SystemClock.elapsedRealtime() - pending.startedAtElapsedMs
            val liveState = activeController?.playbackState
            val currentPos = currentExtrapolatedPositionMs(liveState)
            val confirmed = currentPos >= 0L && abs(currentPos - pending.targetMs) <= SEEK_CONFIRM_TOLERANCE_MS
            if (confirmed || elapsed >= SEEK_CONFIRM_TIMEOUT_MS) {
                pendingSeek = null
                if (confirmed && pending.resync) {
                    seekRefusedBy = null
                } else if (!confirmed && pending.resync) {
                    seekRefusedBy = activeController?.packageName
                    resyncOnNextReport = activeController != null
                }
                if (liveState != null) {
                    reconcileClock(liveState, force = true, snap = true)
                }
                publishState()
                Log.d(TAG, "Seek finished target=${pending.targetMs} current=$currentPos confirmed=$confirmed resync=${pending.resync} elapsed=${elapsed}ms")
                return
            }
            publishState()
            mainHandler.postDelayed(this, SEEK_POLL_INTERVAL_MS)
        }
    }

    private val sessionCallback = object : MediaController.Callback() {
        override fun onMetadataChanged(metadata: MediaMetadata?) {
            val key = trackKeyOf(metadata)
            val identity = trackIdentityOf(metadata)
            val liveState = activeController?.playbackState
            val now = SystemClock.elapsedRealtime()
            val mediaId = metadata?.description?.mediaId ?: metadata?.getString(MediaMetadata.METADATA_KEY_MEDIA_ID)
            val dur = metadata?.getLong(MediaMetadata.METADATA_KEY_DURATION) ?: 0L
            val identityChanged = identity != lastReportedTrackIdentity
            Log.d(
                "LyrqSync",
                "meta changed=${key != lastReportedTrackKey} idChanged=$identityChanged key='$key' mediaId=$mediaId dur=$dur " +
                    "state=${liveState?.state} pos=${liveState?.position} age=${liveState?.let { now - it.lastPositionUpdateTime }}ms clock=${lyricClock.positionAt(now)}",
            )
            if (identityChanged) {
                val trackChanged = key != lastReportedTrackKey
                lastReportedTrackKey = key
                lastReportedTrackIdentity = identity
                if (trackChanged) {
                    pendingSeek = null
                    mainHandler.removeCallbacks(seekPollRunnable)
                    cancelAutoResync()
                    if (activeController?.packageName == APPLE_MUSIC_PACKAGE) {
                        autoResyncNeeded = true
                    }
                }
                liveState?.let {
                    reconcileClock(it, force = true, trackChanged = trackChanged, snap = true)
                } ?: if (trackChanged) {
                    lyricClock.startTrack(SystemClock.elapsedRealtime(), 1f, false)
                    awaitingTrackReport = true
                } else Unit
                maybeScheduleAutoResync(liveState?.state)
                publishState()
            }
        }

        override fun onPlaybackStateChanged(state: PlaybackState?) {
            // Always prefer the controller's live PlaybackState (age 0-2 ms in Media3)
            // over the callback snapshot (which can be 30-90 ms stale on delivery).
            val liveState = activeController?.playbackState ?: state
            if (liveState == null) {
                if (lastReportedState != null) publishState()
                return
            }
            val now = SystemClock.elapsedRealtime()
            Log.d(
                "LyrqSync",
                "cb state=${liveState.state} pos=${liveState.position} age=${now - liveState.lastPositionUpdateTime}ms " +
                    "snapAge=${state?.let { now - it.lastPositionUpdateTime }}ms speed=${liveState.playbackSpeed} clock=${lyricClock.positionAt(now)} " +
                    "pendingSeek=${pendingSeek != null}",
            )

            if (liveState.state == PlaybackState.STATE_PLAYING || liveState.state in IN_BETWEEN_STATES) {
                stickySinceMs = Long.MIN_VALUE / 2
                mainHandler.removeCallbacks(sessionRecheck)
            } else {
                if (stickySinceMs < 0L) stickySinceMs = SystemClock.elapsedRealtime()
                mainHandler.removeCallbacks(sessionRecheck)
                mainHandler.postDelayed(sessionRecheck, SESSION_SWITCH_GRACE_MS)
            }

            val pending = pendingSeek
            if (pending != null) {
                val pos = currentExtrapolatedPositionMs(liveState)
                if (pos >= 0L && abs(pos - pending.targetMs) <= SEEK_CONFIRM_TOLERANCE_MS) {
                    pendingSeek = null
                    mainHandler.removeCallbacks(seekPollRunnable)
                    if (pending.resync) seekRefusedBy = null
                    reconcileClock(liveState, force = true, snap = true)
                }
                publishState()
                return
            }

            reconcileClock(liveState)
            maybeScheduleAutoResync(liveState.state)
            publishState()
        }

        override fun onQueueChanged(queue: MutableList<MediaSession.QueueItem>?) {
            publishState()
        }

        override fun onSessionDestroyed() {
            detachController()
            publishState()
            ensureActiveSessionListener()
        }
    }

    private val sessionsChangedListener =
        MediaSessionManager.OnActiveSessionsChangedListener { controllers ->
            updateActiveController(controllers)
        }

    override fun onCreate() {
        super.onCreate()
        instance = this
        mediaSessionManager = getSystemService(MEDIA_SESSION_SERVICE) as? MediaSessionManager
        ensureActiveSessionListener()
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        instance = this
        mediaSessionManager = getSystemService(MEDIA_SESSION_SERVICE) as? MediaSessionManager
        ensureActiveSessionListener()
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        listenerRegistered = false
        try {
            mediaSessionManager?.removeOnActiveSessionsChangedListener(sessionsChangedListener)
        } catch (_: Exception) {
        }
        try {
            requestRebind(ComponentName(this, javaClass))
        } catch (e: Exception) {
            Log.w(TAG, "requestRebind failed: ${e.message}")
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        instance = null
        listenerRegistered = false
        mainHandler.removeCallbacksAndMessages(null)
        artExecutor.shutdownNow()
        detachController()
        try {
            mediaSessionManager?.removeOnActiveSessionsChangedListener(sessionsChangedListener)
        } catch (_: Exception) {
        }
    }

    private fun detachController() {
        activeController?.unregisterCallback(sessionCallback)
        activeController = null
        currentToken = null
        pendingSeek = null
        endBufferingReport = null
        awaitingTrackReport = false
        cancelAutoResync()
        resyncOnNextReport = false
        lastReportAt = 0L
        lyricClock.reset(SystemClock.elapsedRealtime())
        mainHandler.removeCallbacks(seekPollRunnable)
        mainHandler.removeCallbacks(syncPollRunnable)
        lastArtKey = null
        cachedArt = null
        lastReportedTrackKey = null
        lastReportedTrackIdentity = null
        lastReportedState = null
        lastBroadcastPos = -1L
    }

    private fun ensureActiveSessionListener() {
        val manager = mediaSessionManager ?: return
        try {
            val component = ComponentName(this, javaClass)
            if (!listenerRegistered) {
                manager.addOnActiveSessionsChangedListener(sessionsChangedListener, component, mainHandler)
                listenerRegistered = true
            }
            updateActiveController(manager.getActiveSessions(component))
        } catch (e: SecurityException) {
            Log.e(TAG, "Notification access not granted", e)
        }
    }

    private fun refreshSessions() {
        val manager = mediaSessionManager ?: return
        try {
            updateActiveController(manager.getActiveSessions(ComponentName(this, javaClass)))
        } catch (e: SecurityException) {
            Log.w(TAG, "refreshSessions denied: ${e.message}")
        }
    }

    private fun ensureActiveController(): MediaController? {
        val manager = mediaSessionManager
        if (manager != null) {
            try {
                val component = ComponentName(this, javaClass)
                val sessions = manager.getActiveSessions(component)
                updateActiveController(sessions)
                return activeController
            } catch (e: SecurityException) {
                Log.w(TAG, "getActiveSessions denied in ensureActiveController: ${e.message}")
            }
        }
        activeController?.let { return it }
        ensureActiveSessionListener()
        return activeController
    }

    /**
     * Exact session selection from spicylyrics/mobile's bestSession():
     * keep current session while active or within the 2s stopped grace window,
     * else prefer playing local player -> any playing -> current -> any local -> any.
     */
    private fun bestSession(controllers: List<MediaController>?): MediaController? {
        if (controllers.isNullOrEmpty()) {
            Log.d(TAG, "Active sessions: none")
            return null
        }

        controllers.forEachIndexed { idx, c ->
            val st = c.playbackState?.state
            val act = c.playbackState?.actions ?: 0L
            val canSeek = (act and PlaybackState.ACTION_SEEK_TO) != 0L
            val type = c.playbackInfo?.playbackType
            val hasMeta = c.metadata != null
            Log.d(
                TAG,
                "Active session[$idx]: pkg=${c.packageName} state=$st type=$type canSeek=$canSeek actions=$act hasMeta=$hasMeta",
            )
        }

        val real = controllers.filter { it.packageName != "com.android.server.telecom" }
        val sessions = if (real.isNotEmpty()) real else controllers
        val now = SystemClock.elapsedRealtime()

        // Follow the exact fair session order (matches spicylyrics/mobile):
        // Never hijack a paused player (e.g. Spotify) just because Apple Music exists in the background.
        val current = sessions.firstOrNull { it.sessionToken == currentToken }
        val kept = current?.takeIf {
            val state = it.playbackState?.state
            val active = state == PlaybackState.STATE_PLAYING || state in IN_BETWEEN_STATES
            if (active) {
                stickySinceMs = Long.MIN_VALUE / 2
                true
            } else {
                if (stickySinceMs < 0L) stickySinceMs = now
                (now - stickySinceMs) < SESSION_SWITCH_GRACE_MS
            }
        }

        val chosen = kept
            ?: sessions.firstOrNull {
                it.playbackState?.state == PlaybackState.STATE_PLAYING &&
                    it.playbackInfo?.playbackType == MediaController.PlaybackInfo.PLAYBACK_TYPE_LOCAL
            }
            ?: sessions.firstOrNull { it.playbackState?.state == PlaybackState.STATE_PLAYING }
            ?: current
            ?: sessions.firstOrNull {
                it.playbackInfo?.playbackType == MediaController.PlaybackInfo.PLAYBACK_TYPE_LOCAL
            }
            ?: sessions.firstOrNull()

        Log.d(TAG, "Selected session -> ${chosen?.packageName} state=${chosen?.playbackState?.state}")
        return chosen
    }

    private fun updateActiveController(controllers: List<MediaController>?) {
        val selected = bestSession(controllers)
        if (selected == null) {
            detachController()
            publishState()
            return
        }

        if (selected.sessionToken != currentToken) {
            activeController?.unregisterCallback(sessionCallback)
            activeController = selected
            currentToken = selected.sessionToken
            stickySinceMs = Long.MIN_VALUE / 2
            pendingSeek = null
            mainHandler.removeCallbacks(seekPollRunnable)
            selected.registerCallback(sessionCallback, mainHandler)
            lastArtKey = null
            cachedArt = null
            endBufferingReport = null
            awaitingTrackReport = false
            lastReportAt = 0L
            lastReportedTrackKey = trackKeyOf(selected.metadata)
            lastReportedTrackIdentity = trackIdentityOf(selected.metadata)
            selected.playbackState?.let { reconcileClock(it, force = true, snap = true) }
            Log.d(TAG, "Attached session -> ${selected.packageName} state=${selected.playbackState?.state} actions=${selected.playbackState?.actions}")
        }

        publishState()
    }

    private fun currentExtrapolatedPositionMs(playbackState: PlaybackState?): Long {
        val rawPos = playbackState?.position ?: return -1L
        if (rawPos < 0L) return -1L
        var pos = rawPos
        val stateCode = playbackState.state
        val speed = playbackState.playbackSpeed
        if (stateCode == PlaybackState.STATE_PLAYING && speed != 0f && playbackState.lastPositionUpdateTime > 0L) {
            val delta = (SystemClock.elapsedRealtime() - playbackState.lastPositionUpdateTime).coerceAtLeast(0L)
            pos += (delta * speed).toLong()
        }
        return pos
    }

    private fun publishState() {
        val controller = activeController
        val metadata = controller?.metadata
        val playbackState = controller?.playbackState

        val title = metadata?.getString(MediaMetadata.METADATA_KEY_TITLE)
            ?: metadata?.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE)
            ?: MediaState.NO_MEDIA_TITLE
        val artist = metadata?.getString(MediaMetadata.METADATA_KEY_ARTIST)
            ?: metadata?.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST)
            ?: ""
        val album = metadata?.getString(MediaMetadata.METADATA_KEY_ALBUM) ?: ""
        val albumArtist = metadata?.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST)?.trim().orEmpty()
        val explicit = detectExplicitFlag(metadata, title, album)
        val duration = (metadata?.getLong(MediaMetadata.METADATA_KEY_DURATION) ?: 0L).coerceAtLeast(0L)

        val nowElapsed = SystemClock.elapsedRealtime()
        val stateCode = playbackState?.state ?: lastReportedState
        if (playbackState != null && pendingSeek == null) {
            reconcileClock(playbackState)
        }
        val rawClockPos = lyricClock.positionAt(nowElapsed)
        var pos = if (duration > 0L) rawClockPos.coerceIn(0L, duration) else rawClockPos.coerceAtLeast(0L)
        val speed = LyricClock.playingSpeed(lyricClock.isPlaying, playbackState?.playbackSpeed ?: 1f)
        val isAdvancing = lyricClock.isPlaying
        val isPlaying = isAdvancing || stateCode == PlaybackState.STATE_BUFFERING
        val sampleTimeMs = lyricClock.anchor.atMs

        lastReportedState = stateCode
        lastReportedSpeed = speed
        lastBroadcastTime = nowElapsed
        lastBroadcastPos = pos
        updateSyncPolling(stateCode)

        val artKey = "$title|$artist"
        val art = if (metadata == null) {
            null
        } else if (artKey == lastArtKey) {
            cachedArt
        } else {
            lastArtKey = artKey
            cachedArt = null
            val inlineArt = metadata.getBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART)
                ?: metadata.getBitmap(MediaMetadata.METADATA_KEY_ART)
                ?: metadata.getBitmap(MediaMetadata.METADATA_KEY_DISPLAY_ICON)
            if (inlineArt != null) {
                cachedArt = inlineArt
                inlineArt
            } else {
                val uri = metadata.getString(MediaMetadata.METADATA_KEY_ALBUM_ART_URI)
                    ?: metadata.getString(MediaMetadata.METADATA_KEY_ART_URI)
                    ?: metadata.getString(MediaMetadata.METADATA_KEY_DISPLAY_ICON_URI)
                if (!uri.isNullOrBlank()) {
                    artExecutor.execute {
                        val decoded = decodeArtworkUri(uri) ?: return@execute
                        mainHandler.post {
                            if (lastArtKey == artKey) {
                                cachedArt = decoded
                                _mediaState.value = _mediaState.value.copy(albumArt = decoded)
                            }
                        }
                    }
                }
                null
            }
        }

        val actions = playbackState?.actions ?: 0L
        val canSeek = (actions and PlaybackState.ACTION_SEEK_TO) != 0L
        val activeQueueId = playbackState?.activeQueueItemId ?: -1L
        val queueItems = runCatching {
            controller?.queue.orEmpty().take(30).map { item ->
                val d = item.description
                QueueTrack(
                    id = item.queueId,
                    title = d.title?.toString().orEmpty().ifBlank { "Unknown track" },
                    artist = d.subtitle?.toString().orEmpty(),
                    icon = d.iconBitmap,
                    isCurrent = item.queueId == activeQueueId,
                )
            }
        }.getOrDefault(emptyList())

        _mediaState.value = MediaState(
            title = title,
            artist = artist,
            album = album,
            albumArtist = albumArtist,
            explicit = explicit,
            positionMs = pos,
            positionUpdatedAtMs = sampleTimeMs,
            durationMs = duration,
            isPlaying = isPlaying,
            isAdvancing = isAdvancing,
            playbackRate = speed,
            albumArt = art,
            packageName = controller?.packageName ?: "",
            canSeek = canSeek,
            queue = queueItems,
        )
    }

    private fun detectExplicitFlag(metadata: MediaMetadata?, title: String, album: String): Boolean? {
        if (metadata != null) {
            val keys = metadata.keySet()
            for (key in listOf("android.media.metadata.EXPLICIT", "com.spotify.music.extra.IS_EXPLICIT", "is_explicit")) {
                if (key !in keys) continue
                val num = runCatching { metadata.getLong(key) }.getOrNull()
                if (num != null && (num == 0L || num == 1L)) return num == 1L
                val str = runCatching { metadata.getString(key) }.getOrNull()?.trim()?.lowercase()
                when (str) {
                    "true", "1", "explicit" -> return true
                    "false", "0", "clean" -> return false
                }
            }
        }
        val combined = "$title $album"
        return when {
            Regex("""[\(\[]\s*(?:explicit|e)\s*[\)\]]""", RegexOption.IGNORE_CASE).containsMatchIn(combined) -> true
            Regex("""[\(\[]\s*clean(?:\s+version)?\s*[\)\]]""", RegexOption.IGNORE_CASE).containsMatchIn(combined) -> false
            else -> null
        }
    }

    private fun decodeArtworkUri(uriString: String?): Bitmap? {
        if (uriString.isNullOrBlank()) return null
        return try {
            val uri = Uri.parse(uriString)
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, bounds)
            }
            var sampleSize = 1
            val maxDim = maxOf(bounds.outWidth, bounds.outHeight)
            while (maxDim / sampleSize > 512) sampleSize *= 2
            val opts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
            contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, opts)
            }
        } catch (e: Exception) {
            Log.w(TAG, "Artwork URI unavailable: ${e.message}")
            null
        }
    }

    private fun trackKeyOf(metadata: MediaMetadata?): String {
        val title = metadata?.getString(MediaMetadata.METADATA_KEY_TITLE)
            ?: metadata?.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE)
            ?: ""
        val artist = metadata?.getString(MediaMetadata.METADATA_KEY_ARTIST)
            ?: metadata?.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST)
            ?: ""
        return "$title|$artist"
    }

    private fun trackIdentityOf(metadata: MediaMetadata?): String {
        if (metadata == null) return ""
        val mediaId = metadata.description?.mediaId ?: metadata.getString(MediaMetadata.METADATA_KEY_MEDIA_ID) ?: ""
        val title = metadata.getString(MediaMetadata.METADATA_KEY_TITLE)
            ?: metadata.getString(MediaMetadata.METADATA_KEY_DISPLAY_TITLE)
            ?: ""
        val artist = metadata.getString(MediaMetadata.METADATA_KEY_ARTIST)
            ?: metadata.getString(MediaMetadata.METADATA_KEY_ALBUM_ARTIST)
            ?: ""
        val album = metadata.getString(MediaMetadata.METADATA_KEY_ALBUM) ?: ""
        val dur = metadata.getLong(MediaMetadata.METADATA_KEY_DURATION)
        return "$mediaId\u001f$title\u001f$artist\u001f$album\u001f$dur"
    }

    private enum class TransportKind { PLAY, PAUSE, NEXT, PREVIOUS }

    private fun sendAppleMusicNotificationAction(kind: TransportKind): Boolean {
        return try {
            val notifs = activeNotifications ?: return false
            val mediaNotif = notifs
                .filter { it.packageName == APPLE_MUSIC_PACKAGE }
                .firstOrNull {
                    it.notification.category == Notification.CATEGORY_TRANSPORT ||
                        it.notification.extras?.containsKey(Notification.EXTRA_MEDIA_SESSION) == true
                } ?: notifs.firstOrNull { it.packageName == APPLE_MUSIC_PACKAGE && !it.notification.actions.isNullOrEmpty() }
                ?: return false

            val actions = mediaNotif.notification.actions ?: return false
            val match = actions.firstOrNull { action ->
                val title = action.title?.toString()?.lowercase().orEmpty()
                when (kind) {
                    TransportKind.PLAY ->
                        title.contains("play") && !title.contains("pause") &&
                            !title.contains("autoplay") && !title.contains("replay")
                    TransportKind.PAUSE ->
                        title.contains("pause")
                    TransportKind.NEXT ->
                        (title.contains("next") || title.contains("forward")) &&
                            !title.contains("prev") && !title.contains("rewind")
                    TransportKind.PREVIOUS ->
                        title.contains("prev") || title.contains("rewind") || title.contains("back")
                }
            } ?: return false

            val intent = match.actionIntent ?: return false
            intent.send()
            Log.d(TAG, "Apple Music PendingIntent '${match.title}' sent for $kind")
            true
        } catch (e: Exception) {
            Log.w(TAG, "Apple Music PendingIntent($kind) failed: ${e.message}")
            false
        }
    }

    private fun scheduleControlSync() {
        mainHandler.postDelayed({ publishState() }, 180L)
        mainHandler.postDelayed({ publishState() }, 500L)
    }

    private fun performTogglePlayPause() {
        val active = ensureActiveController() ?: return
        val currentlyPlaying = active.playbackState?.state == PlaybackState.STATE_PLAYING
        if (active.packageName == APPLE_MUSIC_PACKAGE) {
            // Try the exact opposite button first; if stale state didn't match, press whichever
            // Play/Pause button Apple Music's notification actually exposes right now.
            val primary = if (currentlyPlaying) TransportKind.PAUSE else TransportKind.PLAY
            val alternate = if (currentlyPlaying) TransportKind.PLAY else TransportKind.PAUSE
            if (sendAppleMusicNotificationAction(primary) || sendAppleMusicNotificationAction(alternate)) {
                scheduleControlSync()
                return
            }
        }
        if (currentlyPlaying) performPause() else performPlay()
    }

    private fun performPlay() {
        val active = ensureActiveController() ?: return
        if (active.packageName == APPLE_MUSIC_PACKAGE && sendAppleMusicNotificationAction(TransportKind.PLAY)) {
            scheduleControlSync()
            return
        }
        Log.d(TAG, "transportControls.play() -> ${active.packageName}")
        try {
            active.transportControls.play()
        } catch (e: Exception) {
            Log.w(TAG, "play() failed: ${e.message}")
        }
        scheduleControlSync()
    }

    private fun performPause() {
        val active = ensureActiveController() ?: return
        if (active.packageName == APPLE_MUSIC_PACKAGE && sendAppleMusicNotificationAction(TransportKind.PAUSE)) {
            cancelAutoResync()
            scheduleControlSync()
            return
        }
        cancelAutoResync()
        Log.d(TAG, "transportControls.pause() -> ${active.packageName}")
        try {
            active.transportControls.pause()
        } catch (e: Exception) {
            Log.w(TAG, "pause() failed: ${e.message}")
        }
        scheduleControlSync()
    }

    private fun performNext() {
        val active = ensureActiveController() ?: return
        awaitingTrackReport = true
        updateSyncPolling(active.playbackState?.state ?: PlaybackState.STATE_PLAYING)
        if (active.packageName == APPLE_MUSIC_PACKAGE && sendAppleMusicNotificationAction(TransportKind.NEXT)) {
            scheduleControlSync()
            return
        }
        Log.d(TAG, "transportControls.skipToNext() -> ${active.packageName}")
        try {
            active.transportControls.skipToNext()
        } catch (e: Exception) {
            Log.w(TAG, "skipToNext() failed: ${e.message}")
        }
        scheduleControlSync()
    }

    private fun performPrevious() {
        val active = ensureActiveController() ?: return
        awaitingTrackReport = true
        updateSyncPolling(active.playbackState?.state ?: PlaybackState.STATE_PLAYING)
        if (active.packageName == APPLE_MUSIC_PACKAGE && sendAppleMusicNotificationAction(TransportKind.PREVIOUS)) {
            scheduleControlSync()
            return
        }
        Log.d(TAG, "transportControls.skipToPrevious() -> ${active.packageName}")
        try {
            active.transportControls.skipToPrevious()
        } catch (e: Exception) {
            Log.w(TAG, "skipToPrevious() failed: ${e.message}")
        }
        scheduleControlSync()
    }

    private fun performSeekTo(positionMs: Long, resync: Boolean = false) {
        val active = activeController ?: ensureActiveController() ?: return
        val actions = active.playbackState?.actions ?: 0L
        val canSeek = (actions and PlaybackState.ACTION_SEEK_TO) != 0L
        val duration = (active.metadata?.getLong(MediaMetadata.METADATA_KEY_DURATION) ?: 0L)
        val target = positionMs.coerceIn(0L, if (duration > 0L) duration else Long.MAX_VALUE)

        Log.d(TAG, "transportControls.seekTo($target) -> ${active.packageName} canSeek=$canSeek actions=$actions resync=$resync")
        if (!canSeek) {
            Log.w(TAG, "${active.packageName} does not expose ACTION_SEEK_TO; skipping seek")
            return
        }

        val now = SystemClock.elapsedRealtime()
        if (!resync) cancelAutoResync()
        lyricClock.seekTo(target, now)
        pendingSeek = PendingSeek(target, now, resync = resync)
        mainHandler.removeCallbacks(seekPollRunnable)
        mainHandler.postDelayed(seekPollRunnable, SEEK_POLL_INTERVAL_MS)

        try {
            active.transportControls.seekTo(target)
        } catch (e: Exception) {
            Log.w(TAG, "seekTo() failed: ${e.message}")
        }
    }

    private fun performSkipToQueueItem(id: Long) {
        val active = ensureActiveController() ?: return
        awaitingTrackReport = true
        updateSyncPolling(active.playbackState?.state ?: PlaybackState.STATE_PLAYING)
        Log.d(TAG, "transportControls.skipToQueueItem($id) -> ${active.packageName}")
        try {
            active.transportControls.skipToQueueItem(id)
        } catch (e: Exception) {
            Log.w(TAG, "skipToQueueItem() failed: ${e.message}")
        }
        scheduleControlSync()
    }
}
