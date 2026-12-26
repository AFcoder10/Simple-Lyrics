package com.lyrq.app.data.providers

import java.io.ByteArrayInputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.nio.charset.Charset
import java.util.Base64
import java.util.Locale
import java.util.zip.InflaterInputStream
import kotlin.math.abs

data class LyricsProviderMeta(
    val id: String,
    val displayName: String,
    val formats: String,
)

object LyricsProviderCatalog {
    val all: List<LyricsProviderMeta> = listOf(
        LyricsProviderMeta("lrc_red", "lrc.red", "Word / Line TTML · Translit"),
        LyricsProviderMeta("lrcmux", "LRCMux", "Word / Line JSON (Deezer, KuGou)"),
        LyricsProviderMeta("bareminimum", "Bareminimum", "Word / Line Apple TTML"),
        LyricsProviderMeta("amll_ttml_db", "AMLL TTML DB", "Word TTML · Credits"),
        LyricsProviderMeta("unison", "Unison", "Word TTML · LRC · Plain"),
        LyricsProviderMeta("rmm_revival", "RMM Revival", "Word / Line TTML"),
        LyricsProviderMeta("netease", "NetEase", "Word YRC · Line LRC · Translit"),
        LyricsProviderMeta("kugou", "KuGou", "Word KRC · Line LRC"),
        LyricsProviderMeta("qq_music", "QQ Music", "Word QRC · Line LRC"),
        LyricsProviderMeta("kuwo", "Kuwo", "Word LRCX · Line LRC"),
        LyricsProviderMeta("lrclib", "LRCLIB", "Word / Line YAML · LRC"),
    )

    private val byId = all.associateBy { it.id }

    fun metaOf(id: String): LyricsProviderMeta? = byId[id]
}

data class ProviderLookupRequest(
    val title: String,
    val artist: String,
    val album: String? = null,
    val durationSec: Int = 0,
)

object ProviderHttp {
    const val DEFAULT_UA = "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36"
    private const val CONNECT_TIMEOUT_MS = 6_000
    private const val READ_TIMEOUT_MS = 9_000

    fun encode(value: String): String = URLEncoder.encode(value, "UTF-8")

    fun getText(url: String, headers: Map<String, String> = emptyMap()): String? =
        getBytes(url, headers)?.toString(Charsets.UTF_8)

    fun getBytes(url: String, headers: Map<String, String> = emptyMap()): ByteArray? {
        var conn: HttpURLConnection? = null
        return try {
            conn = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                setRequestProperty("User-Agent", DEFAULT_UA)
                setRequestProperty("Accept", "*/*")
                headers.forEach { (k, v) -> setRequestProperty(k, v) }
            }
            if (conn.responseCode !in 200..299) return null
            conn.inputStream.use { it.readBytes() }
        } catch (_: Exception) {
            null
        } finally {
            conn?.disconnect()
        }
    }

    fun postJson(
        url: String,
        body: String,
        headers: Map<String, String> = emptyMap(),
    ): String? {
        var conn: HttpURLConnection? = null
        return try {
            val payload = body.toByteArray(Charsets.UTF_8)
            conn = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = CONNECT_TIMEOUT_MS
                readTimeout = READ_TIMEOUT_MS
                doOutput = true
                setRequestProperty("User-Agent", DEFAULT_UA)
                setRequestProperty("Content-Type", "application/json")
                setRequestProperty("Accept", "application/json")
                headers.forEach { (k, v) -> setRequestProperty(k, v) }
                setFixedLengthStreamingMode(payload.size)
            }
            conn.outputStream.use { it.write(payload) }
            if (conn.responseCode !in 200..299) return null
            conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } catch (_: Exception) {
            null
        } finally {
            conn?.disconnect()
        }
    }
}

object ProviderMatch {
    private val parenRegex = Regex("""\([^)]*\)|\[[^]]*]""")
    private val nonAlnumRegex = Regex("""[^a-z0-9\u3040-\u30ff\u4e00-\u9fff\uac00-\ud7af]+""")

    fun normalize(value: String?): String =
        (value ?: "")
            .lowercase(Locale.ROOT)
            .replace(parenRegex, " ")
            .replace(nonAlnumRegex, " ")
            .trim()

    fun sameTitle(candidate: String?, wanted: String): Boolean {
        val c = normalize(candidate)
        val w = normalize(wanted)
        if (c.isEmpty() || w.isEmpty()) return false
        return c == w || c.contains(w) || w.contains(c)
    }

    fun sameArtist(candidate: String?, wanted: String): Boolean {
        val c = normalize(candidate)
        val w = normalize(wanted)
        if (c.isEmpty() || w.isEmpty()) return false
        return c == w || c.contains(w) || w.contains(c)
    }

    fun durationMatches(candidateSec: Int, wantedSec: Int, toleranceSec: Int = 8): Boolean {
        if (wantedSec <= 0 || candidateSec <= 0) return true
        return abs(candidateSec - wantedSec) <= toleranceSec
    }
}

