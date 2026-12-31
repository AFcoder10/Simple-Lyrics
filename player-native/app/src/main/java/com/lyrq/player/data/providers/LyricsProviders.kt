package com.lyrq.player.data.providers

import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.util.Base64
import java.util.zip.InflaterInputStream
import kotlin.math.abs

/**
 * Fetches lyrics from a single provider ID and converts any non-TTML format
 * (LRC, plain, KRC, YRC, QRC, LRCX, LRCMux JSON) straight into Apple-style TTML.
 */
object LyricsProviders {

    fun fetchTtml(providerId: String, req: ProviderLookupRequest): String? = when (providerId) {
        "lrc_red" -> fetchLrcRed(req)
        "lrcmux" -> fetchLrcMux(req)
        "amll_ttml_db" -> fetchAmll(req)
        "unison" -> fetchUnison(req)
        "rmm_revival" -> fetchRmmRevival(req)
        "netease" -> fetchNetEase(req)
        "kugou" -> fetchKuGou(req)
        "qq_music" -> fetchQqMusic(req)
        "kuwo" -> fetchKuwo(req)
        "lrclib" -> fetchLrclib(req)
        else -> null
    }

    // 1. lrc.red — Apple Music TTML by ISRC (fastest full-coverage source)
    private fun fetchLrcRed(req: ProviderLookupRequest): String? {
        val q = ProviderHttp.encode("${req.title} ${req.artist}")
        val raw = ProviderHttp.getText("https://lrc.red/search.json?q=$q") ?: return null
        val hits = JSONObject(raw).optJSONArray("hits") ?: return null

        val nt = ProviderMatch.normalize(req.title)
        val matched = mutableListOf<Triple<Int, Double, String>>()
        for (i in 0 until hits.length()) {
            val h = hits.optJSONObject(i) ?: continue
            val title = h.optString("title")
            val artist = h.optString("artist")
            val album = h.optString("album")
            val isrc = h.optString("isrc")
            if (isrc.isBlank()) continue
            if (!ProviderMatch.sameTitle(title, req.title) || !ProviderMatch.sameArtist(artist, req.artist)) continue
            if (hasVersionMismatch("$title $album", "${req.title} ${req.album.orEmpty()}")) continue
            val dur = h.optDouble("duration", 0.0)
            val diff = if (req.durationSec > 0 && dur > 0.0) abs(dur - req.durationSec) else 0.0
            if (req.durationSec > 0 && dur > 0.0 && diff > 8.0) continue
            val exactTitle = if (ProviderMatch.normalize(title) == nt) 0 else 1
            matched.add(Triple(exactTitle, diff, isrc))
        }
        matched.sortWith(compareBy({ it.first }, { it.second }))

        for ((_, _, isrc) in matched.take(3)) {
            val songRaw = ProviderHttp.getText("https://lrc.red/s/$isrc.song.json") ?: continue
            val source = JSONObject(songRaw).optString("source")
            if (source.isNotBlank() && source.contains("<tt", ignoreCase = true)) {
                return TtmlConverters.appleTtmlNormalize(source)
            }
        }
        return null
    }

    private val versionMarkers = Regex(
        """(?:\b(?:remix|acoustic|live|instrumental|inst|karaoke|slowed|sped\s*up|nighttime|mixed|dj\s*mix|edit|demo|cover|version|revisited)\b|消音伴奏|伴奏)""",
        RegexOption.IGNORE_CASE,
    )

    private fun hasVersionMismatch(candidate: String, wanted: String): Boolean {
        val candTags = versionMarkers.findAll(candidate).map { it.value.lowercase() }.toSet()
        if (candTags.isEmpty()) return false
        val wantTags = versionMarkers.findAll(wanted).map { it.value.lowercase() }.toSet()
        return candTags.any { it !in wantTags }
    }

