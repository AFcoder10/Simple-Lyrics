package com.lyrq.player.core

import android.content.Context
import com.lyrq.player.data.SettingsStore
import com.lyrq.player.data.sources.AddonClient
import com.lyrq.player.data.sources.AddonStore
import com.lyrq.player.data.sources.InnerTubeClient
import com.lyrq.player.data.sources.SourceResolver
import com.lyrq.player.playback.QueueManager
import com.lyrq.player.playback.SharedPrefsQueuePersistence
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.ConcurrentHashMap

/**
 * Single lightweight process-wide dependency holder (zero DI framework bloat).
 */
object AppContainer {
    @Volatile
    private var initialized = false

    val innerTube: InnerTubeClient = InnerTubeClient()

    val sourceResolver: SourceResolver = SourceResolver(
        addonSourcesProvider = {
            AddonStore.addons.value.filter { it.enabled }.map { AddonClient(it) }
        },
        fallbackSource = innerTube,
    )

    lateinit var queueManager: QueueManager
        private set

    private val streamCache = ConcurrentHashMap<String, StreamInfo>()

    private val _activeStream = MutableStateFlow<StreamInfo?>(null)
    val activeStream: StateFlow<StreamInfo?> = _activeStream.asStateFlow()

    fun init(context: Context) {
        if (initialized) return
        synchronized(this) {
            if (initialized) return
            val appCtx = context.applicationContext
            AddonStore.init(appCtx)
            SettingsStore.init(appCtx)
            queueManager = QueueManager(SharedPrefsQueuePersistence(appCtx)).apply {
                restore()
            }
            initialized = true
        }
    }

    suspend fun resolveStreamCached(track: Track, forceRefresh: Boolean = false): StreamInfo? {
        if (!forceRefresh) {
            streamCache[track.stableKey]?.takeIf { !it.isExpired }?.let { return it }
        } else {
            streamCache.remove(track.stableKey)
        }
        val resolved = sourceResolver.resolveStream(track) ?: return null
        streamCache[track.stableKey] = resolved
        return resolved
    }

    fun getCachedStream(stableKey: String): StreamInfo? = streamCache[stableKey]

    fun evictCachedStream(stableKey: String) {
        streamCache.remove(stableKey)
    }

    fun setActiveStreamFor(stableKey: String?) {
        _activeStream.value = stableKey?.let { streamCache[it] }
    }
}