/**
 * Converts LRC / plain / KRC / YRC / LRCX / lrc.red TTML into standard Apple-style TTML
 * so the existing TtmlParser + LyricsView render every provider with zero extra renderers.
 */
object TtmlConverters {
    private val lrcTimeTagRegex = Regex("""\[(\d{1,3}):(\d{2})(?:[.:](\d{1,3}))?]""")
    private val lrcOffsetRegex = Regex("""^\[\s*offset\s*:\s*([+-]?\d+)\s*]""", RegexOption.IGNORE_CASE)
    private val lrcMetaTagRegex = Regex("""^\[(?:ti|ar|al|by|au|length|re|ve|language|hash|id|kuwo|ml|ver|tool)\s*:""", RegexOption.IGNORE_CASE)
    private val lrcTagRegex = Regex("""\[[^\]]*]|<\d{1,3}:\d{2}(?:[.:]\d{1,3})?>""")
    private val renamedAttrRegex = Regex("""(?<=\s)lrc:(?=[A-Za-z]+=)""")

    private val krcKey = byteArrayOf(
        0x40, 0x47, 0x61, 0x77, 0x5e, 0x32, 0x74, 0x47,
        0x51, 0x36, 0x31, 0x2d, 0xce.toByte(), 0xd2.toByte(), 0x6e, 0x69,
    )
    private val krcLineRegex = Regex("""^\[(\d+),(\d+)](.*)$""")
    private val krcWordRegex = Regex("""<(\d+),(\d+)(?:,\d+)?>([^<]*)""")

    private val yrcWordRegex = Regex("""\((\d+),(\d+),[^)]*\)([^()]*)""")
    private val kuwoKey = "yeelion".toByteArray(Charsets.US_ASCII)
    private val kuwoTokenRegex = Regex("""<(-?\d+),(-?\d+)>([^<]*)""")
    private val kuwoClockRegex = Regex("""^\[(\d+):(\d+)(?:\.(\d+))?]""")
    private val creditLineRegex = Regex(
        """^\s*(?:作词|作曲|编曲|制作人|混音|母带|录音|监制|出品|发行|词版权|曲版权|版权|词|曲|lyrics\s*by|composed\s*by|produced\s*by|written\s*by|arranged\s*by|mixed\s*by|mastered\s*by|writers?|lyricist|composer|producer|arranger|sample)\s*[:：]""",
        RegexOption.IGNORE_CASE,
    )
    private val sectionHeaderRegex = Regex(
        """^\s*[\[\(（【]\s*(?:intro|outro|verse|chorus|pre[- ]?chorus|post[- ]?chorus|hook|bridge|refrain|interlude|break|drop|instrumental|solo|skit|spoken)(?:\s*(?:\d+|[:：\-]\s*[^\]\)）】]+))?\s*[\]\)）】]\s*$""",
        RegexOption.IGNORE_CASE,
    )
    private val speakerCueRegex = Regex("""^\s*[^:：]{1,40}[:：]\s*$""")
    private val rightsNoticeRegex = Regex("""^[^:：]{0,20}版权[^:：]{0,8}[:：]""")

    /** Returns true for metadata/credit/section-header lines injected into provider lyrics. */
    fun isCreditOrMetaLine(
        text: String,
        startMs: Long = Long.MAX_VALUE,
        title: String? = null,
        artist: String? = null,
    ): Boolean {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return true
        if (creditLineRegex.containsMatchIn(trimmed) ||
            rightsNoticeRegex.containsMatchIn(trimmed) ||
            sectionHeaderRegex.matches(trimmed) ||
            speakerCueRegex.matches(trimmed)
        ) return true
        if (startMs <= 2_500L && trimmed.contains(" - ")) {
            val nt = ProviderMatch.normalize(title)
            val na = ProviderMatch.normalize(artist)
            val lineNorm = ProviderMatch.normalize(trimmed)
            val lineRawNorm = trimmed.lowercase(Locale.ROOT).replace(Regex("""[^a-z0-9\u3040-\u30ff\u4e00-\u9fff\uac00-\ud7af]+"""), " ").trim()
            if (nt.isNotEmpty() && na.isNotEmpty() && lineNorm.contains(nt) && lineNorm.contains(na)) {
                return true
            }
            // Catch provider intro banners where artist/title alias differs (e.g. "Father Stretch My Hands Pt. 1 - Ye (侃爷)" or "YOASOBI - アイドル (Idol)").
            if (startMs <= 1_000L &&
                ((nt.length >= 4 && lineRawNorm.contains(nt)) || (na.length >= 3 && lineRawNorm.contains(na)))
            ) {
                return true
            }
            if (nt.isEmpty() && na.isEmpty() && startMs == 0L) {
                return true
            }
        }
        return false
    }