    // 2. LRCMux — Word/Line JSON aggregator (Deezer, KuGou, etc.)
    private fun fetchLrcMux(req: ProviderLookupRequest): String? {
        val url = buildString {
            append("https://api.lrcmux.dev/get")
            append("?artist=").append(ProviderHttp.encode(req.artist))
            append("&title=").append(ProviderHttp.encode(req.title))
            if (req.durationSec > 0) append("&duration=").append(req.durationSec)
            append("&format=json&level=word")
        }
        val raw = ProviderHttp.getText(url) ?: return null
        val root = JSONObject(raw)

        // Guard against wrong artist, wrong duration, or remix/live/cover matches.
        root.optJSONObject("track")?.let { track ->
            val trackTitle = track.optString("title")
            val trackArtist = track.optString("artist")
            val trackAlbum = track.optString("album")
            val trackDur = track.optInt("duration", 0)
            if (trackTitle.isNotBlank() && !ProviderMatch.sameTitle(trackTitle, req.title)) return null
            if (!ProviderMatch.durationMatches(trackDur, req.durationSec, toleranceSec = 10)) return null
            // Only enforce artist check when both strings use Latin chars so romanized CJK matches (e.g. 周杰伦 <-> Jay Chou) stay valid.
            val bothLatin = trackArtist.any { it in 'a'..'z' || it in 'A'..'Z' } &&
                req.artist.any { it in 'a'..'z' || it in 'A'..'Z' }
            if (bothLatin && !ProviderMatch.sameArtist(trackArtist, req.artist)) return null
            val theirs = "$trackTitle $trackAlbum"
            val ours = "${req.title} ${req.album.orEmpty()}"
            if (hasVersionMismatch(theirs, ours)) return null
        }

        val lines = root.optJSONArray("lines") ?: return null
        if (lines.length() == 0) return null

        var maxTime = 0.0
        for (i in 0 until lines.length()) {
            val l = lines.optJSONObject(i) ?: continue
            maxTime = maxOf(maxTime, l.optDouble("start", 0.0), l.optDouble("end", 0.0))
            val words = l.optJSONArray("words") ?: continue
            for (j in 0 until words.length()) {
                val w = words.optJSONObject(j) ?: continue
                maxTime = maxOf(maxTime, w.optDouble("start", 0.0), w.optDouble("end", 0.0))
            }
        }
        // Convert to integer ms once for consistent Phase-1 formatSpan() output.
        val toMs: (Double) -> Long = if (maxTime > 1_000.0) {
            { it.toLong() }
        } else {
            { (it * 1_000.0).toLong() }
        }

        val isDeezer = root.optJSONObject("meta")
            ?.optJSONObject("source")
            ?.optString("id")
            .equals("deezer", ignoreCase = true)

        val wordParagraphs = mutableListOf<String>()
        for (i in 0 until lines.length()) {
            val l = lines.optJSONObject(i) ?: continue
            val words = l.optJSONArray("words") ?: continue
            if (words.length() == 0) continue
            val nextLineStartMs = if (i + 1 < lines.length()) {
                val nl = lines.optJSONObject(i + 1)
                if (nl != null && !nl.isNull("start")) toMs(nl.optDouble("start")) else null
            } else {
                null
            }
            val lineEndHint = if (!l.isNull("end")) toMs(l.optDouble("end")) else 0L
            val spans = mutableListOf<String>()
            val lineTextBuf = StringBuilder()
            var firstStart = Long.MIN_VALUE
            var lastEnd = 0L
            for (j in 0 until words.length()) {
                val w = words.optJSONObject(j) ?: continue
                val text = w.optString("text")
                if (text.isEmpty() || w.isNull("start") || w.isNull("end")) continue
                val ws = toMs(w.optDouble("start"))
                val rawWe = toMs(w.optDouble("end"))
                val we = if (isDeezer) {
                    // Deezer keeps accurate word onsets but clips word ends early (p25=88ms vs Apple 242ms).
                    // Extend clipped ends cleanly across micro-gaps while preserving genuine pauses (>380ms).
                    val coreLen = text.count { it.isLetterOrDigit() }
                    val nextWs = if (j + 1 < words.length()) {
                        words.optJSONObject(j + 1)
                            ?.takeIf { !it.isNull("start") }
                            ?.let { toMs(it.optDouble("start")) }
                    } else {
                        null
                    }
                    if (nextWs != null && nextWs > ws) {
                        val gapAfter = (nextWs - rawWe).coerceAtLeast(0L)
                        if (gapAfter <= 380L) {
                            maxOf(rawWe, nextWs)
                        } else {
                            val natMs = (coreLen * 65L + 160L).coerceIn(240L, 520L)
                            minOf(nextWs, maxOf(rawWe, ws + natMs))
                        }
                    } else {
                        val natLastMs = (coreLen * 85L + 260L).coerceIn(320L, 1_100L)
                        val ceiling = nextLineStartMs?.takeIf { it > ws }?.let { minOf(it, maxOf(lineEndHint, ws + natLastMs)) }
                            ?: maxOf(lineEndHint, ws + natLastMs)
                        maxOf(rawWe, minOf(ceiling, ws + natLastMs))
                    }
                } else {
                    rawWe
                }
                // Preserve exact trailing whitespace inside LRCMux words; add space only if missing between words.
                val needsSpace = j + 1 < words.length() && text.lastOrNull()?.isWhitespace() == false &&
                    words.optJSONObject(j + 1)?.optString("text")?.firstOrNull()?.let { it.isWhitespace() || it in ",.!?;:)]}" } == false
                val normalized = if (needsSpace) "$text " else text
                val span = TtmlConverters.formatSpan(ws, we, normalized) ?: continue
                if (firstStart == Long.MIN_VALUE) firstStart = ws
                lastEnd = maxOf(lastEnd, we)
                spans.add(span)
                lineTextBuf.append(normalized)
            }
            if (spans.isEmpty()) continue
            val ps = if (!l.isNull("start")) toMs(l.optDouble("start")).coerceAtLeast(0L) else firstStart.coerceAtLeast(0L)
            val rawPe = if (!l.isNull("end")) toMs(l.optDouble("end")) else lastEnd
            val pe = maxOf(rawPe, lastEnd, ps + 50L)
            if (TtmlConverters.isCreditOrMetaLine(lineTextBuf.toString(), ps, req.title, req.artist)) continue
            wordParagraphs.add("""<p begin="${TtmlConverters.sec(ps)}" end="${TtmlConverters.sec(pe)}">${spans.joinToString("")}</p>""")
        }
        TtmlConverters.wrapWordTtml(wordParagraphs)?.let { return it }

        val lineParagraphs = mutableListOf<String>()
        for (i in 0 until lines.length()) {
            val l = lines.optJSONObject(i) ?: continue
            val text = l.optString("text").trim()
            if (text.isEmpty() || l.isNull("start")) continue
            val ps = toMs(l.optDouble("start")).coerceAtLeast(0L)
            if (TtmlConverters.isCreditOrMetaLine(text, ps, req.title, req.artist)) continue
            val rawPe = if (!l.isNull("end")) toMs(l.optDouble("end")) else ps + 4_000L
            val pe = maxOf(rawPe, ps + 50L)
            lineParagraphs.add("""<p begin="${TtmlConverters.sec(ps)}" end="${TtmlConverters.sec(pe)}">${TtmlConverters.xml(text)}</p>""")
        }
        TtmlConverters.wrapLineTtml(lineParagraphs)?.let { return it }

        val plain = buildString {
            for (i in 0 until lines.length()) {
                val text = lines.optJSONObject(i)?.optString("text")?.trim().orEmpty()
                if (text.isNotEmpty() && !TtmlConverters.isCreditOrMetaLine(text, title = req.title, artist = req.artist)) {
                    appendLine(text)
                }
            }
        }
        return TtmlConverters.plainToTtml(plain)
    }

