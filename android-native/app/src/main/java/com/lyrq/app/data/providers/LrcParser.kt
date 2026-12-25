package com.lyrq.app.data.providers

import com.lyrq.app.core.LyricsData
import com.lyrq.app.core.LyricsLine
import com.lyrq.app.core.LyricsTimingType

/**
 * Dedicated LRC parser supporting:
 * - Multiple timestamps per line (e.g. [00:12.00][01:45.00]Chorus)
 * - [offset:±ms] header tags
 * - Skipping metadata/credit headers (ti/ar/al/by + CJK/EN credit lines)
 * - Direct output to LyricsData (no TTML round-trip needed)
 */
object LrcParser {
    private val timeTagRegex = Regex("""\[(\d{1,3}):(\d{2})(?:[.:](\d{1,3}))?]""")
    private val offsetTagRegex = Regex("""^\[offset:([+-]?\d+)]""", RegexOption.IGNORE_CASE)
    private val metaTagRegex = Regex("""^\[(?:ti|ar|al|by|au|length|re|ve|language|hash|id|kuwo|ml|ver):""", RegexOption.IGNORE_CASE)
    private val anyTagRegex = Regex("""\[[^\]]*]""")

    fun parse(
        lrc: String,
        title: String? = null,
        artist: String? = null,
        sourceProvider: String? = null,
    ): LyricsData {
        var offsetMs = 0L
        val entries = mutableListOf<Pair<Double, String>>()

        for (raw in lrc.lineSequence()) {
            val line = raw.trim()
            if (line.isEmpty()) continue
            offsetTagRegex.find(line)?.let {
                offsetMs = it.groupValues[1].toLongOrNull() ?: 0L
                continue
            }
            if (metaTagRegex.containsMatchIn(line)) continue

            val matches = timeTagRegex.findAll(line).toList()
            if (matches.isEmpty()) continue

            val text = line.replace(anyTagRegex, "").trim()
            if (text.isEmpty()) continue

            for (m in matches) {
                val min = m.groupValues[1].toLongOrNull() ?: continue
                val sec = m.groupValues[2].toLongOrNull() ?: continue
                val fracRaw = m.groupValues[3]
                val ms = when (fracRaw.length) {
                    0 -> 0L
                    1 -> (fracRaw.toLongOrNull() ?: 0L) * 100L
                    2 -> (fracRaw.toLongOrNull() ?: 0L) * 10L
                    else -> fracRaw.take(3).toLongOrNull() ?: 0L
                }
                val startMs = ((min * 60L + sec) * 1000L + ms + offsetMs).coerceAtLeast(0L)
                if (TtmlConverters.isCreditOrMetaLine(text, startMs, title, artist)) continue
                entries.add((startMs / 1000.0) to text)
            }
        }

        if (entries.isEmpty()) return LyricsData.Empty

        val sorted = entries.sortedBy { it.first }
        val lines = sorted.mapIndexed { idx, (start, text) ->
            val end = if (idx + 1 < sorted.size) {
                maxOf(start + 0.35, sorted[idx + 1].first)
            } else {
                start + 4.0
            }
            LyricsLine(
                text = text,
                startTime = start,
                endTime = end,
            )
        }

        return LyricsData(
            lines = lines,
            timingType = LyricsTimingType.LINE,
            sourceProvider = sourceProvider,
        )
    }
}
