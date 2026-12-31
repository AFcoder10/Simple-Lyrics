package com.lyrq.player.core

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
    val wordGroups: List<List<LyricsWord>> = groupLyricsWords(words)
    val transliteratedWordGroups: List<List<LyricsWord>> = groupLyricsWords(transliteratedWords.orEmpty())

    val hasWordTiming: Boolean
        get() = words.isNotEmpty()

    fun isActiveAt(seconds: Double): Boolean = seconds >= startTime && seconds < endTime
}

/**
 * Groups consecutive syllable spans (no trailing whitespace) into indivisible word units
 * once at parse time so scrolling onto new lines never allocates lists during flings.
 */
fun groupLyricsWords(words: List<LyricsWord>): List<List<LyricsWord>> {
    if (words.isEmpty()) return emptyList()
    val groups = mutableListOf<List<LyricsWord>>()
    var current = mutableListOf<LyricsWord>()
    for (w in words) {
        current.add(w)
        if (w.text.lastOrNull()?.isWhitespace() == true) {
            groups.add(current)
            current = mutableListOf()
        }
    }
    if (current.isNotEmpty()) groups.add(current)
    return groups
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
    val canvasUrl: String? = null,
    val canvasType: String? = null,
)
