package com.lyrq.player.data.library

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import com.lyrq.player.core.Album
import com.lyrq.player.core.Artist
import com.lyrq.player.core.Track
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "liked_tracks")
data class LikedTrackEntity(
    @PrimaryKey val stableKey: String,
    val id: String,
    val title: String,
    val artist: String,
    val album: String,
    val albumId: String?,
    val artistId: String?,
    val durationMs: Long,
    val artworkUrl: String?,
    val explicit: Boolean,
    val sourceId: String,
    val likedAtMs: Long,
) {
    fun toTrack(): Track = Track(
        id = id,
        title = title,
        artist = artist,
        album = album,
        albumId = albumId,
        artistId = artistId,
        durationMs = durationMs,
        artworkUrl = artworkUrl,
        explicit = explicit,
        sourceId = sourceId,
    )
}

@Entity(tableName = "playlists")
data class PlaylistEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val name: String,
    val createdAtMs: Long,
)

@Entity(
    tableName = "playlist_tracks",
    primaryKeys = ["playlistId", "stableKey"],
)
data class PlaylistTrackEntity(
    val playlistId: Long,
    val stableKey: String,
    val position: Int,
    val id: String,
    val title: String,
    val artist: String,
    val album: String,
    val albumId: String?,
    val artistId: String?,
    val durationMs: Long,
    val artworkUrl: String?,
    val explicit: Boolean,
    val sourceId: String,
    val addedAtMs: Long,
) {
    fun toTrack(): Track = Track(
        id = id,
        title = title,
        artist = artist,
        album = album,
        albumId = albumId,
        artistId = artistId,
        durationMs = durationMs,
        artworkUrl = artworkUrl,
        explicit = explicit,
        sourceId = sourceId,
    )
}

@Entity(tableName = "saved_albums")
data class SavedAlbumEntity(
    @PrimaryKey val id: String,
    val title: String,
    val artist: String,
    val artistId: String?,
    val year: String?,
    val artworkUrl: String?,
    val sourceId: String,
    val savedAtMs: Long,
) {
    fun toAlbum(): Album = Album(
        id = id,
        title = title,
        artist = artist,
        artistId = artistId,
        year = year,
        artworkUrl = artworkUrl,
        sourceId = sourceId,
    )
}

@Entity(tableName = "saved_artists")
data class SavedArtistEntity(
    @PrimaryKey val id: String,
    val name: String,
    val artworkUrl: String?,
    val subscribers: String?,
    val sourceId: String,
    val savedAtMs: Long,
) {
    fun toArtist(): Artist = Artist(
        id = id,
        name = name,
        artworkUrl = artworkUrl,
        subscribers = subscribers,
        sourceId = sourceId,
    )
}

@Entity(tableName = "play_history")
data class HistoryEntity(
    @PrimaryKey val stableKey: String,
    val id: String,
    val title: String,
    val artist: String,
    val album: String,
    val albumId: String?,
    val artistId: String?,
    val durationMs: Long,
    val artworkUrl: String?,
    val explicit: Boolean,
    val sourceId: String,
    val playedAtMs: Long,
) {
    fun toTrack(): Track = Track(
        id = id,
        title = title,
        artist = artist,
        album = album,
        albumId = albumId,
        artistId = artistId,
        durationMs = durationMs,
        artworkUrl = artworkUrl,
        explicit = explicit,
        sourceId = sourceId,
    )
}

@Entity(tableName = "downloads")
data class DownloadEntity(
    @PrimaryKey val stableKey: String,
    val id: String,
    val title: String,
    val artist: String,
    val album: String,
    val albumId: String?,
    val artistId: String?,
    val durationMs: Long,
    val artworkUrl: String?,
    val explicit: Boolean,
    val sourceId: String,
    val localPath: String,
    val mimeType: String,
    val qualityBadge: String,
    val sizeBytes: Long,
    val downloadedAtMs: Long,
) {
    fun toTrack(): Track = Track(
        id = id,
        title = title,
        artist = artist,
        album = album,
        albumId = albumId,
        artistId = artistId,
        durationMs = durationMs,
        artworkUrl = artworkUrl,
        explicit = explicit,
        sourceId = sourceId,
    )
}

@Dao
interface LibraryDao {
    // Likes
    @Query("SELECT * FROM liked_tracks ORDER BY likedAtMs DESC")
    fun observeLiked(): Flow<List<LikedTrackEntity>>

    @Query("SELECT EXISTS(SELECT 1 FROM liked_tracks WHERE stableKey = :key)")
    suspend fun isLiked(key: String): Boolean

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertLike(entity: LikedTrackEntity)