    /** Formats a single timed TTML span, enforcing end >= start+10ms and trailing space outside `</span>`. */
    fun formatSpan(startMs: Long, endMs: Long, rawText: String): String? {
        if (rawText.isEmpty()) return null
        val normalized = rawText.replace('（', '(').replace('）', ')')
        val hasTrailingSpace = normalized.lastOrNull()?.isWhitespace() == true
        val core = normalized.trimEnd()
        if (core.isEmpty()) return null
        val safeStart = startMs.coerceAtLeast(0L)
        val safeEnd = maxOf(endMs.coerceAtLeast(0L), safeStart + 10L)
        val suffix = if (hasTrailingSpace) " " else ""
        return """<span begin="${sec(safeStart)}" end="${sec(safeEnd)}">${xml(core)}</span>$suffix"""
    }

    fun xml(s: String): String =
        s.replace("&", "&amp;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")

    fun sec(ms: Long): String = String.format(Locale.ROOT, "%.3fs", ms / 1000.0)
    fun secDouble(s: Double): String = String.format(Locale.ROOT, "%.3fs", s)

    fun wrapWordTtml(paragraphs: List<String>): String? =
        if (paragraphs.isEmpty()) null
        else """<tt xmlns="http://www.w3.org/ns/ttml" xmlns:itunes="http://music.apple.com/lyric-ttml-internal" itunes:timing="word"><body><div>${paragraphs.joinToString("")}</div></body></tt>"""

    fun wrapLineTtml(paragraphs: List<String>): String? =
        if (paragraphs.isEmpty()) null
        else """<tt xmlns="http://www.w3.org/ns/ttml" xmlns:itunes="http://music.apple.com/lyric-ttml-internal" itunes:timing="line"><body><div>${paragraphs.joinToString("")}</div></body></tt>"""

    fun appleTtmlNormalize(ttml: String): String =
        ttml.replace("xmlns:lrc=", "xmlns:itunes=")
            .replace(renamedAttrRegex, "itunes:")
            .replace("<sourceMetadata", "<iTunesMetadata")
            .replace("</sourceMetadata>", "</iTunesMetadata>")

    fun lrcToTtml(
        lrc: String,
        title: String? = null,
        artist: String? = null,
    ): String? {
        var offsetMs = 0L
        val entries = mutableListOf<Pair<Long, String?>>()
        val cleaned = lrc.removePrefix("\uFEFF")
        for (raw in cleaned.lineSequence()) {
            val line = raw.trim().removePrefix("\uFEFF")
            if (line.isEmpty()) continue
            lrcOffsetRegex.find(line)?.let {
                offsetMs = it.groupValues[1].toLongOrNull() ?: 0L
                continue
            }
            if (lrcMetaTagRegex.containsMatchIn(line)) continue
            val matches = lrcTimeTagRegex.findAll(line).toList()
            if (matches.isEmpty()) continue
            val text = line.replace(lrcTagRegex, "").trim()
            for (match in matches) {
                val min = match.groupValues[1].toLongOrNull() ?: continue
                val s = match.groupValues[2].toLongOrNull() ?: continue
                val fracRaw = match.groupValues[3]
                val ms = when (fracRaw.length) {
                    0 -> 0L
                    1 -> (fracRaw.toLongOrNull() ?: 0L) * 100L
                    2 -> (fracRaw.toLongOrNull() ?: 0L) * 10L
                    else -> fracRaw.take(3).toLongOrNull() ?: 0L
                }
                val start = ((min * 60L + s) * 1000L + ms + offsetMs).coerceAtLeast(0L)
                if (text.isEmpty()) {
                    entries.add(start to null)
                } else if (!isCreditOrMetaLine(text, start, title, artist)) {
                    entries.add(start to text)
                }
            }
        }
        val sorted = entries.sortedBy { it.first }
        val lines = sorted.filter { it.second != null }
        if (lines.isEmpty()) return null
        val paragraphs = lines.mapIndexed { idx, (start, text) ->
            val nextBoundary = sorted.firstOrNull { it.first > start }?.first
            val end = when {
                nextBoundary != null -> maxOf(start + 200L, nextBoundary)
                idx + 1 < lines.size -> maxOf(start + 200L, lines[idx + 1].first)
                else -> start + 4_000L
            }
            """<p begin="${sec(start)}" end="${sec(end)}">${xml(text!!)}</p>"""
        }
        return wrapLineTtml(paragraphs)
    }

    private data class YamlWord(
        var text: String = "",
        var startMs: Long? = null,
        var endMs: Long? = null,
    )

    private data class YamlLine(
        var text: String = "",
        var startMs: Long? = null,
        var endMs: Long? = null,
        var isBackground: Boolean = false,
        var voice: String? = null,
        val words: MutableList<YamlWord> = mutableListOf(),
    )

