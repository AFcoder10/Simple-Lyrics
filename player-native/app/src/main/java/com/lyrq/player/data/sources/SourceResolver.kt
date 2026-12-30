package com.lyrq.player.data.sources

import com.lyrq.player.core.HomeShelf
import com.lyrq.player.core.SearchFilter
import com.lyrq.player.core.SearchResult
import com.lyrq.player.core.StreamInfo
import com.lyrq.player.core.Track

/**
 * Resolves catalog queries and audio streams using BitChord priority rules:
 * enabled user addons (by priority) first, then built-in InnerTube fallback.
 */
class SourceResolver(
    private val addonSourcesProvider: () -> List<MusicSource>,
    private val fallbackSource: MusicSource,
) {
    suspend fun search(query: String, filter: SearchFilter = SearchFilter.ALL): SearchResult {
        val base = runCatching { fallbackSource.search(query, filter) }.getOrDefault(SearchResult())
        if (!base.isEmpty) return base
        // If fallback returned empty (e.g. offline/blocked), ask enabled addons
        val addonTracks = addonSourcesProvider().flatMap { src ->
            runCatching { src.search(query, filter).tracks }.getOrDefault(emptyList())
        }
        return SearchResult(tracks = addonTracks)
    }

    suspend fun getHomeShelves(): List<HomeShelf> =
        runCatching { fallbackSource.getHomeShelves() }.getOrDefault(emptyList())

    suspend fun getRadio(trackId: String): List<Track> =
        runCatching { fallbackSource.getRadio(trackId) }.getOrDefault(emptyList())

    suspend fun resolveStream(track: Track): StreamInfo? {
        val addons = addonSourcesProvider()
        // Direct hit if the track itself came from one of the configured addons
        addons.firstOrNull { it.sourceId == track.sourceId }?.let { owner ->
            runCatching { owner.resolveStream(track) }.getOrNull()?.let { return it }
        }
        // Try enabled addons in priority order for higher-quality lossless/FLAC matches
        for (addon in addons) {
            if (addon.sourceId == track.sourceId) continue
            val stream = runCatching { addon.resolveStream(track) }.getOrNull()
            if (stream != null) return stream
        }
        // Seamless fallback to built-in YouTube Music (InnerTube)
        return runCatching { fallbackSource.resolveStream(track) }.getOrNull()
    }
}