    @Query("DELETE FROM liked_tracks WHERE stableKey = :key")
    suspend fun deleteLike(key: String)

    // Playlists
    @Query("SELECT * FROM playlists ORDER BY createdAtMs DESC")
    fun observePlaylists(): Flow<List<PlaylistEntity>>

    @Insert
    suspend fun insertPlaylist(entity: PlaylistEntity): Long

    @Query("UPDATE playlists SET name = :name WHERE id = :id")
    suspend fun renamePlaylist(id: Long, name: String)

    @Query("DELETE FROM playlists WHERE id = :id")
    suspend fun deletePlaylist(id: Long)

    @Query("SELECT * FROM playlist_tracks WHERE playlistId = :playlistId ORDER BY position ASC")
    fun observePlaylistTracks(playlistId: Long): Flow<List<PlaylistTrackEntity>>

    @Query("SELECT * FROM playlist_tracks ORDER BY playlistId ASC, position ASC")
    fun observeAllPlaylistTracks(): Flow<List<PlaylistTrackEntity>>

    @Query("SELECT COALESCE(MAX(position), -1) FROM playlist_tracks WHERE playlistId = :playlistId")
    suspend fun maxPosition(playlistId: Long): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPlaylistTrack(entity: PlaylistTrackEntity)

    @Query("DELETE FROM playlist_tracks WHERE playlistId = :playlistId AND stableKey = :key")
    suspend fun deletePlaylistTrack(playlistId: Long, key: String)

    @Query("DELETE FROM playlist_tracks WHERE playlistId = :playlistId")
    suspend fun clearPlaylistTracks(playlistId: Long)

    @Query("UPDATE playlist_tracks SET position = :position WHERE playlistId = :playlistId AND stableKey = :key")
    suspend fun updatePlaylistTrackPosition(playlistId: Long, key: String, position: Int)

    @Query("SELECT * FROM playlist_tracks WHERE playlistId = :playlistId ORDER BY position ASC")
    suspend fun getPlaylistTracksOnce(playlistId: Long): List<PlaylistTrackEntity>

    // Saved Albums
    @Query("SELECT * FROM saved_albums ORDER BY savedAtMs DESC")
    fun observeSavedAlbums(): Flow<List<SavedAlbumEntity>>

    @Query("SELECT EXISTS(SELECT 1 FROM saved_albums WHERE id = :id)")
    suspend fun isAlbumSaved(id: String): Boolean

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSavedAlbum(entity: SavedAlbumEntity)

    @Query("DELETE FROM saved_albums WHERE id = :id")
    suspend fun deleteSavedAlbum(id: String)

    // Saved Artists
    @Query("SELECT * FROM saved_artists ORDER BY savedAtMs DESC")
    fun observeSavedArtists(): Flow<List<SavedArtistEntity>>

    @Query("SELECT EXISTS(SELECT 1 FROM saved_artists WHERE id = :id)")
    suspend fun isArtistSaved(id: String): Boolean

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSavedArtist(entity: SavedArtistEntity)

    @Query("DELETE FROM saved_artists WHERE id = :id")
    suspend fun deleteSavedArtist(id: String)

    // History
    @Query("SELECT * FROM play_history ORDER BY playedAtMs DESC LIMIT 200")
    fun observeHistory(): Flow<List<HistoryEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertHistory(entity: HistoryEntity)

    @Query("DELETE FROM play_history")
    suspend fun clearHistory()

    // Downloads
    @Query("SELECT * FROM downloads ORDER BY downloadedAtMs DESC")
    fun observeDownloads(): Flow<List<DownloadEntity>>

    @Query("SELECT * FROM downloads WHERE stableKey = :key LIMIT 1")
    suspend fun getDownload(key: String): DownloadEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertDownload(entity: DownloadEntity)

    @Query("DELETE FROM downloads WHERE stableKey = :key")
    suspend fun deleteDownload(key: String)

    @Query("DELETE FROM downloads")
    suspend fun clearDownloads()
}

@Database(
    entities = [
        LikedTrackEntity::class,
        PlaylistEntity::class,
        PlaylistTrackEntity::class,
        SavedAlbumEntity::class,
        SavedArtistEntity::class,
        HistoryEntity::class,
        DownloadEntity::class,
    ],
    version = 1,
    exportSchema = false,
)
abstract class LibraryDatabase : RoomDatabase() {
    abstract fun dao(): LibraryDao

    companion object {
        @Volatile
        private var instance: LibraryDatabase? = null

        fun get(context: Context): LibraryDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(
                context.applicationContext,
                LibraryDatabase::class.java,
                "lyrq_player_library.db",
            ).build().also { instance = it }
        }
    }
}
