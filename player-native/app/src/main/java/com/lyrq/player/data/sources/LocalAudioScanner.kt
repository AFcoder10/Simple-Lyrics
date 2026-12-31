package com.lyrq.player.data.sources

import android.content.ContentUris
import android.content.Context
import android.provider.MediaStore
import com.lyrq.player.core.Track
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Optional MediaStore scanner for device-local audio files (MP3/FLAC/M4A/Opus/OGG/WAV).
 * Played directly via content:// URIs inside PlayerService's DefaultDataSource.
 */
object LocalAudioScanner {
    const val LOCAL_SOURCE_ID = "local"

    suspend fun scan(context: Context): List<Track> = withContext(Dispatchers.IO) {
        val out = mutableListOf<Track>()
        val projection = arrayOf(
            MediaStore.Audio.Media._ID,
            MediaStore.Audio.Media.TITLE,
            MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM,
            MediaStore.Audio.Media.DURATION,
            MediaStore.Audio.Media.ALBUM_ID,
        )
        val selection = "${MediaStore.Audio.Media.IS_MUSIC} != 0"
        val sort = "${MediaStore.Audio.Media.TITLE} ASC"
        runCatching {
            context.contentResolver.query(
                MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                projection,
                selection,
                null,
                sort,
            )?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media._ID)
                val titleCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.TITLE)
                val artistCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ARTIST)
                val albumCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM)
                val durCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.DURATION)
                val albIdCol = cursor.getColumnIndexOrThrow(MediaStore.Audio.Media.ALBUM_ID)

                while (cursor.moveToNext()) {
                    val id = cursor.getLong(idCol)
                    val title = cursor.getString(titleCol)?.takeIf { it.isNotBlank() } ?: continue
                    val rawArtist = cursor.getString(artistCol).orEmpty()
                    val artist = if (rawArtist == "<unknown>") "Local Artist" else rawArtist
                    val album = cursor.getString(albumCol).orEmpty()
                    val dur = cursor.getLong(durCol).coerceAtLeast(0L)
                    val albumId = cursor.getLong(albIdCol)
                    val contentUri = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id)
                    val artUri = ContentUris.withAppendedId(
                        android.net.Uri.parse("content://media/external/audio/albumart"),
                        albumId,
                    )
                    out.add(
                        Track(
                            id = id.toString(),
                            title = title,
                            artist = artist,
                            album = album,
                            durationMs = dur,
                            artworkUrl = artUri.toString(),
                            sourceId = LOCAL_SOURCE_ID,
                            streamUrl = contentUri.toString(),
                        ),
                    )
                }
            }
        }
        out
    }
}
