package com.lyrq.player.playback

import android.content.Context
import android.content.SharedPreferences
import com.lyrq.player.core.Track
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import kotlin.random.Random

enum class RepeatMode {
    OFF,
    ALL,
    ONE,
    ;

    fun next(): RepeatMode = when (this) {
        OFF -> ALL
        ALL -> ONE
        ONE -> OFF
    }
}

sealed interface PreviousAction {
    data object RestartCurrent : PreviousAction
    data class GoTo(val index: Int) : PreviousAction
    data object None : PreviousAction
}

data class QueueState(
    val items: List<Track> = emptyList(),
    val originalItems: List<Track> = emptyList(),
    val currentIndex: Int = -1,
    val shuffleEnabled: Boolean = false,
    val repeatMode: RepeatMode = RepeatMode.OFF,
    val autoRadioEnabled: Boolean = true,
    val lastPositionMs: Long = 0L,
) {
    val currentTrack: Track?
        get() = items.getOrNull(currentIndex)

    val isEmpty: Boolean
        get() = items.isEmpty()

    val isNearEnd: Boolean
        get() = items.isNotEmpty() && currentIndex >= items.lastIndex - 1
}

interface QueuePersistence {
    fun save(state: QueueState)
    fun load(): QueueState?
}

class SharedPrefsQueuePersistence(context: Context) : QueuePersistence {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    override fun save(state: QueueState) {
        prefs.edit().putString(KEY_STATE, QueueJsonCodec.encode(state)).apply()
    }

    override fun load(): QueueState? {
        val raw = prefs.getString(KEY_STATE, null) ?: return null
        return QueueJsonCodec.decode(raw)
    }

    companion object {
        private const val PREFS_NAME = "lyrq_player_queue"
        private const val KEY_STATE = "queue_state_json"
    }
}

object QueueJsonCodec {
    fun encode(state: QueueState): String = JSONObject()
        .put("items", encodeTracks(state.items))
        .put("originalItems", encodeTracks(state.originalItems))
        .put("currentIndex", state.currentIndex)
        .put("shuffleEnabled", state.shuffleEnabled)
        .put("repeatMode", state.repeatMode.name)
        .put("autoRadioEnabled", state.autoRadioEnabled)
        .put("lastPositionMs", state.lastPositionMs.coerceAtLeast(0L))
        .toString()

    fun decode(jsonText: String): QueueState? = runCatching {
        val root = JSONObject(jsonText)
        val items = decodeTracks(root.optJSONArray("items"))
        val original = decodeTracks(root.optJSONArray("originalItems")).ifEmpty { items }
        val rawIdx = root.optInt("currentIndex", if (items.isEmpty()) -1 else 0)
        val idx = if (items.isEmpty()) -1 else rawIdx.coerceIn(0, items.lastIndex)
        val repeat = runCatching {
            RepeatMode.valueOf(root.optString("repeatMode", RepeatMode.OFF.name))
        }.getOrDefault(RepeatMode.OFF)
        QueueState(
            items = items,
            originalItems = original,
            currentIndex = idx,
            shuffleEnabled = root.optBoolean("shuffleEnabled", false),
            repeatMode = repeat,
            autoRadioEnabled = root.optBoolean("autoRadioEnabled", true),
            lastPositionMs = root.optLong("lastPositionMs", 0L).coerceAtLeast(0L),
        )
    }.getOrNull()

    private fun encodeTracks(tracks: List<Track>): JSONArray = JSONArray().apply {
        tracks.forEach { t ->
            put(
                JSONObject()
                    .put("id", t.id)
                    .put("title", t.title)
                    .put("artist", t.artist)
                    .put("album", t.album)
                    .put("albumId", t.albumId ?: JSONObject.NULL)
                    .put("artistId", t.artistId ?: JSONObject.NULL)
                    .put("durationMs", t.durationMs)
                    .put("artworkUrl", t.artworkUrl ?: JSONObject.NULL)
                    .put("explicit", t.explicit)
                    .put("sourceId", t.sourceId)
                    .put("streamUrl", t.streamUrl ?: JSONObject.NULL),
            )
        }
    }

    private fun decodeTracks(arr: JSONArray?): List<Track> {
        if (arr == null) return emptyList()
        return buildList {
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val id = o.optString("id").takeIf { it.isNotBlank() } ?: continue
                add(
                    Track(
                        id = id,
                        title = o.optString("title"),
                        artist = o.optString("artist"),
                        album = o.optString("album"),
                        albumId = o.optNullableString("albumId"),
                        artistId = o.optNullableString("artistId"),
                        durationMs = o.optLong("durationMs", 0L),
                        artworkUrl = o.optNullableString("artworkUrl"),
                        explicit = o.optBoolean("explicit", false),
                        sourceId = o.optString("sourceId", Track.INNERTUBE_SOURCE_ID),
                        streamUrl = o.optNullableString("streamUrl"),
                    ),
                )
            }
        }
    }

    private fun JSONObject.optNullableString(key: String): String? {
        if (isNull(key)) return null
        return optString(key).takeIf { it.isNotBlank() }
    }
}