    private fun unescapeYamlScalar(raw: String): String {
        val s = raw.trim()
        if (s.isEmpty() || s == "null" || s == "~") return ""
        return when {
            s.length >= 2 && s.startsWith('"') && s.endsWith('"') -> {
                val inner = s.substring(1, s.length - 1)
                val out = StringBuilder(inner.length)
                var i = 0
                while (i < inner.length) {
                    val ch = inner[i]
                    if (ch == '\\' && i + 1 < inner.length) {
                        when (val next = inner[i + 1]) {
                            '"' -> { out.append('"'); i += 2 }
                            '\\' -> { out.append('\\'); i += 2 }
                            'n' -> { out.append('\n'); i += 2 }
                            'r' -> { out.append('\r'); i += 2 }
                            't' -> { out.append('\t'); i += 2 }
                            'u' -> {
                                if (i + 5 < inner.length) {
                                    val cp = inner.substring(i + 2, i + 6).toIntOrNull(16)
                                    if (cp != null) {
                                        out.append(cp.toChar())
                                        i += 6
                                        continue
                                    }
                                }
                                out.append(next); i += 2
                            }
                            else -> { out.append(next); i += 2 }
                        }
                    } else {
                        out.append(ch)
                        i++
                    }
                }
                out.toString()
            }
            s.length >= 2 && s.startsWith('\'') && s.endsWith('\'') -> {
                s.substring(1, s.length - 1).replace("''", "'")
            }
            else -> s
        }
    }

    private fun parseYamlFlowList(raw: String): List<String> {
        val s = raw.trim()
        if (s.startsWith('[') && s.endsWith(']')) {
            val inner = s.substring(1, s.length - 1)
            val result = mutableListOf<String>()
            val cur = StringBuilder()
            var inSingle = false
            var inDouble = false
            var i = 0
            while (i < inner.length) {
                val c = inner[i]
                when {
                    c == '\\' && inDouble && i + 1 < inner.length -> { cur.append(c).append(inner[i + 1]); i += 2; continue }
                    c == '"' && !inSingle -> inDouble = !inDouble
                    c == '\'' && !inDouble -> {
                        if (inSingle && i + 1 < inner.length && inner[i + 1] == '\'') {
                            cur.append("''"); i += 2; continue
                        }
                        inSingle = !inSingle
                    }
                    c == ',' && !inSingle && !inDouble -> {
                        val v = unescapeYamlScalar(cur.toString()).trim()
                        if (v.isNotEmpty()) result.add(v)
                        cur.clear(); i++; continue
                    }
                }
                cur.append(c)
                i++
            }
            val last = unescapeYamlScalar(cur.toString()).trim()
            if (last.isNotEmpty()) result.add(last)
            return result
        }
        val single = unescapeYamlScalar(s).trim()
        if (single.isEmpty()) return emptyList()
        return if (single.contains(',')) single.split(',').map { it.trim() }.filter { it.isNotEmpty() } else listOf(single)
    }

    private fun parseYamlKeyValue(trimmed: String): Pair<String, String>? {
        val colon = trimmed.indexOf(':')
        if (colon <= 0) return null
        val key = trimmed.substring(0, colon).trim()
        if (key.isEmpty() || !key.all { it.isLetterOrDigit() || it == '_' || it == '-' }) return null
        val value = trimmed.substring(colon + 1).trimStart()
        return key to value
    }

