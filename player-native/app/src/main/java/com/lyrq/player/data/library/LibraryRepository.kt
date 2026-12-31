package com.lyrq.player.data.library

import android.content.Context
import com.lyrq.player.core.Album
import com.lyrq.player.core.Artist
import com.lyrq.player.core.Track
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * Single repository backing Library UI, Now Playing heart toggle, play history, and offline downloads.
 */
class LibraryRepository(context: Context) {
    private val dao: LibraryDao = LibraryDatabase.get(context).dao()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val likedTracks: StateFlow<List<Track>> = dao.observeLiked()
        .map { list -> list.map { it.toTrack() } }
        .stateIn(scope, SharingStarted.Eagerly, emptyList())

    val likedKeys: StateFlow<Set<String>> = likedTracks
        .map { list -> list.mapTo(HashSet()) { it.stableKey } }
        .stateIn(scope, SharingStarted.Eagerly, emptySet())

    val playlists: StateFlow<List<PlaylistEntity>> = dao.observePlaylists()
        .stateIn(scope, SharingStarted.Eagerly, emptyList())

    val playlistTrackCounts: StateFlow<Map<Long, Int>> = dao.observeAllPlaylistTracks()
        .map { list -> list.groupingBy { it.playlistId }.eachCount() }
        .stateIn(scope, SharingStarted.Eagerly, emptyMap())

    val playlistCovers: StateFlow<Map<Long, String?>> = dao.observeAllPlaylistTracks()
        .map { list ->
            list.groupBy { it.playlistId }.mapValues { (_, items) ->
                items.firstOrNull { !it.artworkUrl.isNullOrBlank() }?.artworkUrl
            }
        }
        .stateIn(scope, SharingStarted.Eagerly, emptyMap())

    val savedAlbums: StateFlow<List<Album>> = dao.observeSavedAlbums()
        .map { list -> list.map { it.toAlbum() } }
        .stateIn(scope, SharingStarted.Eagerly, emptyList())

    val savedAlbumIds: StateFlow<Set<String>> = savedAlbums
        .map { list -> list.mapTo(HashSet()) { it.id } }
        .stateIn(scope, SharingStarted.Eagerly, emptySet())

    val savedArtists: StateFlow<List<Artist>> = dao.observeSavedArtists()
        .map { list -> list.map { it.toArtist() } }
        .stateIn(scope, SharingStarted.Eagerly, emptyList())

    val savedArtistIds: StateFlow<Set<String>> = savedArtists
        .map { list -> list.mapTo(HashSet()) { it.id } }
        .stateIn(scope, SharingStarted.Eagerly, emptySet())

    val history: StateFlow<List<Track>> = dao.observeHistory()
        .map { list -> list.map { it.toTrack() } }
        .stateIn(scope, SharingStarted.Eagerly, emptyList())

    val downloads: StateFlow<List<DownloadEntity>> = dao.observeDownloads()
        .stateIn(scope, SharingStarted.Eagerly, emptyList())

    val downloadedKeys: StateFlow<Set<String>> = downloads
        .map { list -> list.mapTo(HashSet()) { it.stableKey } }
        .stateIn(scope, SharingStarted.Eagerly, emptySet())

    fun observePlaylistTracks(playlistId: Long): Flow<List<Track>> =
        dao.observePlaylistTracks(playlistId).map { list -> list.map { it.toTrack() } }

    fun toggleLike(track: Track) {
        scope.launch {
            if (dao.isLiked(track.stableKey)) {
                dao.deleteLike(track.stableKey)
            } else {
                dao.insertLike(
                    LikedTrackEntity(
                        stableKey = track.stableKey,
                        id = track.id,
                        title = track.title,
                        artist = track.artist,
                        album = track.album,
                        albumId = track.albumId,
                        artistId = track.artistId,
                        durationMs = track.durationMs,
                        artworkUrl = track.artworkUrl,
                        explicit = track.explicit,
                        sourceId = track.sourceId,
                        likedAtMs = System.currentTimeMillis(),
                    ),
                )
            }
        }
    }

