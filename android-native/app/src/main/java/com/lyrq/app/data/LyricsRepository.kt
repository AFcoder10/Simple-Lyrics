package com.lyrq.app.data

import android.content.Context
import android.util.Log
import com.lyrq.app.core.LyricsData
import com.lyrq.app.core.LyricsTimingType
import com.lyrq.app.core.MediaState
import com.lyrq.app.data.providers.LyricsProviderCatalog
import com.lyrq.app.data.providers.LyricsProviders
import com.lyrq.app.data.providers.ProviderLookupRequest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.text.Normalizer
import java.util.Locale

/**
 * Fetches TTML lyrics using the user's ordered fallback provider list
 * (top-to-bottom: tries each enabled source until one returns valid lyrics),
 * with in-memory LRU + disk caching.
 */
object LyricsRepository {
    private const val TAG = "LyricsRepository"
    private const val API_URL = "https://bareminimum-lyrics.vercel.app/api/v1/lyrics"
    private const val MIN_BAREMINIMUM_SCORE = 0.85
    private const val TIMEOUT_MS = 12_000
    private const val MAX_MEMORY_ENTRIES = 100

    private fun deviceStorefront(): String =
        Locale.getDefault().country.lowercase(Locale.ROOT).takeIf { it.length == 2 } ?: "us"