/**
 * Pure queue state machine (order, shuffle preserving original order, repeat, smart previous,
 * auto-radio deduplication, and lightweight JSON persistence).
 */
class QueueManager(
    private val persistence: QueuePersistence? = null,
    private val random: Random = Random.Default,
) {
    private val _state = MutableStateFlow(QueueState())
    val state: StateFlow<QueueState> = _state.asStateFlow()

    private val lock = Any()

    fun restore(): QueueState = synchronized(lock) {
        val loaded = persistence?.load() ?: return@synchronized _state.value
        _state.value = loaded
        loaded
    }

    fun findTrack(stableKey: String): Track? =
        _state.value.items.firstOrNull { it.stableKey == stableKey }

    fun playTracks(tracks: List<Track>, startIndex: Int = 0): QueueState = updateAndSave { s ->
        if (tracks.isEmpty()) return@updateAndSave QueueState(
            shuffleEnabled = s.shuffleEnabled,
            repeatMode = s.repeatMode,
            autoRadioEnabled = s.autoRadioEnabled,
        )
        val clamped = startIndex.coerceIn(0, tracks.lastIndex)
        val effectiveItems = if (s.shuffleEnabled && tracks.size > 1) {
            val current = tracks[clamped]
            val rest = tracks.toMutableList().apply { removeAt(clamped) }.shuffled(random)
            listOf(current) + rest
        } else {
            tracks.toList()
        }
        val effectiveIndex = if (s.shuffleEnabled) 0 else clamped
        s.copy(
            items = effectiveItems,
            originalItems = tracks.toList(),
            currentIndex = effectiveIndex,
            lastPositionMs = 0L,
        )
    }

    fun playNext(track: Track): QueueState = updateAndSave { s ->
        if (s.items.isEmpty()) {
            return@updateAndSave s.copy(
                items = listOf(track),
                originalItems = listOf(track),
                currentIndex = 0,
                lastPositionMs = 0L,
            )
        }
        val insertAt = (s.currentIndex + 1).coerceIn(0, s.items.size)
        val nextItems = s.items.toMutableList().apply { add(insertAt, track) }
        val nextOriginal = s.originalItems.toMutableList().apply {
            val origCur = s.currentTrack?.let { cur -> indexOfFirst { it.stableKey == cur.stableKey } } ?: -1
            val origInsert = if (origCur >= 0) (origCur + 1).coerceIn(0, size) else size
            add(origInsert, track)
        }
        s.copy(items = nextItems, originalItems = nextOriginal)
    }

    fun addToQueue(track: Track): QueueState = updateAndSave { s ->
        if (s.items.isEmpty()) {
            return@updateAndSave s.copy(
                items = listOf(track),
                originalItems = listOf(track),
                currentIndex = 0,
                lastPositionMs = 0L,
            )
        }
        s.copy(
            items = s.items + track,
            originalItems = s.originalItems + track,
        )
    }

    fun move(fromIndex: Int, toIndex: Int): QueueState = updateAndSave { s ->
        if (fromIndex !in s.items.indices || toIndex !in s.items.indices || fromIndex == toIndex) {
            return@updateAndSave s
        }
        val list = s.items.toMutableList()
        val moved = list.removeAt(fromIndex)
        list.add(toIndex, moved)
        val newCurrent = when {
            s.currentIndex == fromIndex -> toIndex
            fromIndex < s.currentIndex && toIndex >= s.currentIndex -> s.currentIndex - 1
            fromIndex > s.currentIndex && toIndex <= s.currentIndex -> s.currentIndex + 1
            else -> s.currentIndex
        }
        s.copy(
            items = list,
            originalItems = if (s.shuffleEnabled) s.originalItems else list,
            currentIndex = newCurrent,
        )
    }

    fun remove(index: Int): QueueState = updateAndSave { s ->
        if (index !in s.items.indices) return@updateAndSave s
        val removed = s.items[index]
        val list = s.items.toMutableList().apply { removeAt(index) }
        val orig = s.originalItems.toMutableList().apply {
            val origIdx = indexOfFirst { it.stableKey == removed.stableKey }
            if (origIdx >= 0) removeAt(origIdx)
        }
        val newCurrent = when {
            list.isEmpty() -> -1
            index < s.currentIndex -> s.currentIndex - 1
            index == s.currentIndex -> s.currentIndex.coerceAtMost(list.lastIndex)
            else -> s.currentIndex
        }
        val newPos = if (index == s.currentIndex) 0L else s.lastPositionMs
        s.copy(
            items = list,
            originalItems = orig,
            currentIndex = newCurrent,
            lastPositionMs = newPos,
        )
    }

    fun clear(): QueueState = updateAndSave { s ->
        s.copy(
            items = emptyList(),
            originalItems = emptyList(),
            currentIndex = -1,
            lastPositionMs = 0L,
        )
    }

    fun toggleShuffle(): QueueState = updateAndSave { s ->
        val enabling = !s.shuffleEnabled
        if (s.items.size <= 1) {
            return@updateAndSave s.copy(shuffleEnabled = enabling)
        }
        val current = s.currentTrack
        if (enabling) {
            val rest = if (current != null) {
                s.items.toMutableList().apply { removeAt(s.currentIndex) }.shuffled(random)
            } else {
                s.items.shuffled(random)
            }
            val shuffled = if (current != null) listOf(current) + rest else rest
            s.copy(
                items = shuffled,
                originalItems = s.originalItems.ifEmpty { s.items },
                currentIndex = if (current != null) 0 else s.currentIndex,
                shuffleEnabled = true,
            )
        } else {
            val restored = s.originalItems.ifEmpty { s.items }
            val restoredIdx = if (current != null) {
                restored.indexOfFirst { it.stableKey == current.stableKey }.takeIf { it >= 0 } ?: 0
            } else {
                -1
            }
            s.copy(
                items = restored,
                currentIndex = restoredIdx,
                shuffleEnabled = false,
            )
        }
    }

    fun cycleRepeatMode(): QueueState = updateAndSave { s ->
        s.copy(repeatMode = s.repeatMode.next())
    }

    fun setRepeatMode(mode: RepeatMode): QueueState = updateAndSave { s ->
        s.copy(repeatMode = mode)
    }

    fun setAutoRadioEnabled(enabled: Boolean): QueueState = updateAndSave { s ->
        s.copy(autoRadioEnabled = enabled)
    }

    fun nextIndex(auto: Boolean = false): Int? {
        val s = _state.value
        if (s.items.isEmpty()) return null
        if (auto && s.repeatMode == RepeatMode.ONE) return s.currentIndex.coerceIn(0, s.items.lastIndex)
        return when {
            s.currentIndex < s.items.lastIndex -> s.currentIndex + 1
            s.repeatMode == RepeatMode.ALL -> 0
            else -> null
        }
    }

    fun previousAction(positionMs: Long): PreviousAction {
        val s = _state.value
        if (s.items.isEmpty()) return PreviousAction.None
        if (positionMs > RESTART_THRESHOLD_MS) return PreviousAction.RestartCurrent
        return when {
            s.currentIndex > 0 -> PreviousAction.GoTo(s.currentIndex - 1)
            s.repeatMode == RepeatMode.ALL -> PreviousAction.GoTo(s.items.lastIndex)
            else -> PreviousAction.RestartCurrent
        }
    }

    fun onTrackChanged(index: Int, positionMs: Long = 0L): QueueState = updateAndSave { s ->
        if (s.items.isEmpty() || index !in s.items.indices) return@updateAndSave s
        s.copy(currentIndex = index, lastPositionMs = positionMs.coerceAtLeast(0L))
    }

    fun updatePosition(positionMs: Long, persist: Boolean = true) = synchronized(lock) {
        val next = _state.value.copy(lastPositionMs = positionMs.coerceAtLeast(0L))
        _state.value = next
        if (persist) persistence?.save(next)
    }

    /** Appends radio continuation tracks, returning only the newly added items. */
    fun appendRadioTracks(candidates: List<Track>): List<Track> = synchronized(lock) {
        val s = _state.value
        val existingKeys = s.items.mapTo(HashSet()) { it.stableKey }
        val fresh = candidates.filter { it.id.isNotBlank() && existingKeys.add(it.stableKey) }
        if (fresh.isEmpty()) return@synchronized emptyList()
        val next = s.copy(
            items = s.items + fresh,
            originalItems = s.originalItems + fresh,
        )
        _state.value = next
        persistence?.save(next)
        fresh
    }

    private inline fun updateAndSave(transform: (QueueState) -> QueueState): QueueState =
        synchronized(lock) {
            val next = transform(_state.value)
            _state.value = next
            persistence?.save(next)
            next
        }

    companion object {
        const val RESTART_THRESHOLD_MS = 3_000L
    }
}