    suspend fun createPlaylist(name: String): Long {
        val clean = name.trim().ifBlank { "Untitled Playlist" }
        return dao.insertPlaylist(PlaylistEntity(name = clean, createdAtMs = System.currentTimeMillis()))
    }

    fun renamePlaylist(id: Long, newName: String) {
        val clean = newName.trim()
        if (clean.isEmpty()) return
        scope.launch { dao.renamePlaylist(id, clean) }
    }

    fun deletePlaylist(id: Long) {
        scope.launch {
            dao.clearPlaylistTracks(id)
            dao.deletePlaylist(id)
        }
    }

    fun addTrackToPlaylist(playlistId: Long, track: Track) {
        scope.launch {
            val nextPos = dao.maxPosition(playlistId) + 1
            dao.insertPlaylistTrack(
                PlaylistTrackEntity(
                    playlistId = playlistId,
                    stableKey = track.stableKey,
                    position = nextPos,
                    id = track.id,
                    title = track.title,
                    artist = track.artist,
                    album = track.album,
                    albumId = track.albumId,
                    artistId = track.artistId,
                    durationMs = track.durationMs,
                    artworkUrl = track.artworkUrl,
                    explicit = track.explicit,
                    sourceId = track.sourceId,
                    addedAtMs = System.currentTimeMillis(),
                ),
            )
        }
    }

    fun removeTrackFromPlaylist(playlistId: Long, stableKey: String) {
        scope.launch { dao.deletePlaylistTrack(playlistId, stableKey) }
    }

    fun movePlaylistTrack(playlistId: Long, fromIndex: Int, toIndex: Int) {
        scope.launch {
            val items = dao.getPlaylistTracksOnce(playlistId).toMutableList()
            if (fromIndex !in items.indices || toIndex !in items.indices || fromIndex == toIndex) return@launch
            val moved = items.removeAt(fromIndex)
            items.add(toIndex, moved)
            items.forEachIndexed { idx, e ->
                dao.updatePlaylistTrackPosition(playlistId, e.stableKey, idx)
            }
        }
    }

    fun toggleSaveAlbum(album: Album) {
        scope.launch {
            if (dao.isAlbumSaved(album.id)) {
                dao.deleteSavedAlbum(album.id)
            } else {
                dao.insertSavedAlbum(
                    SavedAlbumEntity(
                        id = album.id,
                        title = album.title,
                        artist = album.artist,
                        artistId = album.artistId,
                        year = album.year,
                        artworkUrl = album.artworkUrl,
                        sourceId = album.sourceId,
                        savedAtMs = System.currentTimeMillis(),
                    ),
                )
            }
        }
    }

    fun toggleSaveArtist(artist: Artist) {
        scope.launch {
            if (dao.isArtistSaved(artist.id)) {
                dao.deleteSavedArtist(artist.id)
            } else {
                dao.insertSavedArtist(
                    SavedArtistEntity(
                        id = artist.id,
                        name = artist.name,
                        artworkUrl = artist.artworkUrl,
                        subscribers = artist.subscribers,
                        sourceId = artist.sourceId,
                        savedAtMs = System.currentTimeMillis(),
                    ),
                )
            }
        }
    }

    fun recordPlay(track: Track) {
        scope.launch {
            dao.insertHistory(
                HistoryEntity(
                    stableKey = track.stableKey,
                    id = track.id,
                    title = track.title,
                    artist = track.artist,
                    album = track.album,
                    albumId = track.albumId,
                    artistId = track.artistId,
                    durationMs = track.durationMs,
                    artworkUrl = track.artworkUrl,
                    explicit = track.explicit,
                    sourceId = track.sourceId,
                    playedAtMs = System.currentTimeMillis(),
                ),
            )
        }
    }

    fun clearHistory() {
        scope.launch { dao.clearHistory() }
    }

    suspend fun getDownload(stableKey: String): DownloadEntity? = dao.getDownload(stableKey)

    suspend fun insertDownload(entity: DownloadEntity) = dao.insertDownload(entity)

    suspend fun deleteDownloadRecord(stableKey: String) = dao.deleteDownload(stableKey)

    suspend fun clearDownloadRecords() = dao.clearDownloads()
}
