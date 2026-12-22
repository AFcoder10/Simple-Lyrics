package com.simplelyrics.simple_lyrics.core

enum class LyricsTimingType {
    WORD,
    LINE,
    NONE,
}

enum class LyricsLineAlignment {
    LEFT,
    RIGHT,
}

data class LyricsWord(
    val text: String,
    val startTime: Double,
    val endTime: Double,
    val transliteratedText: String? = null,
) {
    fun isActiveAt(seconds: Double): Boolean = seconds >= startTime && seconds < endTime
    fun isPastAt(seconds: Double): Boolean = seconds >= endTime
}

data class LyricsLine(
    val text: String,
    val startTime: Double,
    val endTime: Double,
    val words: List<LyricsWord> = emptyList(),
    val isBackground: Boolean = false,
    val alignment: LyricsLineAlignment = LyricsLineAlignment.LEFT,
    val transliteratedText: String? = null,
    val transliteratedWords: List<LyricsWord>? = null,
) {
    val hasWordTiming: Boolean
        get() = words.isNotEmpty()

    fun isActiveAt(seconds: Double): Boolean = seconds >= startTime && seconds < endTime
}

data class LyricsData(
    val lines: List<LyricsLine> = emptyList(),
    val timingType: LyricsTimingType = LyricsTimingType.LINE,
    val isEmpty: Boolean = false,
    val songwriters: List<String> = emptyList(),
    val sourceProvider: String? = null,
) {
    fun activeLineIndices(seconds: Double): List<Int> {
        if (lines.isEmpty()) return emptyList()
        return lines.indices.filter { lines[it].isActiveAt(seconds) }
    }

    companion object {
        val Empty = LyricsData(lines = emptyList(), isEmpty = true)
    }
}

data class ArtworkResult(
    val largeBytes: ByteArray? = null,
    val smallBytes: ByteArray? = null,
    val tallMasterUrl: String? = null,
    val squareMasterUrl: String? = null,
)
