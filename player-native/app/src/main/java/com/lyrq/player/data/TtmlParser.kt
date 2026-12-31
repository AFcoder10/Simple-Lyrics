package com.lyrq.player.data

import android.util.Log
import com.lyrq.player.core.LyricsData
import com.lyrq.player.core.LyricsLine
import com.lyrq.player.core.LyricsLineAlignment
import com.lyrq.player.core.LyricsTimingType
import com.lyrq.player.core.LyricsWord
import com.lyrq.player.data.providers.TtmlConverters

/**
 * Parses Apple Music TTML (word-timed, line-timed, or static) into [LyricsData].
 */
object TtmlParser {
    private const val TAG = "TtmlParser"

    private val paragraphRegex = Regex("""<p\s+([^>]*?)>(.*?)</p>""", RegexOption.DOT_MATCHES_ALL)
    private val untimedParagraphRegex = Regex("""<p>(.*?)</p>""", RegexOption.DOT_MATCHES_ALL)
    private val beginRegex = Regex("""begin="([^"]+)"""")
    private val endRegex = Regex("""end="([^"]+)"""")
    private val timingRegex = Regex("""itunes:timing="(\w+)"""")
    private val timedSpanDetector = Regex("""<span\b(?=[^>]*\bbegin="[^"]+")(?=[^>]*\bend="[^"]+")""", RegexOption.IGNORE_CASE)
    private val tagRegex = Regex("""<[^>]+>""")
    private val agentRegex = Regex("""ttm:agent="([^"]+)"""")
    private val songwriterRegex = Regex("""<songwriter>(.*?)</songwriter>""", RegexOption.DOT_MATCHES_ALL)
    private val backgroundRoleRegex = Regex("""<span\b[^>]*ttm:role="x-bg"[^>]*>""", RegexOption.DOT_MATCHES_ALL)
    private val translitBlockRegex = Regex("""<transliteration\b[^>]*>(.*?)</transliteration>""", RegexOption.DOT_MATCHES_ALL)
    private val translitEntryRegex = Regex("""<text\b[^>]*for="([^"]+)"[^>]*>(.*?)</text>""", RegexOption.DOT_MATCHES_ALL)
    private val timedSpanRegex = Regex(
        """<span\b(?=[^>]*begin="[^"]+")(?=[^>]*end="[^"]+")([^>]*)>(.*?)</span>(\s*)""",
        RegexOption.DOT_MATCHES_ALL,
    )

    fun parse(ttml: String): LyricsData {
        return try {
            val timingType = detectTimingType(ttml)
            val lines = mutableListOf<LyricsLine>()
            val translitMap = parseTransliteration(ttml)

            if (timingType == LyricsTimingType.NONE) {
                for (match in untimedParagraphRegex.findAll(ttml)) {
                    val fullTag = match.groupValues[0]
                    val text = extractText(match.groupValues[1]).trim()
                    if (text.isEmpty() || TtmlConverters.isCreditOrMetaLine(text)) continue
                    val key = extractAttribute(fullTag, "itunes:key")
                    val transliterated = key?.let { translitMap[it] }
                    lines.add(
                        LyricsLine(
                            text = text,
                            startTime = 0.0,
                            endTime = 0.0,
                            transliteratedText = transliterated?.let { extractText(it).trim() },
                        ),
                    )
                }
            } else {
                for (match in paragraphRegex.findAll(ttml)) {
                    val attrs = match.groupValues[1]
                    val innerHtml = match.groupValues[2]

                    val beginStr = beginRegex.find(attrs)?.groupValues?.get(1) ?: continue
                    val endStr = endRegex.find(attrs)?.groupValues?.get(1) ?: continue
                    val begin = parseTime(beginStr)
                    val end = parseTime(endStr)
                    val alignment = parseAlignment(attrs)
                    val key = extractAttribute(attrs, "itunes:key")
                    val transliterated = key?.let { translitMap[it] }

                    val split = splitBackgroundHtml(innerHtml)
                    val isParagraphBg =
                        attrs.contains("""itunes:songPart="BackgroundVocals"""") ||
                            attrs.contains("""itunes:songPart="Background"""") ||
                            attrs.contains("x-bg") ||
                            attrs.contains("""ttm:role="x-bg"""")

                    addLine(
                        lines = lines,
                        html = if (isParagraphBg) innerHtml else split.foregroundHtml,
                        begin = begin,
                        end = end,
                        timingType = timingType,
                        isBackground = isParagraphBg,
                        alignment = alignment,
                        transliteratedHtml = transliterated,
                        translitMap = translitMap,
                    )

                    if (!isParagraphBg) {
                        for (bgHtml in split.backgroundBlocks) {
                            addLine(
                                lines = lines,
                                html = bgHtml,
                                begin = begin,
                                end = end,
                                timingType = timingType,
                                isBackground = true,
                                alignment = alignment,
                                transliteratedHtml = null,
                                translitMap = translitMap,
                            )
                        }
                    }
                }
            }

            if (lines.isEmpty()) return LyricsData.Empty

            val hasRealTiming = timingType != LyricsTimingType.NONE &&
                lines.any { it.endTime > 0.0 || it.startTime > 0.0 }
            val resolvedTiming = if (hasRealTiming) timingType else LyricsTimingType.NONE

            val songwriters = songwriterRegex.findAll(ttml)
                .map { extractText(it.groupValues[1]).trim() }
                .filter { it.isNotEmpty() }
                .toList()

            LyricsData(
                lines = lines,
                timingType = resolvedTiming,
                songwriters = songwriters,
            )
        } catch (e: Exception) {
            Log.w(TAG, "parse error: ${e.message}")
            LyricsData.Empty
        }
    }

    private fun detectTimingType(ttml: String): LyricsTimingType {
        val value = timingRegex.find(ttml)?.groupValues?.get(1)?.lowercase()
        return when (value) {
            "word" -> LyricsTimingType.WORD
            "line" -> LyricsTimingType.LINE
            "none" -> LyricsTimingType.NONE
            else -> if (timedSpanDetector.containsMatchIn(ttml)) {
                LyricsTimingType.WORD
            } else {
                LyricsTimingType.LINE
            }
        }
    }

    private fun parseAlignment(attrs: String): LyricsLineAlignment {
        val agent = agentRegex.find(attrs)?.groupValues?.get(1)
        return if (agent == "v2") LyricsLineAlignment.RIGHT else LyricsLineAlignment.LEFT
    }

    private fun addLine(
        lines: MutableList<LyricsLine>,
        html: String,
        begin: Double,
        end: Double,
        timingType: LyricsTimingType,
        isBackground: Boolean,
        alignment: LyricsLineAlignment,
        transliteratedHtml: String?,
        translitMap: Map<String, String>,
    ) {
        val parsedWords = parseWords(html, translitMap)
        val translitWords = transliteratedHtml?.let { parseWords(it, translitMap) }
        val words = if (isBackground) {
            parsedWords.map { w ->
                w.copy(text = w.text.replace("(", "").replace(")", ""))
            }
        } else {
            parsedWords
        }

        var text = if (words.isNotEmpty()) {
            words.joinToString(" ") { it.text }
        } else {
            extractText(html).trim()
        }

        if (isBackground || (text.startsWith("(") && text.endsWith(")"))) {
            text = text.replace("(", "").replace(")", "").trim()
        }
        if (text.isEmpty() || (!isBackground && TtmlConverters.isCreditOrMetaLine(text))) return

        var trueBegin = begin
        var trueEnd = end
        if (timingType == LyricsTimingType.WORD && words.isNotEmpty()) {
            trueBegin = words.minOf { it.startTime }
            trueEnd = words.maxOf { it.endTime }
        }

        lines.add(
            LyricsLine(
                text = text,
                startTime = trueBegin,
                endTime = trueEnd,
                words = if (timingType == LyricsTimingType.WORD) words else emptyList(),
                isBackground = isBackground,
                alignment = alignment,
                transliteratedText = transliteratedHtml?.let { extractText(it).trim() },
                transliteratedWords = translitWords,
            ),
        )
    }

    private fun extractAttribute(attrs: String, name: String): String? =
        Regex("""${Regex.escape(name)}="([^"]+)"""").find(attrs)?.groupValues?.get(1)

    private fun parseTransliteration(ttml: String): Map<String, String> {
        val inner = translitBlockRegex.find(ttml)?.groupValues?.get(1) ?: return emptyMap()
        val map = mutableMapOf<String, String>()
        for (match in translitEntryRegex.findAll(inner)) {
            val key = match.groupValues[1]
            val rawHtml = match.groupValues[2]
            if (rawHtml.isNotBlank()) map[key] = rawHtml
        }
        return map
    }

    private data class SplitHtml(
        val foregroundHtml: String,
        val backgroundBlocks: List<String>,
    )

    private fun splitBackgroundHtml(html: String): SplitHtml {
        val blocks = mutableListOf<String>()
        val foreground = StringBuilder()
        var cursor = 0

        while (cursor < html.length) {
            val match = backgroundRoleRegex.find(html, cursor)
            if (match == null) {
                foreground.append(html, cursor, html.length)
                break
            }
            val start = match.range.first
            val openingEnd = match.range.last + 1
            foreground.append(html, cursor, start)

            val end = findClosingSpanEnd(html, openingEnd)
            if (end <= openingEnd) {
                foreground.append(html, start, html.length)
                break
            }
            // Unwrap outer x-bg wrapper when it holds inner timed word spans; otherwise a timed
            // wrapper's begin/end pairs with the first inner </span> and stretches word #1 across the whole line.
            val bgInner = html.substring(openingEnd, end - 7)
            blocks.add(
                if (bgInner.contains("<span", ignoreCase = true)) bgInner else html.substring(start, end),
            )
            cursor = end
        }

        return SplitHtml(foreground.toString(), blocks)
    }

    private fun findClosingSpanEnd(html: String, offset: Int): Int {
        var depth = 1
        var cursor = offset
        while (cursor < html.length) {
            val nextOpen = html.indexOf("<span", cursor)
            val nextClose = html.indexOf("</span>", cursor)
            if (nextClose == -1) return -1
            if (nextOpen != -1 && nextOpen < nextClose) {
                depth++
                cursor = nextOpen + 5
            } else {
                depth--
                cursor = nextClose + 7
                if (depth == 0) return cursor
            }
        }
        return -1
    }

    private fun parseWords(innerHtml: String, translitMap: Map<String, String>): List<LyricsWord> {
        val words = mutableListOf<LyricsWord>()
        for (match in timedSpanRegex.findAll(innerHtml)) {
            val attrs = match.groupValues[1]
            val rawText = match.groupValues[2]
            val trailingSpace = match.groupValues[3]

            val beginStr = beginRegex.find(attrs)?.groupValues?.get(1) ?: continue
            val endStr = endRegex.find(attrs)?.groupValues?.get(1) ?: continue
            val begin = parseTime(beginStr)
            val end = parseTime(endStr)

            val key = extractAttribute(attrs, "itunes:key")
                ?: extractAttribute(attrs, "xml:id")
                ?: extractAttribute(attrs, "id")
            val translit = key?.let { translitMap[it] }
            val rawDecoded = extractText(rawText)
            val hadLeadingSpace = rawDecoded.firstOrNull()?.isWhitespace() == true
            val hadTrailingSpace = rawDecoded.lastOrNull()?.isWhitespace() == true
            val core = rawDecoded.trim()
            if (core.isEmpty()) continue

            if (hadLeadingSpace && words.isNotEmpty() && !words.last().text.endsWith(" ")) {
                val prev = words.removeAt(words.lastIndex)
                words.add(prev.copy(text = prev.text + " "))
            }

            val spaceAfter = if (trailingSpace.isNotEmpty() || hadTrailingSpace) " " else ""
            val text = core + spaceAfter
            val translitCore = translit?.let { extractText(it).trim() }
            words.add(
                LyricsWord(
                    text = text,
                    startTime = begin,
                    endTime = end,
                    transliteratedText = translitCore?.takeIf { it.isNotEmpty() }?.let { it + spaceAfter },
                ),
            )
        }
        return words
    }

    private fun parseTime(timeStr: String): Double {
        val s = timeStr.trim()
        if (s.contains(':')) {
            val parts = s.removeSuffix("s").split(':')
            return when (parts.size) {
                2 -> (parts[0].toDoubleOrNull() ?: 0.0) * 60.0 + (parts[1].toDoubleOrNull() ?: 0.0)
                3 -> (parts[0].toDoubleOrNull() ?: 0.0) * 3600.0 +
                    (parts[1].toDoubleOrNull() ?: 0.0) * 60.0 +
                    (parts[2].toDoubleOrNull() ?: 0.0)
                else -> 0.0
            }
        }
        return when {
            s.endsWith("ms") -> (s.removeSuffix("ms").toDoubleOrNull() ?: 0.0) / 1000.0
            s.endsWith("s") -> s.removeSuffix("s").toDoubleOrNull() ?: 0.0
            s.endsWith("m") -> (s.removeSuffix("m").toDoubleOrNull() ?: 0.0) * 60.0
            s.endsWith("h") -> (s.removeSuffix("h").toDoubleOrNull() ?: 0.0) * 3600.0
            else -> s.toDoubleOrNull() ?: 0.0
        }
    }

    private fun extractText(html: String): String =
        html.replace(tagRegex, "")
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace("&quot;", "\"")
            .replace("&apos;", "'")
            .replace("&#x27;", "'")
            .replace("\\u0027", "'")
}
