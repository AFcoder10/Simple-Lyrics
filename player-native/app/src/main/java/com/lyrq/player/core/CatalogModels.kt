package com.lyrq.player.core

enum class SearchFilter {
    ALL,
    SONGS,
    ALBUMS,
    ARTISTS,
    PLAYLISTS,
}

data class Track(
    val id: String,
    val title: String,
    val artist: String,
    val album: String = "",
    val albumId: String? = null,
    val artistId: String? = null,
    val durationMs: Long = 0L,
    val artworkUrl: String? = null,
    val explicit: Boolean = false,
    val sourceId: String = INNERTUBE_SOURCE_ID,
    val streamUrl: String? = null,
) {
    val stableKey: String get() = "$sourceId:$id"

    companion object {
        const val INNERTUBE_SOURCE_ID = "innertube"
    }
}

data class Album(
    val id: String,
    val title: String,
    val artist: String,
    val artistId: String? = null,
    val year: String? = null,
    val artworkUrl: String? = null,
    val trackCount: Int = 0,
    val tracks: List<Track> = emptyList(),
    val sourceId: String = Track.INNERTUBE_SOURCE_ID,
)

data class Artist(
    val id: String,
    val name: String,
    val artworkUrl: String? = null,
    val subscribers: String? = null,
    val topSongs: List<Track> = emptyList(),
    val albums: List<Album> = emptyList(),
    val singles: List<Album> = emptyList(),
    val sourceId: String = Track.INNERTUBE_SOURCE_ID,
)

data class Playlist(
    val id: String,
    val title: String,
    val author: String = "",
    val artworkUrl: String? = null,
    val trackCount: Int = 0,
    val tracks: List<Track> = emptyList(),
    val sourceId: String = Track.INNERTUBE_SOURCE_ID,
)

sealed interface ShelfItem {
    data class TrackItem(val track: Track) : ShelfItem
    data class AlbumItem(val album: Album) : ShelfItem
    data class ArtistItem(val artist: Artist) : ShelfItem
    data class PlaylistItem(val playlist: Playlist) : ShelfItem
}

data class HomeShelf(
    val title: String,
    val items: List<ShelfItem>,
)

data class SearchResult(
    val tracks: List<Track> = emptyList(),
    val albums: List<Album> = emptyList(),
    val artists: List<Artist> = emptyList(),
    val playlists: List<Playlist> = emptyList(),
) {
    val isEmpty: Boolean
        get() = tracks.isEmpty() && albums.isEmpty() && artists.isEmpty() && playlists.isEmpty()
}

data class StreamInfo(
    val url: String,
    val mimeType: String = "audio/mpeg",
    val bitrateKbps: Int = 0,
    val sampleRateHz: Int = 0,
    val bitDepth: Int = 0,
    val isLossless: Boolean = false,
    val sourceId: String = Track.INNERTUBE_SOURCE_ID,
    val sourceName: String = "YouTube Music",
    val headers: Map<String, String> = emptyMap(),
    val expiresAtMs: Long = 0L,
) {
    val isExpired: Boolean
        get() = expiresAtMs > 0L && System.currentTimeMillis() >= expiresAtMs - 60_000L

    val qualityBadge: String
        get() = when {
            isLossless && bitDepth >= 24 && sampleRateHz > 48_000 ->
                "Hi-Res $bitDepth/${formatSampleRate(sampleRateHz)}"
            isLossless && sampleRateHz > 0 ->
                "FLAC ${if (bitDepth > 0) "$bitDepth/" else ""}${formatSampleRate(sampleRateHz)}"
            isLossless -> "Lossless"
            mimeType.contains("opus", ignoreCase = true) || mimeType.contains("webm", ignoreCase = true) ->
                if (bitrateKbps > 0) "Opus $bitrateKbps" else "Opus"
            mimeType.contains("flac", ignoreCase = true) -> "FLAC"
            mimeType.contains("mp4", ignoreCase = true) || mimeType.contains("aac", ignoreCase = true) ->
                if (bitrateKbps > 0) "AAC $bitrateKbps" else "AAC"
            bitrateKbps > 0 -> "${bitrateKbps} kbps"
            else -> "Audio"
        }

    private fun formatSampleRate(hz: Int): String = when {
        hz % 1000 == 0 -> "${hz / 1000}"
        else -> "%.1f".format(hz / 1000.0)
    }
}

data class AddonManifest(
    val id: String,
    val name: String,
    val version: String = "1.0.0",
    val baseUrl: String,
    val description: String = "",
    val searchPath: String = "/search",
    val streamPath: String = "/stream",
    val supportsSearch: Boolean = true,
    val supportsStream: Boolean = true,
    val supportsAuth: Boolean = false,
    val enabled: Boolean = true,
    val priority: Int = 0,
)