    // 3. AMLL TTML DB — curated community word-sync TTML
    private fun fetchAmll(req: ProviderLookupRequest): String? {
        val url = "https://api.amll.dev/v1/lyrics/search" +
            "?trackName=${ProviderHttp.encode(req.title)}" +
            "&artistName=${ProviderHttp.encode(req.artist)}"
        val raw = ProviderHttp.getText(url) ?: return null
        val items = JSONObject(raw).optJSONObject("data")?.optJSONArray("items") ?: return null
        val nt = ProviderMatch.normalize(req.title)
        val na = ProviderMatch.normalize(req.artist)

        val candidates = mutableListOf<Triple<Int, Int, String>>()
        for (i in 0 until items.length()) {
            val item = items.optJSONObject(i) ?: continue
            val titles = item.optJSONArray("musicNames") ?: continue
            val artists = item.optJSONArray("artistNames") ?: continue
            val albums = item.optJSONArray("albumNames")
            val id = item.opt("id")?.toString()?.takeIf { it.isNotBlank() } ?: continue

            val exactTitle = (0 until titles.length()).any { ProviderMatch.normalize(titles.optString(it)) == nt }
            val fuzzyTitle = exactTitle || (0 until titles.length()).any { ProviderMatch.sameTitle(titles.optString(it), req.title) }
            if (!fuzzyTitle) continue

            val exactArtist = (0 until artists.length()).any { ProviderMatch.normalize(artists.optString(it)) == na }
            val fuzzyArtist = exactArtist || (0 until artists.length()).any { ProviderMatch.sameArtist(artists.optString(it), req.artist) }
            if (!fuzzyArtist) continue

            val anyTitle = (0 until titles.length()).joinToString(" ") { titles.optString(it) }
            val anyAlbum = if (albums != null) (0 until albums.length()).joinToString(" ") { albums.optString(it) } else ""
            if (hasVersionMismatch(anyTitle, req.title) && !exactTitle) continue

            val albumHit = !req.album.isNullOrBlank() && albums != null &&
                (0 until albums.length()).any { ProviderMatch.sameTitle(albums.optString(it), req.album) }
            val titleScore = if (exactTitle) 0 else 1
            val metaScore = (if (exactArtist) 0 else 2) + (if (albumHit) 0 else 1)
            candidates.add(Triple(titleScore, metaScore, id))
        }
        candidates.sortWith(compareBy({ it.first }, { it.second }))

        for ((_, _, id) in candidates.take(3)) {
            val detailRaw = ProviderHttp.getText("https://api.amll.dev/v1/lyrics/get?id=${ProviderHttp.encode(id)}") ?: continue
            val data = runCatching {
                val root = JSONObject(detailRaw)
                root.optJSONObject("data") ?: root
            }.getOrNull() ?: continue
            for (key in listOf("lyrics", "ttml", "content")) {
                val v = data.optString(key)
                if (v.contains("<tt", ignoreCase = true)) {
                    return TtmlConverters.appleTtmlNormalize(v)
                }
            }
        }
        return null
    }

    // 4. Unison (official better-lyrics/unison API)
    private fun fetchUnison(req: ProviderLookupRequest): String? {
        val q = ProviderHttp.encode("${req.artist} ${req.title}")
        val searchRaw = ProviderHttp.getText("https://unison.boidu.dev/lyrics/search?q=$q") ?: return null
        val hits = JSONObject(searchRaw).optJSONArray("data") ?: return null
        val nt = ProviderMatch.normalize(req.title)

        data class Cand(
            val syncTier: Int,
            val exactTitle: Int,
            val effectiveScore: Double,
            val votes: Int,
            val durDiff: Int,
            val id: String,
        )
        val candidates = mutableListOf<Cand>()
        for (i in 0 until hits.length()) {
            val hit = hits.optJSONObject(i) ?: continue
            val t = hit.optString("song").ifBlank { hit.optString("title") }
            val a = hit.optString("artist")
            val id = hit.opt("id")?.toString()?.takeIf { it.isNotBlank() } ?: continue
            if (!ProviderMatch.sameTitle(t, req.title) || !ProviderMatch.sameArtist(a, req.artist)) continue
            if (hasVersionMismatch(t, req.title)) continue
            val dur = hit.optInt("duration", 0)
            if (!ProviderMatch.durationMatches(dur, req.durationSec, toleranceSec = 8)) continue
            val syncType = hit.optString("syncType").lowercase()
            val fmt = hit.optString("format").lowercase()
            val tier = when {
                syncType == "richsync" || syncType == "word" -> 0
                syncType == "synced" || syncType == "line" || fmt == "lrc" -> 1
                fmt == "ttml" -> 1
                else -> 2
            }
            val exact = if (ProviderMatch.normalize(t) == nt) 0 else 1
            val eff = hit.optDouble("effectiveScore", 0.0)
            val votes = hit.optInt("voteCount", 0)
            val diff = if (req.durationSec > 0 && dur > 0) abs(dur - req.durationSec) else 0
            candidates.add(Cand(tier, exact, eff, votes, diff, id))
        }
        candidates.sortWith(
            compareBy<Cand>({ it.syncTier }, { it.exactTitle })
                .thenByDescending { it.effectiveScore }
                .thenByDescending { it.votes }
                .thenBy { it.durDiff },
        )

        for (cand in candidates.take(3)) {
            val detailRaw = ProviderHttp.getText("https://unison.boidu.dev/lyrics/${ProviderHttp.encode(cand.id)}") ?: continue
            val data = runCatching { JSONObject(detailRaw).optJSONObject("data") }.getOrNull() ?: continue
            val lyrics = data.optString("lyrics")
            if (lyrics.isBlank()) continue
            val format = data.optString("format").lowercase()
            val ttml = when {
                format == "ttml" || lyrics.contains("<tt", ignoreCase = true) -> TtmlConverters.appleTtmlNormalize(lyrics)
                format == "lrc" || Regex("""\[\d{1,3}:\d{2}""").containsMatchIn(lyrics) -> TtmlConverters.lrcToTtml(lyrics, req.title, req.artist)
                else -> TtmlConverters.plainToTtml(lyrics)
            }
            if (!ttml.isNullOrBlank()) return ttml
        }
        return null
    }

