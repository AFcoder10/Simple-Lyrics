package com.lyrq.player.data.sources

import com.lyrq.player.core.Album
import com.lyrq.player.core.Artist
import com.lyrq.player.core.HomeShelf
import com.lyrq.player.core.Playlist
import com.lyrq.player.core.SearchFilter
import com.lyrq.player.core.SearchResult
import com.lyrq.player.core.StreamInfo
import com.lyrq.player.core.Track

/**
 * Minimal unified interface for catalog and streaming sources (InnerTube, BitChord addons, local).
 */
interface MusicSource {
    val sourceId: String
    val displayName: String

    suspend fun search(query: String, filter: SearchFilter = SearchFilter.ALL): SearchResult
    suspend fun resolveStream(track: Track): StreamInfo?

    suspend fun getHomeShelves(): List<HomeShelf> = emptyList()
    suspend fun getAlbum(albumId: String): Album? = null
    suspend fun getArtist(artistId: String): Artist? = null
    suspend fun getPlaylist(playlistId: String): Playlist? = null
    suspend fun getRadio(trackId: String): List<Track> = emptyList()
}
