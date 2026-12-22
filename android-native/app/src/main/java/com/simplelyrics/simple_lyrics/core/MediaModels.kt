package com.simplelyrics.simple_lyrics.core

import android.graphics.Bitmap

data class MediaState(
    val title: String = NO_MEDIA_TITLE,
    val artist: String = "",
    val album: String = "",
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val isPlaying: Boolean = false,
    val isAdvancing: Boolean = false,
    val playbackRate: Float = 1f,
    val albumArt: Bitmap? = null,
    val packageName: String = "",
    val canSeek: Boolean = true,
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