    /**
     * Parses LRCLIB Lyricsfile 1.0 YAML (word-synced or line-synced) directly into Apple-style TTML.
     * Supports:
     * - Full YAML quoting (double escapes, single '' escapes, unquoted scalars, trailing spaces)
     * - Words with or without per-word end_ms (infers missing end_ms from next word or line end_ms)
     * - Forward-compatible background flags (background/is_background/role/songPart),
     *   duet voices (agent/voice/singer/part -> ttm:agent="v1|v2"), and metadata songwriters/writers
     * - Strictly ignores plain: block and rejects instrumental/unknown-version files
     */
    fun lyricsfileToTtml(
        yaml: String,
        title: String? = null,
        artist: String? = null,
    ): String? {
        val cleaned = yaml.removePrefix("\uFEFF")
        if (cleaned.isBlank()) return null

        var section = ""
        var inSongwriters = false
        var songwritersIndent = -1
        var linesIndent = -1
        var wordsIndent = -1
        var instrumental = false
        var globalOffsetMs = 0L
        var versionSeen: String? = null

        val songwriters = mutableListOf<String>()
        val parsedLines = mutableListOf<YamlLine>()
        var currentLine: YamlLine? = null
        var currentWord: YamlWord? = null

        fun flushWord() {
            val w = currentWord ?: return
            if (w.startMs != null && w.text.isNotEmpty()) {
                currentLine?.words?.add(w)
            }
            currentWord = null
        }

        fun flushLine() {
            flushWord()
            val l = currentLine ?: return
            if (l.startMs != null && (l.text.isNotBlank() || l.words.isNotEmpty())) {
                parsedLines.add(l)
            }
            currentLine = null
        }

        for (rawLine in cleaned.lineSequence()) {
            val noCr = rawLine.trimEnd('\r')
            if (noCr.isBlank()) continue
            val indent = noCr.indexOfFirst { it != ' ' && it != '\t' }
            if (indent < 0) continue
            val content = noCr.substring(indent)
            if (content.startsWith('#')) continue

            // Top-level keys reset active section cleanly.
            if (indent == 0 && !content.startsWith('-')) {
                val kv = parseYamlKeyValue(content) ?: continue
                flushLine()
                inSongwriters = false
                wordsIndent = -1
                when (kv.first) {
                    "version" -> {
                        versionSeen = unescapeYamlScalar(kv.second).trim()
                        section = ""
                    }
                    "metadata" -> section = "metadata"
                    "lines" -> {
                        section = "lines"
                        linesIndent = -1
                    }
                    "songwriters", "writers" -> {
                        section = "songwriters"
                        if (kv.second.isNotEmpty()) {
                            songwriters.addAll(parseYamlFlowList(kv.second))
                        } else {
                            inSongwriters = true
                            songwritersIndent = 0
                        }
                    }
                    else -> section = "other" // Strictly stops before `plain:` or unknown blocks.
                }
                continue
            }

            if (section == "songwriters" || (section == "metadata" && inSongwriters)) {
                if (content.startsWith("- ")) {
                    val v = unescapeYamlScalar(content.substring(2)).trim()
                    if (v.isNotEmpty()) songwriters.add(v)
                    continue
                } else if (indent <= songwritersIndent) {
                    inSongwriters = false
                }
            }

            when (section) {
                "metadata" -> {
                    val kv = parseYamlKeyValue(content) ?: continue
                    when (kv.first) {
                        "instrumental" -> instrumental = unescapeYamlScalar(kv.second).equals("true", ignoreCase = true)
                        "offset_ms" -> globalOffsetMs = unescapeYamlScalar(kv.second).toLongOrNull() ?: 0L
                        "songwriters", "writers" -> {
                            if (kv.second.isNotEmpty()) {
                                songwriters.addAll(parseYamlFlowList(kv.second))
                            } else {
                                inSongwriters = true
                                songwritersIndent = indent
                            }
                        }
                    }
                }
                "lines" -> {
                    if (linesIndent < 0) linesIndent = indent

                    // Leaving `words:` block if indentation drops below wordsIndent, or equals wordsIndent without a dash.
                    if (wordsIndent >= 0 && (indent < wordsIndent || (indent == wordsIndent && !content.startsWith("- ")))) {
                        flushWord()
                        wordsIndent = -1
                    }

                    // New word item inside the current line's `words:` list (supports both same-indent and indented sequences).
                    if (wordsIndent >= 0 && indent >= wordsIndent && content.startsWith("- ")) {
                        val afterDash = content.removePrefix("- ").trimStart()
                        flushWord()
                        val w = YamlWord()
                        currentWord = w
                        if (afterDash.isNotEmpty()) {
                            val kv = parseYamlKeyValue(afterDash)
                            if (kv != null) applyYamlWordField(w, kv.first, kv.second)
                        }
                        continue
                    }

                    // Properties inside the current word
                    val w = currentWord
                    if (w != null && wordsIndent >= 0 && indent > wordsIndent) {
                        val kv = parseYamlKeyValue(content) ?: continue
                        applyYamlWordField(w, kv.first, kv.second)
                        continue
                    }

                    // New line item under `lines:`
                    if (indent <= linesIndent && content.startsWith("- ")) {
                        val afterDash = content.removePrefix("- ").trimStart()
                        flushLine()
                        val l = YamlLine()
                        currentLine = l
                        if (afterDash.isNotEmpty()) {
                            val kv = parseYamlKeyValue(afterDash)
                            if (kv != null) applyYamlLineField(l, kv.first, kv.second)
                        }
                        continue
                    }

                    // Properties inside the current line
                    val l = currentLine ?: continue
                    val kv = parseYamlKeyValue(content) ?: continue
                    if (kv.first == "words") {
                        wordsIndent = indent
                        continue
                    }
                    applyYamlLineField(l, kv.first, kv.second)
                }
            }
        }
        flushLine()

        if (versionSeen != null && versionSeen != "1.0") return null
        if (instrumental) return null
        if (parsedLines.isEmpty()) return null

        // Map distinct duet voice labels deterministically (first -> v1, second -> v2).
        val voiceMap = linkedMapOf<String, String>()
        var hasDuet = false
        for (l in parsedLines) {
            val rawVoice = l.voice?.trim()?.lowercase().orEmpty()
            if (rawVoice.isEmpty()) continue
            val mapped = when (rawVoice) {
                "v1", "1", "left", "lead", "primary" -> "v1"
                "v2", "2", "right", "secondary", "duet" -> "v2"
                else -> voiceMap.getOrPut(rawVoice) { if (voiceMap.isEmpty()) "v1" else "v2" }
            }
            l.voice = mapped
            if (mapped == "v2") hasDuet = true
        }

        val sorted = parsedLines.sortedBy { it.startMs ?: 0L }
        val filtered = sorted.filterNot { line ->
            val start = ((line.startMs ?: 0L) + globalOffsetMs).coerceAtLeast(0L)
            val txt = line.text.ifBlank { line.words.joinToString("") { it.text } }
            isCreditOrMetaLine(txt, start, title, artist)
        }
        if (filtered.isEmpty()) return null

        val hasWords = filtered.any { it.words.isNotEmpty() }
        val paragraphs = filtered.mapIndexed { idx, line ->
            val start = ((line.startMs ?: 0L) + globalOffsetMs).coerceAtLeast(0L)
            val inferredLineEnd = if (idx + 1 < filtered.size) {
                val nextStart = ((filtered[idx + 1].startMs ?: start) + globalOffsetMs).coerceAtLeast(start)
                maxOf(start + 200L, nextStart)
            } else {
                start + 4_000L
            }
            val rawEnd = line.endMs?.let { (it + globalOffsetMs).coerceAtLeast(start) }
            val lineEnd = maxOf(start + 200L, rawEnd ?: inferredLineEnd)

            val attrSb = StringBuilder()
            attrSb.append("""begin="${sec(start)}" end="${sec(lineEnd)}"""")
            if (line.voice != null && (hasDuet || line.voice == "v2")) {
                attrSb.append(""" ttm:agent="${xml(line.voice!!)}"""")
            }
            if (line.isBackground) {
                attrSb.append(""" ttm:role="x-bg" itunes:songPart="BackgroundVocals"""")
            }

            val body = if (line.words.isNotEmpty()) {
                val wordList = line.words.sortedBy { it.startMs ?: 0L }
                wordList.mapIndexedNotNull { wIdx, w ->
                    var ws = ((w.startMs ?: start) + globalOffsetMs).coerceAtLeast(0L)
                    val nextWs = if (wIdx + 1 < wordList.size) {
                        ((wordList[wIdx + 1].startMs ?: ws) + globalOffsetMs).coerceAtLeast(ws)
                    } else {
                        lineEnd
                    }
                    // Fix common crowd-upload bug where the very first word is stamped 0ms during a long intro.
                    if (wIdx == 0 && ws == 0L && nextWs >= 3_000L && start >= 2_000L) {
                        ws = maxOf(start, nextWs - 450L)
                    }
                    val explicitEnd = w.endMs
                    val we = if (explicitEnd != null) {
                        maxOf(ws + 10L, (explicitEnd + globalOffsetMs).coerceAtLeast(ws))
                    } else {
                        val coreLen = w.text.count { it.isLetterOrDigit() }
                        val gapMs = (nextWs - ws).coerceAtLeast(0L)
                        val inferredEnd = if (wIdx + 1 < wordList.size) {
                            // Preserve real pauses/breaths instead of stretching short words across silence.
                            if (gapMs <= 520L) {
                                nextWs
                            } else {
                                val naturalMs = (coreLen * 85L + 170L).coerceIn(220L, 580L)
                                minOf(nextWs, ws + naturalMs)
                            }
                        } else {
                            val naturalLastMs = (coreLen * 110L + 320L).coerceIn(360L, 1_250L)
                            minOf(lineEnd, ws + naturalLastMs)
                        }
                        maxOf(ws + 10L, minOf(inferredEnd, maxOf(ws + 10L, nextWs)))
                    }
                    formatSpan(ws, we, w.text)
                }.joinToString("").ifBlank { xml(line.text.trim()) }
            } else {
                xml(line.text.trim())
            }

            """<p $attrSb>$body</p>"""
        }

        val timingAttr = if (hasWords) "word" else "line"
        val head = if (songwriters.isNotEmpty()) {
            val items = songwriters.distinct().joinToString("") { "<songwriter>${xml(it)}</songwriter>" }
            """<head><metadata><iTunesMetadata><songwriters>$items</songwriters></iTunesMetadata></metadata></head>"""
        } else {
            ""
        }
        return """<tt xmlns="http://www.w3.org/ns/ttml" xmlns:itunes="http://music.apple.com/lyric-ttml-internal" xmlns:ttm="http://www.w3.org/ns/ttml#metadata" itunes:timing="$timingAttr">$head<body><div>${paragraphs.joinToString("")}</div></body></tt>"""
    }

    private fun applyYamlWordField(w: YamlWord, key: String, rawValue: String) {
        when (key) {
            "text" -> w.text = unescapeYamlScalar(rawValue)
            "start_ms" -> w.startMs = unescapeYamlScalar(rawValue).toLongOrNull()?.takeIf { it >= 0L }
            "end_ms" -> w.endMs = unescapeYamlScalar(rawValue).toLongOrNull()?.takeIf { it >= 0L }
        }
    }

    private fun applyYamlLineField(l: YamlLine, key: String, rawValue: String) {
        when (key) {
            "text" -> l.text = unescapeYamlScalar(rawValue)
            "start_ms" -> l.startMs = unescapeYamlScalar(rawValue).toLongOrNull()?.takeIf { it >= 0L }
            "end_ms" -> l.endMs = unescapeYamlScalar(rawValue).toLongOrNull()?.takeIf { it >= 0L }
            "background", "is_background", "bg" -> {
                l.isBackground = unescapeYamlScalar(rawValue).equals("true", ignoreCase = true)
            }
            "role" -> {
                val role = unescapeYamlScalar(rawValue).lowercase()
                if (role == "x-bg" || role == "bg" || role == "background") l.isBackground = true
            }
            "part", "songPart", "song_part" -> {
                val part = unescapeYamlScalar(rawValue).lowercase()
                if (part.contains("background") || part == "bg" || part == "x-bg") {
                    l.isBackground = true
                } else if (part.isNotBlank()) {
                    l.voice = part
                }
            }
            "agent", "voice", "singer" -> {
                val v = unescapeYamlScalar(rawValue).trim()
                if (v.isNotEmpty()) l.voice = v
            }
        }
    }

    fun plainToTtml(plain: String): String? {
        val paragraphs = plain.lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .map { "<p>${xml(it)}</p>" }
            .toList()
        if (paragraphs.isEmpty()) return null
        return """<tt xmlns="http://www.w3.org/ns/ttml" xmlns:itunes="http://music.apple.com/lyric-ttml-internal" itunes:timing="none"><body><div>${paragraphs.joinToString("")}</div></body></tt>"""
    }

    fun decodeKrc(encodedBase64: String): String? = runCatching {
        val raw = Base64.getDecoder().decode(encodedBase64)
        if (raw.size <= 4) return null
        val encrypted = raw.copyOfRange(4, raw.size)
        val plain = ByteArray(encrypted.size) { i ->
            (encrypted[i].toInt() xor krcKey[i % krcKey.size].toInt()).toByte()
        }
        InflaterInputStream(ByteArrayInputStream(plain)).bufferedReader(Charsets.UTF_8).use { it.readText() }
    }.getOrNull()

    private val krcMetaHeaderRegex = Regex("""^\[(?:language|ti|ar|al|by|hash|total|sign|qq|id|ver|ml):""", RegexOption.IGNORE_CASE)

    fun krcToTtml(
        krcText: String,
        title: String? = null,
        artist: String? = null,
    ): String? {
        var offsetMs = 0L
        val paragraphs = krcText.lineSequence().mapNotNull { row ->
            val trimmed = row.trim()
            if (trimmed.isEmpty() || krcMetaHeaderRegex.containsMatchIn(trimmed)) return@mapNotNull null
            lrcOffsetRegex.find(trimmed)?.let {
                offsetMs = it.groupValues[1].toLongOrNull() ?: 0L
                return@mapNotNull null
            }
            val m = krcLineRegex.matchEntire(trimmed) ?: return@mapNotNull null
            val rawStart = m.groupValues[1].toLongOrNull() ?: return@mapNotNull null
            val start = (rawStart + offsetMs).coerceAtLeast(0L)
            val dur = m.groupValues[2].toLongOrNull() ?: return@mapNotNull null
            val tokens = krcWordRegex.findAll(m.groupValues[3]).toList()
            if (tokens.isEmpty()) return@mapNotNull null
            val plainLine = tokens.joinToString("") { it.groupValues[3] }
            if (isCreditOrMetaLine(plainLine, start, title, artist)) return@mapNotNull null
            val spans = tokens.mapNotNull { w ->
                val off = w.groupValues[1].toLongOrNull() ?: return@mapNotNull null
                val len = w.groupValues[2].toLongOrNull() ?: return@mapNotNull null
                val txt = w.groupValues[3]
                formatSpan(rawStart + off + offsetMs, rawStart + off + len + offsetMs, txt)
            }
            if (spans.isEmpty()) null
            else """<p begin="${sec(start)}" end="${sec(maxOf(start + dur, start + 50L))}">${spans.joinToString("")}</p>"""
        }.toList()
        return wrapWordTtml(paragraphs)
    }

    fun yrcToTtml(
        yrcText: String,
        title: String? = null,
        artist: String? = null,
    ): String? {
        var offsetMs = 0L
        val barePunctRegex = Regex("""^[,.;:!?'"’”)\]]+\s*$""")
        val paragraphs = yrcText.lineSequence().mapNotNull { raw ->
            val trimmed = raw.trim()
            if (trimmed.isEmpty() || trimmed.startsWith("{")) return@mapNotNull null
            lrcOffsetRegex.find(trimmed)?.let {
                offsetMs = it.groupValues[1].toLongOrNull() ?: 0L
                return@mapNotNull null
            }
            val m = krcLineRegex.matchEntire(trimmed) ?: return@mapNotNull null
            val rawStart = m.groupValues[1].toLongOrNull() ?: return@mapNotNull null
            val start = (rawStart + offsetMs).coerceAtLeast(0L)
            val dur = m.groupValues[2].toLongOrNull() ?: return@mapNotNull null
            val rawWords = yrcWordRegex.findAll(m.groupValues[3]).mapNotNull { w ->
                val at = w.groupValues[1].toLongOrNull() ?: return@mapNotNull null
                val len = w.groupValues[2].toLongOrNull() ?: return@mapNotNull null
                val txt = w.groupValues[3]
                if (txt.isEmpty()) null else Triple(at, len, txt)
            }.toList()
            if (rawWords.isEmpty()) return@mapNotNull null

            val plainLine = rawWords.joinToString("") { it.third }
            if (isCreditOrMetaLine(plainLine, start, title, artist)) return@mapNotNull null

            // Merge bare trailing punctuation tokens (e.g. "(50100,0,0), ") into the previous word
            // so commas/periods never break onto their own line or create 0ms flashes.
            val merged = mutableListOf<Triple<Long, Long, String>>()
            for (tok in rawWords) {
                if (merged.isNotEmpty() && barePunctRegex.matches(tok.third)) {
                    val prev = merged.removeAt(merged.lastIndex)
                    val newLen = maxOf(prev.second, (tok.first + tok.second) - prev.first)
                    merged.add(Triple(prev.first, newLen, prev.third + tok.third))
                } else {
                    merged.add(tok)
                }
            }

            val base = if (merged.first().first + 1_000L < rawStart) rawStart else 0L
            val spans = merged.mapIndexedNotNull { idx, (at, len, txt) ->
                val nextTxt = if (idx + 1 < merged.size) merged[idx + 1].third else ""
                // Fix NetEase missing space between ASCII words (e.g. "how" + "to", "I'm" + "going").
                val addSpace = nextTxt.isNotEmpty() &&
                    txt.lastOrNull()?.let { it.isLetterOrDigit() && it.code < 128 } == true &&
                    nextTxt.firstOrNull()?.let { it.isLetterOrDigit() && it.code < 128 } == true
                val normalized = if (addSpace) "$txt " else txt
                formatSpan(base + at + offsetMs, base + at + len + offsetMs, normalized)
            }
            if (spans.isEmpty()) return@mapNotNull null
            """<p begin="${sec(start)}" end="${sec(maxOf(start + dur, start + 50L))}">${spans.joinToString("")}</p>"""
        }.toList()
        return wrapWordTtml(paragraphs)
    }

    fun kuwoXor(raw: ByteArray): ByteArray =
        ByteArray(raw.size) { i -> (raw[i].toInt() xor kuwoKey[i % kuwoKey.size].toInt()).toByte() }

    fun decodeKuwoText(inflated: ByteArray): String {
        val firstNonWs = inflated.firstOrNull { !it.toInt().toChar().isWhitespace() }
        val plain = if (firstNonWs == '['.code.toByte()) {
            inflated
        } else {
            val b64 = String(inflated, Charsets.US_ASCII).trim()
            kuwoXor(Base64.getDecoder().decode(b64))
        }
        return String(plain, Charset.forName("GB18030")).removePrefix("\uFEFF")
    }

    fun kuwoLrcxToKrc(text: String): String? {
        if (!kuwoTokenRegex.containsMatchIn(text)) return null
        val k = Regex("""\[kuwo:(\d+)]""").find(text)?.groupValues?.get(1)?.toIntOrNull(8) ?: return null
        val k1 = k / 10
        val k2 = k % 10
        if (k1 == 0 || k2 == 0) return null
        val out = text.lineSequence().mapNotNull { raw ->
            val m = kuwoClockRegex.find(raw.trimEnd('\r')) ?: return@mapNotNull null
            val tokens = kuwoTokenRegex.findAll(raw.substring(m.range.last + 1)).map { it.groupValues }.toList()
            if (tokens.isEmpty() || tokens.all { it[1] == "0" && it[2] == "0" }) return@mapNotNull null
            val min = m.groupValues[1].toLongOrNull() ?: return@mapNotNull null
            val s = m.groupValues[2].toLongOrNull() ?: return@mapNotNull null
            val ms = m.groupValues[3].padEnd(3, '0').take(3).toLongOrNull() ?: 0L
            val at = (min * 60L + s) * 1000L + ms
            val syls = tokens.mapNotNull { (_, a, b, w) ->
                val x = a.toLongOrNull() ?: return@mapNotNull null
                val y = b.toLongOrNull() ?: return@mapNotNull null
                Triple(Math.floorDiv(abs(x + y), 2L * k1), Math.floorDiv(abs(x - y), 2L * k2), w)
            }
            if (syls.isEmpty()) return@mapNotNull null
            val maxDur = syls.maxOf { it.first + it.second }
            "[$at,$maxDur]" + syls.joinToString("") { (o, d, w) -> "<$o,$d,0>$w" }
        }.toList()
        return out.joinToString("\n").takeIf { out.isNotEmpty() }
    }
}
