package com.lyrq.player.core

import android.graphics.Bitmap

data class QueueTrack(
    val id: Long,
    val title: String,
    val artist: String,
    val icon: Bitmap? = null,
    val isCurrent: Boolean = false,
)

data class MediaState(
    val title: String = NO_MEDIA_TITLE,
    val artist: String = "",
    val album: String = "",
    val albumArtist: String = "",
    val explicit: Boolean? = null,
    val positionMs: Long = 0L,
    val positionUpdatedAtMs: Long = 0L,
    val durationMs: Long = 0L,
    val isPlaying: Boolean = false,
    val isAdvancing: Boolean = false,
    val playbackRate: Float = 1f,
    val albumArt: Bitmap? = null,
    val packageName: String = "",
    val canSeek: Boolean = true,
    val queue: List<QueueTrack> = emptyList(),
) {
    val isEmpty: Boolean
        get() = title.isBlank() || title == NO_MEDIA_TITLE

    val trackKey: String
        get() = "$title|$artist"

    companion object {
        const val NO_MEDIA_TITLE = "No media playing"
        val Empty = MediaState()
    }
}