    // 5. RMM Revival — spicy_lyrics / Apple Music TTML via iTunes track ID
    private fun fetchRmmRevival(req: ProviderLookupRequest): String? {
        val term = ProviderHttp.encode("${req.artist} ${req.title}")
        val itunesRaw = ProviderHttp.getText("https://itunes.apple.com/search?term=$term&entity=song&limit=10") ?: return null
        val results = JSONObject(itunesRaw).optJSONArray("results") ?: return null
        val nt = ProviderMatch.normalize(req.title)
        val wantedMeta = "${req.title} ${req.album.orEmpty()}"

        val candidates = mutableListOf<Triple<Int, Int, String>>()
        for (i in 0 until results.length()) {
            val r = results.optJSONObject(i) ?: continue
            val trackName = r.optString("trackName")
            val albumName = r.optString("collectionName")
            val artistName = r.optString("artistName")
            if (!ProviderMatch.sameTitle(trackName, req.title)) continue
            if (!ProviderMatch.sameArtist(artistName, req.artist)) continue
            if (hasVersionMismatch("$trackName $albumName", wantedMeta)) continue
            val tid = r.opt("trackId")?.toString()?.takeIf { it.isNotBlank() } ?: continue
            val durSec = (r.optLong("trackTimeMillis", 0L) / 1000L).toInt()
            if (!ProviderMatch.durationMatches(durSec, req.durationSec, toleranceSec = 8)) continue
            val exact = if (ProviderMatch.normalize(trackName) == nt) 0 else 1
            val diff = if (req.durationSec > 0 && durSec > 0) abs(durSec - req.durationSec) else 0
            candidates.add(Triple(exact, diff, tid))
        }
        candidates.sortWith(compareBy({ it.first }, { it.second }))

        var fallback: String? = null
        for ((_, _, tid) in candidates.take(3)) {
            val raw = ProviderHttp.getText("https://lyrics.rmmreviv.al/lyrics?id=${ProviderHttp.encode(tid)}") ?: continue
            val root = runCatching { JSONObject(raw) }.getOrNull() ?: continue
            val text = listOf("ttml", "content", "syncedLyrics", "lyrics")
                .map { root.optString(it) }
                .firstOrNull { it.isNotBlank() }
                ?: continue
            val ttml = when {
                text.contains("<tt", ignoreCase = true) -> {
                    injectJsonSongwriters(TtmlConverters.appleTtmlNormalize(text), root.optJSONArray("songWriters"))
                }
                Regex("""\[\d{1,3}:\d{2}""").containsMatchIn(text) -> TtmlConverters.lrcToTtml(text, req.title, req.artist)
                else -> TtmlConverters.plainToTtml(text)
            } ?: continue
            val timing = root.optString("ttmlTiming").lowercase()
            if (timing == "word" || ttml.contains("""itunes:timing="Word"""", ignoreCase = true)) {
                return ttml
            }
            if (fallback == null) fallback = ttml
        }
        return fallback
    }

    private fun injectJsonSongwriters(ttml: String, songWriters: JSONArray?): String {
        if (songWriters == null || songWriters.length() == 0 ||
            ttml.contains("<songwriter", ignoreCase = true) ||
            ttml.contains("<head", ignoreCase = true)
        ) {
            return ttml
        }
        val bodyIdx = ttml.indexOf("<body", ignoreCase = true)
        if (bodyIdx < 0) return ttml
        val tags = (0 until songWriters.length())
            .map { songWriters.optString(it).trim() }
            .filter { it.isNotEmpty() }
            .joinToString("") { "<songwriter>${TtmlConverters.xml(it)}</songwriter>" }
        if (tags.isEmpty()) return ttml
        return ttml.substring(0, bodyIdx) +
            "<head><metadata><songwriters>$tags</songwriters></metadata></head>" +
            ttml.substring(bodyIdx)
    }

    // 6. NetEase — YRC word-sync / LRC line-sync
    private fun fetchNetEase(req: ProviderLookupRequest): String? {
        val headers = mapOf("Referer" to "https://music.163.com")
        val q = ProviderHttp.encode("${req.artist} ${req.title}")
        val searchRaw = ProviderHttp.getText(
            "https://music.163.com/api/cloudsearch/pc?s=$q&type=1&offset=0&limit=8",
            headers,
        ) ?: return null
        val songs = JSONObject(searchRaw).optJSONObject("result")?.optJSONArray("songs") ?: return null

        val ids = mutableListOf<String>()
        for (i in 0 until songs.length()) {
            val s = songs.optJSONObject(i) ?: continue
            val name = s.optString("name")
            if (!ProviderMatch.sameTitle(name, req.title)) continue
            if (hasVersionMismatch(name, req.title)) continue
            val durSec = (s.optLong("dt", s.optLong("duration", 0L)) / 1000L).toInt()
            if (!ProviderMatch.durationMatches(durSec, req.durationSec)) continue
            val artistsArr = s.optJSONArray("ar") ?: s.optJSONArray("artists")
            val artistStr = buildString {
                if (artistsArr != null) {
                    for (j in 0 until artistsArr.length()) {
                        append(artistsArr.optJSONObject(j)?.optString("name").orEmpty()).append(' ')
                    }
                }
            }
            if (!ProviderMatch.sameArtist(artistStr, req.artist)) continue
            s.opt("id")?.toString()?.let(ids::add)
            if (ids.size >= 3) break
        }

        var lrcFallback: String? = null
        for (id in ids) {
            val raw = ProviderHttp.getText(
                "https://music.163.com/api/song/lyric?os=pc&id=$id&lv=-1&yv=-1",
                headers,
            ) ?: continue
            val root = JSONObject(raw)
            val yrc = root.optJSONObject("yrc")?.optString("lyric").orEmpty()
            if (yrc.isNotBlank()) {
                TtmlConverters.yrcToTtml(yrc, req.title, req.artist)?.let { return it }
            }
            if (lrcFallback == null) {
                val lrc = root.optJSONObject("lrc")?.optString("lyric").orEmpty()
                if (lrc.isNotBlank()) lrcFallback = TtmlConverters.lrcToTtml(lrc, req.title, req.artist)
            }
        }
        return lrcFallback
    }

    // 7. KuGou — KRC word-sync / LRC line-sync
    private fun fetchKuGou(req: ProviderLookupRequest): String? {
        val kw = "${req.artist} ${req.title}"
        val searchRaw = ProviderHttp.getText(
            "https://mobileservice.kugou.com/api/v3/search/song?format=json&keyword=${ProviderHttp.encode(kw)}&page=1&pagesize=8",
        ) ?: return null
        val songs = JSONObject(searchRaw).optJSONObject("data")?.optJSONArray("info") ?: return null
        val nt = ProviderMatch.normalize(req.title)

        data class SongCand(val artistRank: Int, val exactTitle: Int, val durDiff: Int, val dur: Int, val hash: String, val songName: String, val singerName: String)
        val matchedSongs = mutableListOf<SongCand>()
        for (i in 0 until songs.length()) {
            val s = songs.optJSONObject(i) ?: continue
            val songName = s.optString("songname")
            val singerName = s.optString("singername")
            val hash = s.optString("hash")
            if (hash.isBlank() || !ProviderMatch.sameTitle(songName, req.title)) continue
            if (hasVersionMismatch(songName, req.title)) continue
            val dur = s.optInt("duration", req.durationSec)
            if (!ProviderMatch.durationMatches(dur, req.durationSec, toleranceSec = 8)) continue
            val artistHit = ProviderMatch.sameArtist(singerName, req.artist)
            val exact = if (ProviderMatch.normalize(songName) == nt) 0 else 1
            val diff = if (req.durationSec > 0 && dur > 0) abs(dur - req.durationSec) else 0
            // Allow artist alias mismatch (e.g. "Kanye West" <-> "Ye (侃爷)") only for exact multi-word titles within ±2s.
            if (!artistHit && !(exact == 0 && diff <= 2 && nt.contains(' '))) continue
            matchedSongs.add(SongCand(if (artistHit) 0 else 1, exact, diff, dur, hash, songName, singerName))
        }
        matchedSongs.sortWith(compareBy({ it.artistRank }, { it.exactTitle }, { it.durDiff }))

        var lrcFallback: String? = null
        for (song in matchedSongs.take(2)) {
            val candKw = if (song.singerName.isNotBlank() && song.songName.isNotBlank()) {
                "${song.singerName} - ${song.songName}"
            } else {
                kw
            }
            val candRaw = ProviderHttp.getText(
                "https://krcs.kugou.com/search?ver=1&man=yes&client=mobi&keyword=${ProviderHttp.encode(candKw)}&duration=${song.dur * 1000}&hash=${song.hash}",
            ) ?: continue
            val candidates = JSONObject(candRaw).optJSONArray("candidates") ?: continue
            val scoredCands = mutableListOf<Triple<Int, Int, JSONObject>>()
            for (j in 0 until candidates.length()) {
                val c = candidates.optJSONObject(j) ?: continue
                if (c.optString("id").isBlank() || c.optString("accesskey").isBlank()) continue
                val cDur = c.optInt("duration", 0)
                val durDiff = if (req.durationSec > 0 && cDur > 0) abs(cDur - req.durationSec * 1000) else 0
                val score = c.optInt("score", 0)
                scoredCands.add(Triple(if (durDiff <= 4_000) 0 else 1, -score, c))
            }
            scoredCands.sortWith(compareBy({ it.first }, { it.second }))

            for ((_, _, cand) in scoredCands.take(3)) {
                val id = cand.optString("id")
                val access = cand.optString("accesskey")
                val krcRaw = ProviderHttp.getText(
                    "https://lyrics.kugou.com/download?ver=1&client=pc&id=$id&accesskey=$access&fmt=krc&charset=utf8",
                )
                val krcEncoded = krcRaw?.let { runCatching { JSONObject(it).optString("content") }.getOrNull() }.orEmpty()
                if (krcEncoded.isNotBlank()) {
                    TtmlConverters.decodeKrc(krcEncoded)?.let { krc ->
                        TtmlConverters.krcToTtml(krc, req.title, req.artist)
                    }?.let { return it }
                }
                if (lrcFallback == null) {
                    val lrcRaw = ProviderHttp.getText(
                        "https://lyrics.kugou.com/download?ver=1&client=pc&id=$id&accesskey=$access&fmt=lrc&charset=utf8",
                    )
                    val lrcEncoded = lrcRaw?.let { runCatching { JSONObject(it).optString("content") }.getOrNull() }.orEmpty()
                    if (lrcEncoded.isNotBlank()) {
                        val lrc = runCatching {
                            String(Base64.getDecoder().decode(lrcEncoded), Charsets.UTF_8)
                        }.getOrNull()
                        if (!lrc.isNullOrBlank()) {
                            lrcFallback = TtmlConverters.lrcToTtml(lrc, req.title, req.artist)
                        }
                    }
                }
            }
        }
        return lrcFallback
    }

    // 8. QQ Music — smartbox (with title fallback) + QRC 3DES-ECB decryption -> TTML
    private fun fetchQqMusic(req: ProviderLookupRequest): String? {
        val headers = mapOf("Referer" to "https://y.qq.com/")
        val queries = listOf("${req.artist} ${req.title}", req.title).distinct()
        val nt = ProviderMatch.normalize(req.title)
        val matched = mutableListOf<Triple<Int, Int, String>>()
        val seenMids = mutableSetOf<String>()
        for (query in queries) {
            val sbRaw = ProviderHttp.getText(
                "https://c.y.qq.com/splcloud/fcgi-bin/smartbox_new.fcg?key=${ProviderHttp.encode(query)}&format=json",
                headers,
            ) ?: continue
            val songItems = runCatching {
                JSONObject(sbRaw).optJSONObject("data")?.optJSONObject("song")?.optJSONArray("itemlist")
            }.getOrNull() ?: continue
            if (songItems.length() == 0) continue

            val mids = JSONArray()
            val types = JSONArray()
            for (i in 0 until songItems.length()) {
                val mid = songItems.optJSONObject(i)?.optString("mid").orEmpty()
                if (mid.isNotBlank() && seenMids.add(mid)) {
                    mids.put(mid)
                    types.put(0)
                }
            }
            if (mids.length() == 0) continue

            val detailsBody = JSONObject()
                .put("comm", JSONObject().put("ct", "19").put("cv", "1859").put("uin", "0"))
                .put(
                    "req_1",
                    JSONObject()
                        .put("module", "music.trackInfo.UniformRuleCtrl")
                        .put("method", "CgiGetTrackInfo")
                        .put("param", JSONObject().put("types", types).put("mids", mids)),
                )
                .toString()
            val detailsRaw = ProviderHttp.postJson("https://u.y.qq.com/cgi-bin/musicu.fcg", detailsBody, headers) ?: continue
            val tracks = JSONObject(detailsRaw)
                .optJSONObject("req_1")
                ?.optJSONObject("data")
                ?.optJSONArray("tracks")
                ?: continue

            for (i in 0 until tracks.length()) {
                val t = tracks.optJSONObject(i) ?: continue
                val name = t.optString("name")
                val mid = t.optString("mid")
                if (mid.isBlank() || !ProviderMatch.sameTitle(name, req.title)) continue
                if (hasVersionMismatch(name, req.title)) continue
                val dur = t.optInt("interval", 0)
                if (!ProviderMatch.durationMatches(dur, req.durationSec, toleranceSec = 8)) continue
                val singersArr = t.optJSONArray("singer")
                val singerStr = buildString {
                    if (singersArr != null) {
                        for (j in 0 until singersArr.length()) {
                            append(singersArr.optJSONObject(j)?.optString("name").orEmpty()).append(' ')
                        }
                    }
                }
                val artistHit = ProviderMatch.sameArtist(singerStr, req.artist)
                val exact = if (ProviderMatch.normalize(name) == nt) 0 else 1
                val diff = if (req.durationSec > 0 && dur > 0) abs(dur - req.durationSec) else 0
                // Allow artist alias mismatch (e.g. "Kanye West" <-> "Ye (侃爷)") only for exact multi-word titles within ±2s.
                if (!artistHit && !(exact == 0 && diff <= 2 && nt.contains(' '))) continue
                matched.add(Triple(if (artistHit) 0 else 1, exact * 100 + diff, mid))
            }
            if (matched.isNotEmpty()) break
        }
        if (matched.isEmpty()) return null
        matched.sortWith(compareBy({ it.first }, { it.second }))

        var lrcFallback: String? = null
        for ((_, _, mid) in matched.take(3)) {
            val qrcBody = """{"comm":{"ct":"19","cv":"1873","uin":"0"},"req":{"module":"music.musichallSong.PlayLyricInfo","method":"GetPlayLyricInfo","param":{"songMID":"$mid","qrc":1,"qrc_t":0,"trans":0,"roma":0,"crypt":1}}}"""
            val qrcRaw = ProviderHttp.postJson("https://u.y.qq.com/cgi-bin/musicu.fcg", qrcBody, headers)
            val encrypted = qrcRaw?.let {
                runCatching {
                    JSONObject(it).optJSONObject("req")?.optJSONObject("data")?.optString("lyric")
                }.getOrNull()
            }.orEmpty()
            if (encrypted.isNotBlank()) {
                val decoded = when {
                    encrypted.trim().startsWith("[") -> encrypted
                    encrypted.length > 64 -> QrcCodec.decrypt(encrypted)
                    else -> null
                }
                decoded?.let { QrcCodec.toTtml(it, req.title, req.artist) }?.let { return it }
            }

            if (lrcFallback == null) {
                val lrcRaw = ProviderHttp.getText(
                    "https://c.y.qq.com/lyric/fcgi-bin/fcg_query_lyric_new.fcg?songmid=$mid&format=json&nobase64=1",
                    headers,
                )
                var text = lrcRaw?.let { runCatching { JSONObject(it).optString("lyric") }.getOrNull() }.orEmpty()
                if (text.isNotBlank() && !text.trim().startsWith("[")) {
                    text = runCatching { String(Base64.getDecoder().decode(text), Charsets.UTF_8) }.getOrDefault(text)
                }
                if (text.isNotBlank()) {
                    lrcFallback = TtmlConverters.lrcToTtml(text, req.title, req.artist)
                }
            }
        }
        return lrcFallback
    }

    // 9. Kuwo — LRCX word-sync / LRC line-sync (opt-in, off by default)
    private fun fetchKuwo(req: ProviderLookupRequest): String? {
        val headers = mapOf("Referer" to "https://www.kuwo.cn/")
        val url = "https://search.kuwo.cn/r.s" +
            "?all=${ProviderHttp.encode("${req.artist} ${req.title}")}" +
            "&ft=music&client=kt&cluster=0&pn=0&rn=8&rformat=json&encoding=utf8" +
            "&vipver=1&strategy=2012&mobi=1&issubtitle=1&show_copyright_off=1"
        val raw = ProviderHttp.getText(url, headers) ?: return null
        // Try strict JSON first so apostrophes inside titles ("I've", "Don't") stay intact.
        val abslist = runCatching { JSONObject(raw).optJSONArray("abslist") }.getOrNull()
            ?: runCatching { JSONObject(raw.replace("'", "\"")).optJSONArray("abslist") }.getOrNull()
            ?: return null

        val nt = ProviderMatch.normalize(req.title)
        val matched = mutableListOf<Triple<Int, Int, String>>()
        for (i in 0 until abslist.length()) {
            val item = abslist.optJSONObject(i) ?: continue
            val name = item.optString("SONGNAME").ifBlank { item.optString("NAME") }.replace("&nbsp;", " ")
            val artist = item.optString("ARTIST").replace("&nbsp;", " ")
            val dur = item.optString("DURATION").toIntOrNull() ?: 0
            val rawRid = item.optString("MUSICRID").ifBlank { item.optString("DC_TARGETID") }
            if (rawRid.isBlank()) continue
            if (!ProviderMatch.sameTitle(name, req.title)) continue
            if (hasVersionMismatch(name, req.title)) continue
            if (!ProviderMatch.durationMatches(dur, req.durationSec, toleranceSec = 6)) continue
            val artistHit = ProviderMatch.sameArtist(artist, req.artist)
            val exact = if (ProviderMatch.normalize(name) == nt) 0 else 1
            val diff = if (req.durationSec > 0 && dur > 0) abs(dur - req.durationSec) else 0
            // Allow artist alias mismatch (e.g. "Kanye West" <-> "Ye") only for exact multi-word titles within ±2s.
            if (!artistHit && !(exact == 0 && diff <= 2 && nt.contains(' '))) continue
            matched.add(Triple(if (artistHit) 0 else 1, exact * 100 + diff, rawRid))
        }
        matched.sortWith(compareBy({ it.first }, { it.second }))

        var fallback: String? = null
        for ((_, _, rawRid) in matched.take(3)) {

            val rid = if (rawRid.startsWith("MUSIC_")) rawRid else "MUSIC_$rawRid"
            val params = "user=12345,web,web,web&requester=localhost&req=1&rid=$rid&lrcx=1".toByteArray(Charsets.US_ASCII)
            val query = Base64.getEncoder().encodeToString(TtmlConverters.kuwoXor(params))
            val bytes = ProviderHttp.getBytes("https://newlyric.kuwo.cn/newlyric.lrc?$query", headers) ?: continue
            val split = findCrlfCrlf(bytes)
            if (split < 0) continue
            val header = String(bytes, 0, split, Charsets.US_ASCII)
            if (!header.startsWith("tp=content")) continue

            val inflated = runCatching {
                InflaterInputStream(ByteArrayInputStream(bytes.copyOfRange(split + 4, bytes.size))).use { it.readBytes() }
            }.getOrNull() ?: continue
            val decoded = runCatching { TtmlConverters.decodeKuwoText(inflated) }.getOrNull() ?: continue
            TtmlConverters.kuwoLrcxToKrc(decoded)?.let { krc ->
                TtmlConverters.krcToTtml(krc, req.title, req.artist)
            }?.let { return it }
            if (fallback == null) fallback = TtmlConverters.lrcToTtml(decoded, req.title, req.artist)
        }
        return fallback
    }

    // 10. LRCLIB — Word / Line Lyricsfile YAML first, then LRC fallback (plain lyrics disallowed)
    private val lrclibLineStartRegex = Regex("""(?m)^- text:""")
    private val lrclibEndMsRegex = Regex("""(?m)^\s+end_ms:""")
    private val albumParenRegex = Regex("""\s*[\(\[][^)\]]*[\)\]]\s*""")

    private fun hasPerWordEndMs(yaml: String): Boolean {
        if (!yaml.contains("words:")) return false
        val lineCount = lrclibLineStartRegex.findAll(yaml).count()
        val endCount = lrclibEndMsRegex.findAll(yaml).count()
        return endCount > lineCount + 2
    }

    private fun fetchLrclib(req: ProviderLookupRequest): String? {
        val headers = mapOf("User-Agent" to "Lyrq/1.0 (Android; com.lyrq.app)")

        fun parseCandidate(root: JSONObject): String? {
            if (!root.isNull("lyricsfile")) {
                val yaml = root.optString("lyricsfile")
                if (yaml.isNotBlank()) {
                    TtmlConverters.lyricsfileToTtml(yaml, req.title, req.artist)?.let { return it }
                }
            }
            if (!root.isNull("syncedLyrics")) {
                val synced = root.optString("syncedLyrics")
                if (synced.isNotBlank()) {
                    return TtmlConverters.lrcToTtml(synced, req.title, req.artist)
                }
            }
            return null
        }

        fun getByAlbum(album: String?): JSONObject? {
            val url = buildString {
                append("https://lrclib.net/api/get")
                append("?artist_name=").append(ProviderHttp.encode(req.artist))
                append("&track_name=").append(ProviderHttp.encode(req.title))
                if (!album.isNullOrBlank()) append("&album_name=").append(ProviderHttp.encode(album))
                if (req.durationSec > 0) append("&duration=").append(req.durationSec)
            }
            return ProviderHttp.getText(url, headers)
                ?.let { runCatching { JSONObject(it) }.getOrNull() }
        }

        var bestFallbackTtml: String? = null
        val cleanedAlbum = req.album?.replace(albumParenRegex, " ")?.trim()?.takeIf { it.isNotEmpty() }
        val albumsToTry = listOfNotNull(req.album, cleanedAlbum?.takeIf { it != req.album })
        for (alb in albumsToTry.ifEmpty { listOf(null) }) {
            val root = getByAlbum(alb) ?: continue
            val lf = if (!root.isNull("lyricsfile")) root.optString("lyricsfile") else ""
            if (hasPerWordEndMs(lf)) {
                parseCandidate(root)?.let { return it }
            }
            if (bestFallbackTtml == null) {
                bestFallbackTtml = parseCandidate(root)
            }
        }

        // Search fallback prefers true per-word end_ms > word-start YAML > line YAML > LRC.
        val searchUrl = "https://lrclib.net/api/search" +
            "?track_name=${ProviderHttp.encode(req.title)}" +
            "&artist_name=${ProviderHttp.encode(req.artist)}"
        val arrRaw = ProviderHttp.getText(searchUrl, headers) ?: return bestFallbackTtml
        val hits = runCatching { JSONArray(arrRaw) }.getOrNull() ?: return bestFallbackTtml
        val ranked = mutableListOf<Triple<Int, Int, Pair<Double, JSONObject>>>()
        for (i in 0 until hits.length()) {
            val h = hits.optJSONObject(i) ?: continue
            val t = h.optString("trackName").ifBlank { h.optString("name") }
            val a = h.optString("artistName")
            if (!ProviderMatch.sameTitle(t, req.title) || !ProviderMatch.sameArtist(a, req.artist)) continue
            if (hasVersionMismatch(t, req.title)) continue
            val dur = h.optDouble("duration", 0.0)
            if (req.durationSec > 0 && dur > 0.0 && abs(dur - req.durationSec) > 6.0) continue
            val diff = if (req.durationSec > 0 && dur > 0.0) abs(dur - req.durationSec) else 0.0
            val lf = if (!h.isNull("lyricsfile")) h.optString("lyricsfile") else ""
            val hasSynced = !h.isNull("syncedLyrics") && h.optString("syncedLyrics").isNotBlank()
            val tier = when {
                hasPerWordEndMs(lf) -> 0
                lf.contains("words:") -> 1
                lf.isNotBlank() -> 2
                hasSynced -> 3
                else -> continue // Never accept plain-only results.
            }
            val albScore = if (!cleanedAlbum.isNullOrBlank() &&
                ProviderMatch.sameTitle(h.optString("albumName"), cleanedAlbum)
            ) 0 else 1
            ranked.add(Triple(tier, albScore, diff to h))
        }
        ranked.sortWith(compareBy({ it.first }, { it.second }, { it.third.first }))
        for ((tier, _, pair) in ranked.take(3)) {
            if (tier > 0 && bestFallbackTtml != null) break
            parseCandidate(pair.second)?.let { return it }
        }
        return bestFallbackTtml
    }

    private fun findCrlfCrlf(bytes: ByteArray): Int {
        for (i in 0..bytes.size - 4) {
            if (bytes[i] == '\r'.code.toByte() &&
                bytes[i + 1] == '\n'.code.toByte() &&
                bytes[i + 2] == '\r'.code.toByte() &&
                bytes[i + 3] == '\n'.code.toByte()
            ) return i
        }
        return -1
    }
}
