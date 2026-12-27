package com.lyrq.app.data

import android.content.Context
import com.lyrq.app.core.ArtworkResult
import com.lyrq.app.core.MediaState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.text.Normalizer
import java.util.Locale

/**
 * Fetches static 600x600 artwork and resolves tall/square HLS animated artwork URLs.
 */
object ArtworkRepository {
    private const val BASE_URL = "https://bareminimum-lyrics.vercel.app"
    private const val ARTWORK_SIZE = 600
    private const val TIMEOUT_MS = 12_000
    private const val MAX_MEMORY_ENTRIES = 60

    private fun deviceStorefront(): String =
        Locale.getDefault().country.lowercase(Locale.ROOT).takeIf { it.length == 2 } ?: "us"

    private val bgScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val parenRegex = Regex("""\([^)]*\)|\[[^]]*]""")
    private val nonAlnumRegex = Regex("""[^a-z0-9]+""")
    private val sizeSuffixRegex = Regex("""\d+x\d+bb\.jpg$""")
    private val diacriticsRegex = Regex("""\p{Mn}+""")

    private val memoryCache = object : LinkedHashMap<String, ArtworkResult>(MAX_MEMORY_ENTRIES, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, ArtworkResult>?): Boolean =
            size > MAX_MEMORY_ENTRIES
    }

    /** Returns RAM/disk cached artwork immediately without touching the network. */
    suspend fun getCachedInstant(
        context: Context,
        songName: String,
        artistName: String,
    ): ArtworkResult? {
        var effectiveSong = songName.trim()
        var effectiveArtist = artistName.trim()
        if (effectiveSong.isEmpty() || effectiveSong == MediaState.NO_MEDIA_TITLE) return null
        if (effectiveArtist.isEmpty()) {
            val sep = effectiveSong.indexOf(" - ")
            if (sep > 0 && sep + 3 < effectiveSong.length) {
                effectiveArtist = effectiveSong.substring(0, sep).trim()
                effectiveSong = effectiveSong.substring(sep + 3).trim()
            }
        }
        if (effectiveSong.isEmpty() || effectiveArtist.isEmpty()) return null

        val memKey = "${normalize(effectiveSong)}|${normalize(effectiveArtist)}"
        synchronized(memoryCache) { memoryCache[memKey] }?.let { return it }

        val diskKey = CacheManager.makeKey(effectiveSong, effectiveArtist)
        val cachedDisk = CacheManager.readArtwork(context, diskKey) ?: return null
        if (cachedDisk.largeBytes == null && cachedDisk.smallBytes == null) return null
        return ArtworkResult(
            largeBytes = cachedDisk.largeBytes,
            smallBytes = cachedDisk.smallBytes,
            tallMasterUrl = cachedDisk.tallMasterUrl,
            squareMasterUrl = cachedDisk.squareMasterUrl,
        ).also {
            synchronized(memoryCache) { memoryCache[memKey] = it }
        }
    }

    suspend fun fetchArtwork(
        context: Context,
        songName: String,
        artistName: String,
        albumName: String? = null,
        durationMs: Long? = null,
        isrc: String? = null,
        explicit: Boolean? = null,
        onAnimatedArtworkResolved: ((tallUrl: String, squareUrl: String) -> Unit)? = null,
    ): ArtworkResult? {
        var effectiveSong = songName.trim()
        var effectiveArtist = artistName.trim()
        if (effectiveSong.isEmpty() || effectiveSong == MediaState.NO_MEDIA_TITLE) return null

        if (effectiveArtist.isEmpty()) {
            val sep = effectiveSong.indexOf(" - ")
            if (sep > 0 && sep + 3 < effectiveSong.length) {
                effectiveArtist = effectiveSong.substring(0, sep).trim()
                effectiveSong = effectiveSong.substring(sep + 3).trim()
            }
        }
        if (effectiveSong.isEmpty() || effectiveArtist.isEmpty()) return null

        val memKey = "${normalize(effectiveSong)}|${normalize(effectiveArtist)}"
        synchronized(memoryCache) { memoryCache[memKey] }?.let { return it }

        val diskKey = CacheManager.makeKey(effectiveSong, effectiveArtist)
        val cachedDisk = CacheManager.readArtwork(context, diskKey)

        val validDur = durationMs?.takeIf { it in 1_000L..36_000_000L }?.toInt()
        val hintAlbum = albumName?.trim()?.ifEmpty { null } ?: cachedDisk?.matchedAlbum
        val hintIsrc = isrc?.trim()?.ifEmpty { null } ?: cachedDisk?.isrc
        val hintDuration = validDur ?: cachedDisk?.durationMs

        if (cachedDisk != null && (cachedDisk.largeBytes != null || cachedDisk.smallBytes != null)) {
            val result = ArtworkResult(
                largeBytes = cachedDisk.largeBytes,
                smallBytes = cachedDisk.smallBytes,
                tallMasterUrl = cachedDisk.tallMasterUrl,
                squareMasterUrl = cachedDisk.squareMasterUrl,
            )
            synchronized(memoryCache) { memoryCache[memKey] = result }

            val needsAnim = cachedDisk.tallMasterUrl.isNullOrEmpty() || cachedDisk.squareMasterUrl.isNullOrEmpty()
            if (SettingsStore.animatedArtworkEnabled.value && needsAnim) {
                bgScope.launch {
                    resolveAnimatedInBackground(
                        context = context,
                        songName = effectiveSong,
                        artistName = effectiveArtist,
                        albumName = hintAlbum,
                        durationMs = hintDuration,
                        isrc = hintIsrc,
                        explicit = explicit,
                        diskKey = diskKey,
                        memKey = memKey,
                        onResolved = onAnimatedArtworkResolved,
                    )
                }
            }
            return result
        }

        var staticUrl = cachedDisk?.staticArtworkUrl
        var preferredUrl: String? = null
        var matchedAlbum = hintAlbum
        var matchedIsrc = hintIsrc
        var resolvedDuration = hintDuration

        if (staticUrl.isNullOrEmpty()) {
            val staticJson = postStaticArtwork(
                effectiveSong,
                effectiveArtist,
                hintAlbum,
                hintDuration,
                hintIsrc,
                explicit,
            )
            if (staticJson != null) {
                staticUrl = staticJson.optNonEmpty("static_artwork_url")
                    ?: staticJson.optNonEmpty("artwork_url")
                val sizes = staticJson.optJSONObject("static_artworks")?.optJSONObject("sizes")
                preferredUrl = staticJson.optNonEmpty("custom_size_url")
                    ?: sizes?.optNonEmpty("600x600")
                matchedAlbum = matchedAlbum ?: staticJson.optNonEmpty("matched_album")
                matchedIsrc = matchedIsrc ?: staticJson.optNonEmpty("isrc")
                if (resolvedDuration == null && staticJson.has("duration_ms")) {
                    resolvedDuration = staticJson.optInt("duration_ms").takeIf { it in 1_000..36_000_000 }
                }
            }
            if (staticUrl == null && preferredUrl == null) return null
        }

        val bytes = (preferredUrl?.let { downloadBytes(it) })
            ?: (staticUrl?.let { downloadAtSize(it, ARTWORK_SIZE) })
            ?: return null

        val result = ArtworkResult(
            largeBytes = bytes,
            smallBytes = bytes,
            tallMasterUrl = cachedDisk?.tallMasterUrl,
            squareMasterUrl = cachedDisk?.squareMasterUrl,
        )
        synchronized(memoryCache) { memoryCache[memKey] = result }

        CacheManager.writeArtwork(
            context = context,
            key = diskKey,
            largeBytes = bytes,
            tallMasterUrl = cachedDisk?.tallMasterUrl,
            squareMasterUrl = cachedDisk?.squareMasterUrl,
            staticArtworkUrl = staticUrl ?: preferredUrl,
            matchedAlbum = matchedAlbum,
            isrc = matchedIsrc,
            durationMs = resolvedDuration,
            title = effectiveSong,
            artist = effectiveArtist,
        )

        val needsAnim = result.tallMasterUrl.isNullOrEmpty() || result.squareMasterUrl.isNullOrEmpty()
        if (SettingsStore.animatedArtworkEnabled.value && needsAnim) {
            bgScope.launch {
                resolveAnimatedInBackground(
                    context = context,
                    songName = effectiveSong,
                    artistName = effectiveArtist,
                    albumName = matchedAlbum,
                    durationMs = resolvedDuration,
                    isrc = matchedIsrc,
                    explicit = explicit,
                    diskKey = diskKey,
                    memKey = memKey,
                    onResolved = onAnimatedArtworkResolved,
                )
            }
        }

        return result
    }

    fun clearMemoryCache() {
        synchronized(memoryCache) { memoryCache.clear() }
    }

    private suspend fun resolveAnimatedInBackground(
        context: Context,
        songName: String,
        artistName: String,
        albumName: String?,
        durationMs: Int?,
        isrc: String?,
        explicit: Boolean?,
        diskKey: String,
        memKey: String,
        onResolved: ((String, String) -> Unit)?,
    ) {
        try {
            var resolvedAlbum = albumName?.trim()?.ifEmpty { null }
            var resolvedIsrc = isrc?.trim()?.ifEmpty { null }
            var resolvedDur = durationMs?.takeIf { it in 1_000..36_000_000 }

            // Reuse any canonical album/ISRC/duration just persisted by LyricsRepository.
            if (resolvedAlbum == null || resolvedIsrc == null || resolvedDur == null) {
                CacheManager.readArtwork(context, diskKey)?.let { cached ->
                    resolvedAlbum = resolvedAlbum ?: cached.matchedAlbum
                    resolvedIsrc = resolvedIsrc ?: cached.isrc
                    resolvedDur = resolvedDur ?: cached.durationMs
                }
            }

            if (resolvedAlbum == null) {
                val staticJson = postStaticArtwork(songName, artistName, null, resolvedDur, resolvedIsrc, explicit)
                if (staticJson != null) {
                    resolvedAlbum = staticJson.optNonEmpty("matched_album")
                    resolvedIsrc = resolvedIsrc ?: staticJson.optNonEmpty("isrc")
                    if (resolvedDur == null && staticJson.has("duration_ms")) {
                        resolvedDur = staticJson.optInt("duration_ms").takeIf { it in 1_000..36_000_000 }
                    }
                }
            }
            val validAlbum = resolvedAlbum ?: return

            val animJson = postAnimatedArtwork(songName, artistName, validAlbum, resolvedDur, resolvedIsrc, explicit)
                ?: return
            val animObj = animJson.optJSONObject("animated_artworks")

            val tallUrl = animJson.optNonEmpty("custom_size_url")
                ?: animJson.optNonEmpty("tall_url")
                ?: animJson.optNonEmpty("tall_master_url")
                ?: animObj?.optJSONObject("tall")?.optNonEmpty("master_url")
                ?: ""

            val squareUrl = animJson.optNonEmpty("square_url")
                ?: animJson.optNonEmpty("square_master_url")
                ?: animObj?.optJSONObject("square")?.optNonEmpty("master_url")
                ?: ""

            if (tallUrl.isNotEmpty() || squareUrl.isNotEmpty()) {
                CacheManager.writeArtworkLinks(
                    context = context,
                    key = diskKey,
                    tallMasterUrl = tallUrl,
                    squareMasterUrl = squareUrl,
                )
                synchronized(memoryCache) {
                    memoryCache[memKey]?.let { prev ->
                        memoryCache[memKey] = prev.copy(
                            tallMasterUrl = tallUrl,
                            squareMasterUrl = squareUrl,
                        )
                    }
                }
                onResolved?.invoke(tallUrl, squareUrl)
            }
        } catch (_: Exception) {
        }
    }

    private suspend fun postStaticArtwork(
        songName: String,
        artistName: String,
        albumName: String?,
        durationMs: Int?,
        isrc: String?,
        explicit: Boolean?,
    ): JSONObject? = postJson(
        "$BASE_URL/api/v1/artwork",
        JSONObject().apply {
            put("song_name", songName)
            put("artist_name", artistName)
            if (!albumName.isNullOrEmpty()) put("album_name", albumName)
            if (durationMs != null) put("duration_ms", durationMs)
            if (!isrc.isNullOrEmpty()) put("isrc", isrc)
            if (explicit != null) put("explicit", explicit)
            put("storefront", deviceStorefront())
            put("width", ARTWORK_SIZE)
            put("height", ARTWORK_SIZE)
        },
    )

    private suspend fun postAnimatedArtwork(
        songName: String,
        artistName: String,
        albumName: String,
        durationMs: Int?,
        isrc: String?,
        explicit: Boolean?,
    ): JSONObject? = postJson(
        "$BASE_URL/api/v1/animated-artwork",
        JSONObject().apply {
            put("song_name", songName)
            put("artist_name", artistName)
            put("album_name", albumName.trim())
            if (durationMs != null) put("duration_ms", durationMs)
            if (!isrc.isNullOrEmpty()) put("isrc", isrc)
            if (explicit != null) put("explicit", explicit)
            put("storefront", deviceStorefront())
            put("artwork_type", "tall")
            put("quality", 720)
            put("width", 720)
            put("height", 960)
        },
    )

    private suspend fun postJson(url: String, body: JSONObject): JSONObject? = withContext(Dispatchers.IO) {
        var conn: HttpURLConnection? = null
        try {
            val bytes = body.toString().toByteArray(Charsets.UTF_8)
            conn = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 8_000
                readTimeout = TIMEOUT_MS
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
                setRequestProperty("Accept", "application/json")
                setFixedLengthStreamingMode(bytes.size)
            }
            conn.outputStream.use { it.write(bytes) }
            if (conn.responseCode != 200) return@withContext null
            val text = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            JSONObject(text)
        } catch (_: Exception) {
            null
        } finally {
            conn?.disconnect()
        }
    }

    private suspend fun downloadAtSize(artworkUrl: String, size: Int): ByteArray? {
        val sized = artworkUrl
            .replace("{w}", size.toString())
            .replace("{h}", size.toString())
            .replace(sizeSuffixRegex, "${size}x${size}bb.jpg")
        return downloadBytes(sized)
    }

    private suspend fun downloadBytes(url: String): ByteArray? = withContext(Dispatchers.IO) {
        var conn: HttpURLConnection? = null
        try {
            conn = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = 8_000
                readTimeout = TIMEOUT_MS
            }
            if (conn.responseCode != 200) return@withContext null
            conn.inputStream.use { it.readBytes() }
        } catch (_: Exception) {
            null
        } finally {
            conn?.disconnect()
        }
    }

    private fun normalize(value: String): String =
        Normalizer.normalize(value.replace("ß", "ss"), Normalizer.Form.NFD)
            .replace(diacriticsRegex, "")
            .lowercase()
            .replace(parenRegex, "")
            .replace(nonAlnumRegex, " ")
            .trim()

    private fun JSONObject.optNonEmpty(key: String): String? =
        if (has(key) && !isNull(key)) optString(key).trim().ifEmpty { null } else null
}
