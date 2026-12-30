package com.lyrq.player.data.sources

import com.lyrq.player.core.AddonManifest
import com.lyrq.player.core.SearchFilter
import com.lyrq.player.core.SearchResult
import com.lyrq.player.core.StreamInfo
import com.lyrq.player.core.Track
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.Locale
import kotlin.math.abs

data class AddonHealth(
    val manifest: AddonManifest,
    val latencyMs: Long,
)

/**
 * BitChord-compatible addon client (`GET /manifest.json`, `/search`, `/stream`).
 * Never hardcodes third-party proxy URLs; users supply their own addon URLs.
 */
class AddonClient(
    val manifest: AddonManifest,
) : MusicSource {
    override val sourceId: String get() = manifest.id
    override val displayName: String get() = manifest.name

    override suspend fun search(query: String, filter: SearchFilter): SearchResult =
        withContext(Dispatchers.IO) {
            if (!manifest.supportsSearch || query.isBlank()) return@withContext SearchResult()
            val encoded = URLEncoder.encode(query.trim(), "UTF-8")
            val url = joinUrl(manifest.baseUrl, manifest.searchPath) + "?q=$encoded"
            val resp = runCatching { HttpUtil.get(url) }.getOrNull() ?: return@withContext SearchResult()
            if (!resp.isOk) return@withContext SearchResult()
            val tracks = parseSearchTracks(resp.body, manifest)
            SearchResult(tracks = tracks)
        }

    override suspend fun resolveStream(track: Track): StreamInfo? = withContext(Dispatchers.IO) {
        if (!manifest.supportsStream) return@withContext null

        // Direct stream already supplied by this addon
        if (track.sourceId == manifest.id && !track.streamUrl.isNullOrBlank()) {
            return@withContext StreamInfo(
                url = resolveRelativeUrl(manifest.baseUrl, track.streamUrl),
                sourceId = manifest.id,
                sourceName = manifest.name,
            )
        }

        // Cross-source resolution: search this addon and enforce strict match scoring
        if (track.sourceId != manifest.id) {
            val query = "${track.title} ${track.artist}".trim()
            val candidates = search(query, SearchFilter.SONGS).tracks
            val best = candidates
                .map { it to scoreMatch(track, it) }
                .filter { it.second >= MIN_MATCH_SCORE }
                .maxByOrNull { it.second }
                ?.first
                ?: return@withContext null

            return@withContext buildStreamFromTrack(best)
        }

        buildStreamFromTrack(track)
    }

    private fun buildStreamFromTrack(track: Track): StreamInfo? {
        val rawUrl = track.streamUrl
            ?.takeIf { it.isNotBlank() }
            ?: run {
                val base = joinUrl(manifest.baseUrl, manifest.streamPath)
                val encodedId = URLEncoder.encode(track.id, "UTF-8")
                // Probe JSON metadata response if the addon returns one; otherwise treat as direct stream URL.
                val candidateUrl = if (base.endsWith("/")) "$base$encodedId" else "$base/$encodedId"
                val resp = runCatching {
                    HttpUtil.get(candidateUrl, headers = mapOf("Accept" to "application/json"), readTimeoutMs = 8_000)
                }.getOrNull()
                if (resp != null && resp.isOk && resp.contentType.contains("json", ignoreCase = true)) {
                    return parseStreamInfo(resp.body, manifest)
                }
                return StreamInfo(
                    url = candidateUrl,
                    sourceId = manifest.id,
                    sourceName = manifest.name,
                )
            }
        return StreamInfo(
            url = resolveRelativeUrl(manifest.baseUrl, rawUrl),
            mimeType = guessMimeFromUrl(rawUrl),
            isLossless = rawUrl.contains(".flac", ignoreCase = true) || rawUrl.contains(".alac", ignoreCase = true),
            sourceId = manifest.id,
            sourceName = manifest.name,
        )
    }

    companion object {
        const val MIN_MATCH_SCORE = 0.72

        private val VERSION_TAG_REGEX = Regex("""\s*[\(\[]\s*(?:official\s*(?:audio|video|music\s*video|lyric\s*video)|lyrics?|visualizer|hd|4k|audio)\s*[\)\]]""", RegexOption.IGNORE_CASE)
        private val FEAT_REGEX = Regex("""\s*[\(\[]?\s*(?:feat\.?|ft\.?|featuring)\s+[^\)\]]*[\)\]]?""", RegexOption.IGNORE_CASE)
        private val VARIANT_WORDS = listOf("live", "remix", "acoustic", "instrumental", "karaoke", "cover", "sped up", "slowed", "nightcore", "demo")
        private val NON_ALNUM_REGEX = Regex("""[^a-z0-9\s]+""")
        private val MULTI_SPACE_REGEX = Regex("""\s+""")

        fun normalizeBaseUrl(rawInput: String): String {
            var url = rawInput.trim()
            if (url.isBlank()) return ""
            if (!url.startsWith("http://", ignoreCase = true) && !url.startsWith("https://", ignoreCase = true)) {
                url = "https://$url"
            }
            url = url.substringBefore('?').substringBefore('#').trimEnd('/')
            if (url.endsWith("/manifest.json", ignoreCase = true)) {
                url = url.dropLast("/manifest.json".length).trimEnd('/')
            }
            return url
        }

        fun joinUrl(baseUrl: String, path: String): String {
            val cleanBase = baseUrl.trimEnd('/')
            val cleanPath = if (path.startsWith("/")) path else "/$path"
            return "$cleanBase$cleanPath"
        }

        fun resolveRelativeUrl(baseUrl: String, urlOrPath: String): String {
            val trimmed = urlOrPath.trim()
            return if (trimmed.startsWith("http://", ignoreCase = true) || trimmed.startsWith("https://", ignoreCase = true)) {
                trimmed
            } else {
                joinUrl(baseUrl, trimmed)
            }
        }

        fun parseManifest(jsonText: String, baseUrl: String): AddonManifest {
            val obj = JSONObject(jsonText)
            val id = obj.optString("id").trim().ifBlank {
                "addon_" + baseUrl.lowercase(Locale.ROOT).replace(Regex("""[^a-z0-9]+"""), "_").trim('_')
            }
            val name = obj.optString("name").trim().ifBlank { id }
            val version = obj.optString("version").trim().ifBlank { "1.0.0" }
            val description = obj.optString("description").trim()
            val supportsAuth = obj.has("bitchordAuth") && !obj.isNull("bitchordAuth") && obj.opt("bitchordAuth") != false

            val endpoints = obj.optJSONObject("endpoints")
            val searchPath = endpoints?.optString("search")?.takeIf { it.isNotBlank() }
                ?: obj.optString("searchEndpoint").takeIf { it.isNotBlank() }
                ?: "/search"
            val streamPath = endpoints?.optString("stream")?.takeIf { it.isNotBlank() }
                ?: obj.optString("streamEndpoint").takeIf { it.isNotBlank() }
                ?: "/stream"

            val resources = obj.optJSONArray("resources")
            val capabilities = obj.optJSONArray("capabilities")
            val declared = buildSet {
                resources?.let { for (i in 0 until it.length()) add(it.optString(i).lowercase(Locale.ROOT)) }
                capabilities?.let { for (i in 0 until it.length()) add(it.optString(i).lowercase(Locale.ROOT)) }
            }
            val supportsSearch = if (declared.isEmpty()) true else declared.any { "search" in it }
            val supportsStream = if (declared.isEmpty()) true else declared.any { "stream" in it || "audio" in it }

            return AddonManifest(
                id = id,
                name = name,
                version = version,
                baseUrl = normalizeBaseUrl(baseUrl),
                description = description,
                searchPath = searchPath,
                streamPath = streamPath,
                supportsSearch = supportsSearch,
                supportsStream = supportsStream,
                supportsAuth = supportsAuth,
            )
        }

        fun parseSearchTracks(jsonText: String, manifest: AddonManifest): List<Track> {
            val trimmed = jsonText.trim()
            if (trimmed.isEmpty()) return emptyList()
            val array = if (trimmed.startsWith("[")) {
                JSONArray(trimmed)
            } else {
                val obj = JSONObject(trimmed)
                obj.optJSONArray("tracks")
                    ?: obj.optJSONArray("results")
                    ?: obj.optJSONArray("items")
                    ?: obj.optJSONArray("songs")
                    ?: obj.optJSONObject("data")?.let { d ->
                        d.optJSONArray("tracks") ?: d.optJSONArray("results") ?: d.optJSONArray("items")
                    }
                    ?: obj.optJSONArray("data")
                    ?: return emptyList()
            }

            val out = ArrayList<Track>(array.length())
            for (i in 0 until array.length()) {
                val item = array.optJSONObject(i) ?: continue
                val id = item.optString("id")
                    .ifBlank { item.optString("trackId") }
                    .ifBlank { item.optString("key") }
                    .trim()
                val title = item.optString("title").ifBlank { item.optString("name") }.trim()
                if (title.isEmpty()) continue
                val artist = extractArtistString(item)
                val album = when (val raw = item.opt("album")) {
                    is JSONObject -> raw.optString("title").ifBlank { raw.optString("name") }
                    is String -> raw
                    else -> item.optString("albumName")
                }.trim()
                val durationMs = extractDurationMs(item)
                val artwork = item.optString("artworkUrl")
                    .ifBlank { item.optString("artwork") }
                    .ifBlank { item.optString("cover") }
                    .ifBlank { item.optString("coverUrl") }
                    .ifBlank { item.optString("thumbnail") }
                    .trim()
                    .takeIf { it.isNotEmpty() }
                    ?.let { resolveRelativeUrl(manifest.baseUrl, it) }
                val streamUrl = item.optString("streamUrl")
                    .ifBlank { item.optString("url") }
                    .trim()
                    .takeIf { it.isNotEmpty() }
                    ?.let { resolveRelativeUrl(manifest.baseUrl, it) }
                val resolvedId = id.ifBlank { "$title|$artist" }
                out.add(
                    Track(
                        id = resolvedId,
                        title = title,
                        artist = artist,
                        album = album,
                        durationMs = durationMs,
                        artworkUrl = artwork,
                        explicit = item.optBoolean("explicit", false),
                        sourceId = manifest.id,
                        streamUrl = streamUrl,
                    ),
                )
            }
            return out
        }

        fun parseStreamInfo(jsonText: String, manifest: AddonManifest): StreamInfo? {
            val obj = runCatching { JSONObject(jsonText) }.getOrNull() ?: return null
            val url = obj.optString("url")
                .ifBlank { obj.optString("streamUrl") }
                .ifBlank { obj.optJSONObject("data")?.optString("url").orEmpty() }
                .trim()
            if (url.isEmpty()) return null
            val mime = obj.optString("mimeType").ifBlank { obj.optString("mime") }.ifBlank { guessMimeFromUrl(url) }
            val bitrate = obj.optInt("bitrateKbps", obj.optInt("bitrate", 0)).let {
                if (it > 10_000) it / 1000 else it
            }
            val sampleRate = obj.optInt("sampleRateHz", obj.optInt("sampleRate", 0))
            val bitDepth = obj.optInt("bitDepth", 0)
            val lossless = obj.optBoolean("isLossless", obj.optBoolean("lossless", false)) ||
                mime.contains("flac", ignoreCase = true) ||
                mime.contains("alac", ignoreCase = true)
            val headersMap = mutableMapOf<String, String>()
            obj.optJSONObject("headers")?.let { h ->
                val keys = h.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    headersMap[k] = h.optString(k)
                }
            }
            return StreamInfo(
                url = resolveRelativeUrl(manifest.baseUrl, url),
                mimeType = mime,
                bitrateKbps = bitrate,
                sampleRateHz = sampleRate,
                bitDepth = bitDepth,
                isLossless = lossless,
                sourceId = manifest.id,
                sourceName = manifest.name,
                headers = headersMap,
            )
        }

        fun scoreMatch(target: Track, candidate: Track): Double {
            val normTargetTitle = normalizeTitle(target.title)
            val normCandTitle = normalizeTitle(candidate.title)
            if (normTargetTitle.isEmpty() || normCandTitle.isEmpty()) return 0.0

            val titleScore = tokenJaccard(normTargetTitle, normCandTitle).let { j ->
                when {
                    normTargetTitle == normCandTitle -> 1.0
                    normCandTitle.contains(normTargetTitle) || normTargetTitle.contains(normCandTitle) -> maxOf(j, 0.86)
                    else -> j
                }
            }
            if (titleScore < 0.5) return 0.0

            val targetArtists = normalizeText(target.artist)
            val candArtists = normalizeText(candidate.artist)
            val artistScore = if (targetArtists.isEmpty() || candArtists.isEmpty()) {
                0.5
            } else {
                val overlap = tokenJaccard(targetArtists, candArtists)
                if (candArtists.contains(targetArtists) || targetArtists.contains(candArtists)) {
                    maxOf(overlap, 0.92)
                } else {
                    overlap
                }
            }

            var score = titleScore * 0.62 + artistScore * 0.38

            // Penalize variant mismatches (live / remix / acoustic / instrumental / slowed, etc.)
            val rawTargetLower = target.title.lowercase(Locale.ROOT)
            val rawCandLower = candidate.title.lowercase(Locale.ROOT)
            for (word in VARIANT_WORDS) {
                val inTarget = word in rawTargetLower
                val inCand = word in rawCandLower
                if (inTarget != inCand) {
                    score -= 0.30
                    break
                }
            }

            // Duration check when both tracks know their length
            if (target.durationMs > 10_000L && candidate.durationMs > 10_000L) {
                val diffMs = abs(target.durationMs - candidate.durationMs)
                score += when {
                    diffMs <= 2_000L -> 0.05
                    diffMs <= 5_000L -> 0.0
                    diffMs <= 12_000L -> -0.18
                    else -> -0.45
                }
            }
            return score.coerceIn(0.0, 1.0)
        }

        suspend fun healthCheck(rawUrl: String): Result<AddonHealth> = withContext(Dispatchers.IO) {
            runCatching {
                val base = normalizeBaseUrl(rawUrl)
                require(base.isNotBlank()) { "Invalid addon URL" }
                val manifestUrl = "$base/manifest.json"
                val start = System.currentTimeMillis()
                val resp = HttpUtil.get(manifestUrl, connectTimeoutMs = 8_000, readTimeoutMs = 8_000)
                val latency = (System.currentTimeMillis() - start).coerceAtLeast(1L)
                if (!resp.isOk) {
                    error("HTTP ${resp.code} from $manifestUrl")
                }
                AddonHealth(
                    manifest = parseManifest(resp.body, base),
                    latencyMs = latency,
                )
            }
        }

        private fun extractArtistString(item: JSONObject): String {
            return when (val raw = item.opt("artist") ?: item.opt("artists")) {
                is String -> raw.trim()
                is JSONArray -> buildList {
                    for (i in 0 until raw.length()) {
                        val el = raw.opt(i)
                        val name = when (el) {
                            is String -> el
                            is JSONObject -> el.optString("name").ifBlank { el.optString("title") }
                            else -> ""
                        }.trim()
                        if (name.isNotEmpty()) add(name)
                    }
                }.joinToString(", ")
                is JSONObject -> raw.optString("name").ifBlank { raw.optString("title") }.trim()
                else -> item.optString("artistName").trim()
            }
        }

        private fun extractDurationMs(item: JSONObject): Long {
            val ms = item.optLong("durationMs", item.optLong("duration_ms", -1L))
            if (ms > 0L) return ms
            val sec = item.optDouble("duration", -1.0)
            if (sec > 0.0) {
                return if (sec > 10_000.0) sec.toLong() else (sec * 1000.0).toLong()
            }
            return 0L
        }

        private fun guessMimeFromUrl(url: String): String {
            val lower = url.substringBefore('?').lowercase(Locale.ROOT)
            return when {
                lower.endsWith(".flac") -> "audio/flac"
                lower.endsWith(".m4a") || lower.endsWith(".mp4") -> "audio/mp4"
                lower.endsWith(".opus") || lower.endsWith(".webm") -> "audio/webm"
                lower.endsWith(".ogg") -> "audio/ogg"
                lower.endsWith(".wav") -> "audio/wav"
                lower.contains(".m3u8") -> "application/x-mpegURL"
                else -> "audio/mpeg"
            }
        }

        private fun normalizeTitle(raw: String): String {
            val stripped = raw
                .replace(VERSION_TAG_REGEX, " ")
                .replace(FEAT_REGEX, " ")
            return normalizeText(stripped)
        }

        private fun normalizeText(raw: String): String =
            raw.lowercase(Locale.ROOT)
                .replace('&', ' ')
                .replace(NON_ALNUM_REGEX, " ")
                .replace(MULTI_SPACE_REGEX, " ")
                .trim()

        private fun tokenJaccard(a: String, b: String): Double {
            val ta = a.split(' ').filter { it.isNotEmpty() }.toSet()
            val tb = b.split(' ').filter { it.isNotEmpty() }.toSet()
            if (ta.isEmpty() || tb.isEmpty()) return 0.0
            val inter = ta.count { it in tb }.toDouble()
            return inter / (ta.size + tb.size - inter).toDouble()
        }
    }
}