    private val memoryCache = object : LinkedHashMap<String, String>(MAX_MEMORY_ENTRIES, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String>?): Boolean =
            size > MAX_MEMORY_ENTRIES
    }
    private val memoryProviderCache = object : LinkedHashMap<String, String>(MAX_MEMORY_ENTRIES, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String>?): Boolean =
            size > MAX_MEMORY_ENTRIES
    }

    private val junkTailRegex = Regex(
        """^(?:remaster(?:ed|ing)?\b.*|\d{4}\s*remaster(?:ed)?\b.*|mono\b.*|stereo\b.*|(?:single|album|radio|extended|club|original)\s+(?:version|edit)\b.*|deluxe\b.*|anniversary\b.*|expanded\b.*|edition\b.*|re-?issue\b.*|official\s+(?:music\s+)?video\b.*|lyric\s+video\b.*|music\s+video\b.*|visuali[sz]er\b.*|remix(?:ed)?\b.*)$""",
        RegexOption.IGNORE_CASE,
    )
    private val parenRegex = Regex("""\([^)]*\)|\[[^]]*]""")
    private val featRegex = Regex("""\b(feat|ft|featuring)\.?\b.*""", RegexOption.IGNORE_CASE)
    private val artistSplitRegex = Regex("""\s*(,|&|\band\b|/|x)\s*""", RegexOption.IGNORE_CASE)
    private val diacriticsRegex = Regex("""\p{Mn}+""")

    private fun timingRank(type: LyricsTimingType): Int = when (type) {
        LyricsTimingType.WORD -> 3
        LyricsTimingType.LINE -> 2
        LyricsTimingType.NONE -> 1
    }

    suspend fun fetchLyrics(
        context: Context,
        songName: String,
        artistName: String,
        albumName: String? = null,
        durationMs: Long? = null,
        isrc: String? = null,
        explicit: Boolean? = null,
        onLyricsUpdate: (suspend (LyricsData) -> Unit)? = null,
    ): LyricsData {
        val rawSong = songName.trim()
        val rawArtist = artistName.trim()
        if (rawSong.isEmpty() || rawSong == MediaState.NO_MEDIA_TITLE) {
            return LyricsData.Empty
        }

        val cacheKey = CacheManager.makeKey(rawSong, rawArtist)
        var bestData: LyricsData? = null
        var bestRank = 0

        val cachedTtml = synchronized(memoryCache) { memoryCache[cacheKey] }
            ?: CacheManager.readLyrics(context, cacheKey)

        if (!cachedTtml.isNullOrEmpty()) {
            val cachedProvider = synchronized(memoryProviderCache) { memoryProviderCache[cacheKey] }
                ?: CacheManager.readLyricsProvider(context, cacheKey)
            val isPinned = CacheManager.isLyricsPinned(context, cacheKey)
            synchronized(memoryCache) { memoryCache[cacheKey] = cachedTtml }
            if (cachedProvider != null) {
                synchronized(memoryProviderCache) { memoryProviderCache[cacheKey] = cachedProvider }
            }
            val parsed = withContext(Dispatchers.Default) {
                TtmlParser.parse(cachedTtml).copy(sourceProvider = cachedProvider)
            }
            if (!parsed.isEmpty) {
                bestData = parsed
                bestRank = timingRank(parsed.timingType)
                onLyricsUpdate?.invoke(parsed)
                // Return immediately if user manually pinned these lyrics or they're already WORD-synced.
                if (isPinned || parsed.timingType == LyricsTimingType.WORD) {
                    return parsed
                }
                Log.d(TAG, "Cached lyrics are ${parsed.timingType}; searching providers for a better timing type...")
            }
        }

        val queries = buildQueries(rawSong, rawArtist)
        if (queries.isEmpty()) return bestData ?: LyricsData.Empty

        val artHints = CacheManager.readArtwork(context, cacheKey)
        val validAlbum = albumName?.trim()?.takeIf { it.isNotEmpty() } ?: artHints?.matchedAlbum
        val validDur = durationMs?.takeIf { it in 1_000L..36_000_000L }?.toInt() ?: artHints?.durationMs
        val validDurSec = (validDur ?: 0) / 1_000
        val validIsrc = isrc?.trim()?.takeIf { it.isNotEmpty() } ?: artHints?.isrc

        val disabled = SettingsStore.disabledProviders.value
        val activeOrder = SettingsStore.providerOrder.value.filter { it !in disabled }

        for (providerId in activeOrder) {
            val ttml: String? = if (providerId == "bareminimum") {
                var found: String? = null
                for ((qSong, qArtist) in queries) {
                    val (res, abort) = postLyrics(context, cacheKey, qSong, qArtist, validAlbum, validDur, validIsrc, explicit)
                    if (res != null) {
                        found = res
                        break
                    }
                    if (abort) break
                }
                found
            } else {
                var found: String? = null
                for ((qSong, qArtist) in queries.take(2)) {
                    val req = ProviderLookupRequest(
                        title = qSong,
                        artist = qArtist,
                        album = validAlbum,
                        durationSec = validDurSec,
                    )
                    val res = withContext(Dispatchers.IO) {
                        LyricsProviders.fetchTtml(providerId, req)
                    }
                    if (!res.isNullOrBlank()) {
                        found = res
                        break
                    }
                }
                found
            }

            if (ttml != null) {
                val providerLabel = LyricsProviderCatalog.metaOf(providerId)?.displayName ?: providerId
                val parsed = withContext(Dispatchers.Default) {
                    TtmlParser.parse(ttml).copy(sourceProvider = providerLabel)
                }
                if (!parsed.isEmpty) {
                    val rank = timingRank(parsed.timingType)
                    if (rank > bestRank) {
                        Log.d(
                            TAG,
                            "Upgrade from provider=$providerId for '$rawSong' - '$rawArtist' (${parsed.timingType}, ${parsed.lines.size} lines)",
                        )
                        bestData = parsed
                        bestRank = rank
                        synchronized(memoryCache) { memoryCache[cacheKey] = ttml }
                        synchronized(memoryProviderCache) { memoryProviderCache[cacheKey] = providerLabel }
                        CacheManager.writeLyrics(context, cacheKey, ttml, rawSong, rawArtist, providerLabel)
                        onLyricsUpdate?.invoke(parsed)
                        if (parsed.timingType == LyricsTimingType.WORD) {
                            return parsed
                        }
                    }
                }
            }
        }

        if (bestData != null) return bestData
        Log.d(TAG, "All enabled providers missed for '$rawSong' - '$rawArtist'")
        return LyricsData.Empty
    }

    /**
     * Fetches lyrics strictly from a single user-selected [providerId] and pins
     * them in memory + disk cache so the choice sticks for this song.
     */
    suspend fun fetchFromProvider(
        context: Context,
        songName: String,
        artistName: String,
        providerId: String,
        albumName: String? = null,
        durationMs: Long? = null,
        isrc: String? = null,
        explicit: Boolean? = null,
    ): LyricsData? {
        val rawSong = songName.trim()
        val rawArtist = artistName.trim()
        if (rawSong.isEmpty() || rawSong == MediaState.NO_MEDIA_TITLE) return null

        val queries = buildQueries(rawSong, rawArtist)
        if (queries.isEmpty()) return null

        val cacheKey = CacheManager.makeKey(rawSong, rawArtist)
        val artHints = CacheManager.readArtwork(context, cacheKey)
        val validAlbum = albumName?.trim()?.takeIf { it.isNotEmpty() } ?: artHints?.matchedAlbum
        val validDur = durationMs?.takeIf { it in 1_000L..36_000_000L }?.toInt() ?: artHints?.durationMs
        val validDurSec = (validDur ?: 0) / 1_000
        val validIsrc = isrc?.trim()?.takeIf { it.isNotEmpty() } ?: artHints?.isrc

        val ttml: String? = if (providerId == "bareminimum") {
            var found: String? = null
            for ((qSong, qArtist) in queries) {
                val (res, abort) = postLyrics(context, cacheKey, qSong, qArtist, validAlbum, validDur, validIsrc, explicit)
                if (res != null) {
                    found = res
                    break
                }
                if (abort) break
            }
            found
        } else {
            var found: String? = null
            for ((qSong, qArtist) in queries.take(2)) {
                val req = ProviderLookupRequest(
                    title = qSong,
                    artist = qArtist,
                    album = validAlbum,
                    durationSec = validDurSec,
                )
                val res = withContext(Dispatchers.IO) {
                    LyricsProviders.fetchTtml(providerId, req)
                }
                if (!res.isNullOrBlank()) {
                    found = res
                    break
                }
            }
            found
        }

        if (ttml.isNullOrBlank()) return null
        val providerLabel = LyricsProviderCatalog.metaOf(providerId)?.displayName ?: providerId
        val parsed = withContext(Dispatchers.Default) {
            TtmlParser.parse(ttml).copy(sourceProvider = providerLabel)
        }
        if (parsed.isEmpty) return null

        val cacheKey = CacheManager.makeKey(rawSong, rawArtist)
        synchronized(memoryCache) { memoryCache[cacheKey] = ttml }
        synchronized(memoryProviderCache) { memoryProviderCache[cacheKey] = providerLabel }
        CacheManager.writeLyrics(context, cacheKey, ttml, rawSong, rawArtist, providerLabel, pinned = true)
        return parsed
    }

    suspend fun clearSongLyricsAndPin(
        context: Context,
        songName: String,
        artistName: String,
    ) {
        val cacheKey = CacheManager.makeKey(songName.trim(), artistName.trim())
        synchronized(memoryCache) { memoryCache.remove(cacheKey) }
        synchronized(memoryProviderCache) { memoryProviderCache.remove(cacheKey) }
        CacheManager.unpinAndClearLyrics(context, cacheKey)
    }

    fun clearMemoryCache() {
        synchronized(memoryCache) { memoryCache.clear() }
        synchronized(memoryProviderCache) { memoryProviderCache.clear() }
    }

    private fun buildQueries(rawSong: String, rawArtist: String): List<Pair<String, String>> {
        val cleanedSong = cleanMetadata(rawSong)
        val cleanedArtist = cleanMetadata(rawArtist)
        val strippedSong = stripDecorations(cleanedSong)
        val primaryArt = primaryArtist(stripDecorations(cleanedArtist))
        val foldedSong = asciiFold(strippedSong)
        val foldedArtist = asciiFold(primaryArt)

        val queries = mutableListOf<Pair<String, String>>()
        val seen = hashSetOf<String>()

        fun add(s: String, a: String) {
            val ts = s.trim()
            val ta = a.trim()
            if (ts.isEmpty() || ta.isEmpty()) return
            if (seen.add("${ts.lowercase()}|${ta.lowercase()}")) {
                queries.add(ts to ta)
            }
        }

        if (cleanedArtist.isEmpty()) {
            val sep = cleanedSong.indexOf(" - ")
            if (sep > 0 && sep + 3 < cleanedSong.length) {
                add(cleanedSong.substring(sep + 3), cleanedSong.substring(0, sep))
            }
        } else {
            add(rawSong, rawArtist)
            add(strippedSong, primaryArt)
            stylizedVariants(strippedSong).forEach { add(it, primaryArt) }
            add(foldedSong, foldedArtist)
        }
        return queries
    }

    private suspend fun postLyrics(
        context: Context,
        cacheKey: String,
        songName: String,
        artistName: String,
        albumName: String?,
        durationMs: Int?,
        isrc: String?,
        explicit: Boolean?,
    ): Pair<String?, Boolean> = withContext(Dispatchers.IO) {
        var conn: HttpURLConnection? = null
        try {
            val payload = JSONObject().apply {
                put("song_name", songName)
                put("artist_name", artistName)
                put("storefront", deviceStorefront())
                put("include_fallback_sources", true)
                if (albumName != null) put("album_name", albumName)
                if (durationMs != null) put("duration_ms", durationMs)
                if (isrc != null) put("isrc", isrc)
                if (explicit != null) put("explicit", explicit)
            }.toString().toByteArray(Charsets.UTF_8)

            conn = (URL(API_URL).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 8_000
                readTimeout = TIMEOUT_MS
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
                setRequestProperty("Accept", "application/json")
                setFixedLengthStreamingMode(payload.size)
            }
            conn.outputStream.use { it.write(payload) }

            val code = conn.responseCode
            if (code == 400 || code == 422 || code >= 500) return@withContext null to true
            if (code != 200) return@withContext null to false

            val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            val json = JSONObject(body)
            val lyricsObj = json.optJSONObject("lyrics") ?: return@withContext null to false
            if (lyricsObj.has("candidate_score") && !lyricsObj.isNull("candidate_score")) {
                val score = lyricsObj.optDouble("candidate_score", 0.0)
                if (score > 0.0 && score < MIN_BAREMINIMUM_SCORE) {
                    Log.d(TAG, "Rejected low-confidence bareminimum hit score=$score for '$songName'")
                    return@withContext null to false
                }
            }
            val data = lyricsObj.optJSONArray("data") ?: return@withContext null to false
            if (data.length() == 0) return@withContext null to false

            val ttml = data.optJSONObject(0)
                ?.optJSONObject("attributes")
                ?.optString("ttmlLocalizations")
                ?.takeIf { it.isNotEmpty() }
            if (ttml != null) {
                val matchedAlbum = lyricsObj.optString("matched_album").trim().ifEmpty { null }
                val matchedIsrc = lyricsObj.optString("isrc").trim().ifEmpty { null }
                val matchedArtUrl = lyricsObj.optString("artwork_url").trim().ifEmpty { null }
                if (matchedAlbum != null || matchedIsrc != null || matchedArtUrl != null) {
                    CacheManager.writeArtworkLinks(
                        context = context,
                        key = cacheKey,
                        staticArtworkUrl = matchedArtUrl,
                        matchedAlbum = matchedAlbum,
                        isrc = matchedIsrc,
                        durationMs = durationMs,
                    )
                }
            }
            ttml to false
        } catch (_: Exception) {
            null to false
        } finally {
            conn?.disconnect()
        }
    }

    private fun cleanMetadata(value: String): String =
        value.replace(Regex("""[’‘`´]"""), "'")
            .replace(Regex("""[“”]"""), "\"")
            .replace("&", " and ")
            .replace(Regex("""[?¿!¡*]"""), "")
            .replace(Regex("""\s+"""), " ")
            .trim()

    private fun stripDecorations(value: String): String {
        var out = value.replace(parenRegex, "")
            .replace(featRegex, "")
            .replace(Regex("""\s+"""), " ")
            .trim()
        val sep = out.lastIndexOf(" - ")
        if (sep > 0 && junkTailRegex.matches(out.substring(sep + 3))) {
            out = out.substring(0, sep).trim()
        }
        return out
    }

    private fun primaryArtist(value: String): String =
        value.split(artistSplitRegex).firstOrNull()?.trim().orEmpty()

    private fun stylizedVariants(value: String): List<String> {
        val norm = asciiFold(value).lowercase()
        return buildList {
            if (norm == "where are u now" || norm == "where are you now") add("Where Are Ü Now")
            if (norm == "senorita") add("Señorita")
        }
    }

    private fun asciiFold(value: String): String =
        Normalizer.normalize(value.replace("ß", "ss"), Normalizer.Form.NFD)
            .replace(diacriticsRegex, "")
}
