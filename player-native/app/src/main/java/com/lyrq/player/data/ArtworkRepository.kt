package com.lyrq.player.data

import android.content.Context
import com.lyrq.player.core.ArtworkResult
import com.lyrq.player.core.MediaState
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
    private const val CANVAS_POSITIVE_TTL_MS = 6L * 60 * 60 * 1000
    private const val CANVAS_NEGATIVE_TTL_MS = 15L * 60 * 1000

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

    private val compilationRegex = Regex(
        """\b(hits|best of|greatest hits|now that's what i call|summer vibes|top \d+|workout|party mix|various artists|playlist|compilation|throwback|essential)\b""",
        RegexOption.IGNORE_CASE,
    )

    internal fun isLikelyCompilation(album: String?): Boolean {
        if (album.isNullOrBlank()) return false
        return compilationRegex.containsMatchIn(album)
    }

    /** Returns RAM/disk cached artwork immediately without touching the network. */
    suspend fun getCachedInstant(
        context: Context,
        songName: String,
        artistName: String,
        expectedAlbum: String? = null,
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
        val badCachedComp = isLikelyCompilation(cachedDisk.matchedAlbum) &&
            (expectedAlbum.isNullOrBlank() || !normalize(cachedDisk.matchedAlbum.orEmpty()).contains(normalize(expectedAlbum)))
        if (badCachedComp) return null
        return ArtworkResult(
            largeBytes = cachedDisk.largeBytes,
            smallBytes = cachedDisk.smallBytes,
            tallMasterUrl = cachedDisk.tallMasterUrl,
            squareMasterUrl = cachedDisk.squareMasterUrl,
            canvasUrl = cachedDisk.canvasUrl,
            canvasType = cachedDisk.canvasType,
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
        skipStaticIfUnverified: Boolean = false,
        onAnimatedArtworkResolved: ((tallUrl: String, squareUrl: String) -> Unit)? = null,
        onCanvasResolved: ((canvasUrl: String, canvasType: String) -> Unit)? = null,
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
        val diskKey = CacheManager.makeKey(effectiveSong, effectiveArtist)
        val cachedDisk = CacheManager.readArtwork(context, diskKey)

        val validDur = durationMs?.takeIf { it in 1_000L..36_000_000L }?.toInt()
        val hintAlbum = albumName?.trim()?.ifEmpty { null }
            ?: cachedDisk?.matchedAlbum?.takeUnless { isLikelyCompilation(it) }
        val hintIsrc = isrc?.trim()?.ifEmpty { null } ?: cachedDisk?.isrc
        val hintDuration = validDur ?: cachedDisk?.durationMs
        val source = SettingsStore.motionArtworkSource.value

        // If the track already has an official YT Music cover and no album hint yet,
        // skip overwriting static art while still resolving Apple live / Spotify Canvas.
        if (skipStaticIfUnverified && hintAlbum.isNullOrBlank()) {
            scheduleMissingMotion(
                context = context,
                source = source,
                songName = effectiveSong,
                artistName = effectiveArtist,
                albumName = null,
                durationMs = hintDuration,
                isrc = hintIsrc,
                explicit = explicit,
                diskKey = diskKey,
                memKey = memKey,
                currentTall = cachedDisk?.tallMasterUrl,
                currentSquare = cachedDisk?.squareMasterUrl,
                currentCanvas = cachedDisk?.canvasUrl,
                canvasCheckedAt = cachedDisk?.canvasCheckedAt,
                onAnimatedArtworkResolved = onAnimatedArtworkResolved,
                onCanvasResolved = onCanvasResolved,
            )
            return null
        }

        val cachedMem = synchronized(memoryCache) { memoryCache[memKey] }
        if (cachedMem != null) {
            scheduleMissingMotion(
                context = context,
                source = source,
                songName = effectiveSong,
                artistName = effectiveArtist,
                albumName = hintAlbum,
                durationMs = hintDuration,
                isrc = hintIsrc,
                explicit = explicit,
                diskKey = diskKey,
                memKey = memKey,
                currentTall = cachedMem.tallMasterUrl,
                currentSquare = cachedMem.squareMasterUrl,
                currentCanvas = cachedMem.canvasUrl,
                canvasCheckedAt = cachedDisk?.canvasCheckedAt,
                onAnimatedArtworkResolved = onAnimatedArtworkResolved,
                onCanvasResolved = onCanvasResolved,
            )
            return cachedMem
        }

        if (cachedDisk != null && (cachedDisk.largeBytes != null || cachedDisk.smallBytes != null)) {
            val badCachedComp = isLikelyCompilation(cachedDisk.matchedAlbum) &&
                (hintAlbum.isNullOrBlank() || !normalize(cachedDisk.matchedAlbum.orEmpty()).contains(normalize(hintAlbum)))
            if (!badCachedComp) {
                val result = ArtworkResult(
                    largeBytes = cachedDisk.largeBytes,
                    smallBytes = cachedDisk.smallBytes,
                    tallMasterUrl = cachedDisk.tallMasterUrl,
                    squareMasterUrl = cachedDisk.squareMasterUrl,
                    canvasUrl = cachedDisk.canvasUrl,
                    canvasType = cachedDisk.canvasType,
                )
                synchronized(memoryCache) { memoryCache[memKey] = result }

                scheduleMissingMotion(
                    context = context,
                    source = source,
                    songName = effectiveSong,
                    artistName = effectiveArtist,
                    albumName = hintAlbum,
                    durationMs = hintDuration,
                    isrc = hintIsrc,
                    explicit = explicit,
                    diskKey = diskKey,
                    memKey = memKey,
                    currentTall = cachedDisk.tallMasterUrl,
                    currentSquare = cachedDisk.squareMasterUrl,
                    currentCanvas = cachedDisk.canvasUrl,
                    canvasCheckedAt = cachedDisk.canvasCheckedAt,
                    onAnimatedArtworkResolved = onAnimatedArtworkResolved,
                    onCanvasResolved = onCanvasResolved,
                )
                return result
            }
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
                val returnedAlbum = staticJson.optNonEmpty("matched_album")
                if (skipStaticIfUnverified && isLikelyCompilation(returnedAlbum) &&
                    (hintAlbum.isNullOrBlank() || !normalize(returnedAlbum.orEmpty()).contains(normalize(hintAlbum)))
                ) {
                    // Reject compilation artwork; keep caller's real YT Music cover.
                    return null
                }
                staticUrl = staticJson.optNonEmpty("static_artwork_url")
                    ?: staticJson.optNonEmpty("artwork_url")
                val sizes = staticJson.optJSONObject("static_artworks")?.optJSONObject("sizes")
                preferredUrl = staticJson.optNonEmpty("custom_size_url")
                    ?: sizes?.optNonEmpty("600x600")
                matchedAlbum = matchedAlbum ?: returnedAlbum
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
            canvasUrl = cachedDisk?.canvasUrl,
            canvasType = cachedDisk?.canvasType,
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

        scheduleMissingMotion(
            context = context,
            source = source,
            songName = effectiveSong,
            artistName = effectiveArtist,
            albumName = matchedAlbum,
            durationMs = resolvedDuration,
            isrc = matchedIsrc,
            explicit = explicit,
            diskKey = diskKey,
            memKey = memKey,
            currentTall = result.tallMasterUrl,
            currentSquare = result.squareMasterUrl,
            currentCanvas = result.canvasUrl,
            canvasCheckedAt = cachedDisk?.canvasCheckedAt,
            onAnimatedArtworkResolved = onAnimatedArtworkResolved,
            onCanvasResolved = onCanvasResolved,
        )

        return result
    }

    fun invalidateCanvasCache(context: Context, songName: String, artistName: String) {
        val memKey = "${normalize(songName)}|${normalize(artistName)}"
        synchronized(memoryCache) {
            memoryCache[memKey]?.let { prev ->
                memoryCache[memKey] = prev.copy(canvasUrl = null, canvasType = null)
            }
        }
        val diskKey = CacheManager.makeKey(songName, artistName)
        bgScope.launch {
            CacheManager.writeArtworkLinks(
                context = context,
                key = diskKey,
                canvasUrl = "",
                canvasType = "",
                canvasCheckedAt = 0L,
            )
        }
    }

    private fun isCanvasCacheFresh(canvasUrl: String?, checkedAt: Long?): Boolean {
        if (checkedAt == null || checkedAt <= 0L) return false
        val ttl = if (!canvasUrl.isNullOrEmpty()) CANVAS_POSITIVE_TTL_MS else CANVAS_NEGATIVE_TTL_MS
        return (System.currentTimeMillis() - checkedAt) < ttl
    }

    private fun scheduleMissingMotion(
        context: Context,
        source: MotionArtworkSource,
        songName: String,
        artistName: String,
        albumName: String?,
        durationMs: Int?,
        isrc: String?,
        explicit: Boolean?,
        diskKey: String,
        memKey: String,
        currentTall: String?,
        currentSquare: String?,
        currentCanvas: String?,
        canvasCheckedAt: Long?,
        onAnimatedArtworkResolved: ((String, String) -> Unit)?,
        onCanvasResolved: ((String, String) -> Unit)?,
    ) {
        if (source == MotionArtworkSource.OFF) return
        val needsApple = source.usesApple &&
            (currentTall.isNullOrEmpty() || currentSquare.isNullOrEmpty())
        val canvasFresh = isCanvasCacheFresh(currentCanvas, canvasCheckedAt)
        val shouldTryCanvasNow = when (source) {
            MotionArtworkSource.CANVAS_ONLY -> !canvasFresh
            MotionArtworkSource.CANVAS_FIRST -> !canvasFresh
            MotionArtworkSource.APPLE_FIRST -> currentTall.isNullOrEmpty() && !canvasFresh
            MotionArtworkSource.APPLE_ONLY, MotionArtworkSource.OFF -> false
        }
        if (!needsApple && !shouldTryCanvasNow) return

        bgScope.launch {
            var resolvedTall = currentTall.orEmpty()
            var resolvedCanvas = currentCanvas.orEmpty()

            if (source == MotionArtworkSource.APPLE_FIRST) {
                if (needsApple) {
                    val (t, _) = resolveAnimatedInBackground(
                        context = context,
                        songName = songName,
                        artistName = artistName,
                        albumName = albumName,
                        durationMs = durationMs,
                        isrc = isrc,
                        explicit = explicit,
                        diskKey = diskKey,
                        memKey = memKey,
                        onResolved = onAnimatedArtworkResolved,
                    )
                    if (t.isNotEmpty()) resolvedTall = t
                }
                if (resolvedTall.isEmpty() && !canvasFresh) {
                    resolveCanvasInBackground(
                        context = context,
                        songName = songName,
                        artistName = artistName,
                        albumName = albumName,
                        durationMs = durationMs,
                        isrc = isrc,
                        explicit = explicit,
                        diskKey = diskKey,
                        memKey = memKey,
                        onResolved = onCanvasResolved,
                    )
                }
            } else {
                if (shouldTryCanvasNow) {
                    resolvedCanvas = resolveCanvasInBackground(
                        context = context,
                        songName = songName,
                        artistName = artistName,
                        albumName = albumName,
                        durationMs = durationMs,
                        isrc = isrc,
                        explicit = explicit,
                        diskKey = diskKey,
                        memKey = memKey,
                        onResolved = onCanvasResolved,
                    )
                }
                if (needsApple) {
                    resolveAnimatedInBackground(
                        context = context,
                        songName = songName,
                        artistName = artistName,
                        albumName = albumName,
                        durationMs = durationMs,
                        isrc = isrc,
                        explicit = explicit,
                        diskKey = diskKey,
                        memKey = memKey,
                        onResolved = onAnimatedArtworkResolved,
                    )
                }
            }
        }
    }

    /**
     * Fetches a preview artwork bitmap for Up Next ONLY — never writes to RAM or disk cache,
     * so an album-less queue lookup can never poison the track's verified Now Playing cover.
     */
    suspend fun fetchArtworkPreview(
        songName: String,
        artistName: String,
    ): ByteArray? {
        val effectiveSong = songName.trim()
        val effectiveArtist = artistName.trim()
        if (effectiveSong.isEmpty() || effectiveArtist.isEmpty() || effectiveSong == MediaState.NO_MEDIA_TITLE) {
            return null
        }
        val staticJson = postStaticArtwork(effectiveSong, effectiveArtist, null, null, null, null) ?: return null
        val staticUrl = staticJson.optNonEmpty("static_artwork_url")
            ?: staticJson.optNonEmpty("artwork_url")
        val sizes = staticJson.optJSONObject("static_artworks")?.optJSONObject("sizes")
        val preferredUrl = staticJson.optNonEmpty("custom_size_url")
            ?: sizes?.optNonEmpty("600x600")
        return (preferredUrl?.let { downloadBytes(it) })
            ?: (staticUrl?.let { downloadAtSize(it, 300) })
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
    ): Pair<String, String> {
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
            val validAlbum = resolvedAlbum ?: return "" to ""

            val animJson = postAnimatedArtwork(songName, artistName, validAlbum, resolvedDur, resolvedIsrc, explicit)
                ?: return "" to ""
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
                return tallUrl to squareUrl
            }
        } catch (_: Exception) {
        }
        return "" to ""
    }

    private suspend fun resolveCanvasInBackground(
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
    ): String {
        try {
            var resolvedAlbum = albumName?.trim()?.ifEmpty { null }
            var resolvedIsrc = isrc?.trim()?.ifEmpty { null }
            var resolvedDur = durationMs?.takeIf { it in 1_000..36_000_000 }

            if (resolvedAlbum == null || resolvedIsrc == null || resolvedDur == null) {
                CacheManager.readArtwork(context, diskKey)?.let { cached ->
                    resolvedAlbum = resolvedAlbum ?: cached.matchedAlbum
                    resolvedIsrc = resolvedIsrc ?: cached.isrc
                    resolvedDur = resolvedDur ?: cached.durationMs
                }
            }

            val json = postSpotifyCanvas(
                songName = songName,
                artistName = artistName,
                albumName = resolvedAlbum,
                durationMs = resolvedDur,
                isrc = resolvedIsrc,
                explicit = explicit,
            ) ?: return ""

            val found = json.optBoolean("found", false)
            val confidence = json.optNonEmpty("confidence").orEmpty()
            val canvasType = json.optNonEmpty("canvas_type").orEmpty()
            val rawUrl = json.optNonEmpty("canvas_url").orEmpty()
            val trackId = json.optNonEmpty("track_id").orEmpty()
            val isPlayableVideo = found &&
                rawUrl.startsWith("https://", ignoreCase = true) &&
                !confidence.equals("none", ignoreCase = true) &&
                !canvasType.equals("IMAGE", ignoreCase = true)

            val now = System.currentTimeMillis()
            if (isPlayableVideo) {
                CacheManager.writeArtworkLinks(
                    context = context,
                    key = diskKey,
                    canvasUrl = rawUrl,
                    canvasType = canvasType,
                    canvasTrackId = trackId,
                    canvasCheckedAt = now,
                )
                synchronized(memoryCache) {
                    memoryCache[memKey]?.let { prev ->
                        memoryCache[memKey] = prev.copy(
                            canvasUrl = rawUrl,
                            canvasType = canvasType,
                        )
                    }
                }
                onResolved?.invoke(rawUrl, canvasType)
                return rawUrl
            } else {
                CacheManager.writeArtworkLinks(
                    context = context,
                    key = diskKey,
                    canvasUrl = "",
                    canvasType = "",
                    canvasTrackId = trackId,
                    canvasCheckedAt = now,
                )
            }
        } catch (_: Exception) {
        }
        return ""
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

    private suspend fun postSpotifyCanvas(
        songName: String,
        artistName: String,
        albumName: String?,
        durationMs: Int?,
        isrc: String?,
        explicit: Boolean?,
    ): JSONObject? = postJson(
        "$BASE_URL/api/v1/spotify-canvas",
        JSONObject().apply {
            put("song_name", songName)
            put("artist_name", artistName)
            put("storefront", deviceStorefront())
            if (!albumName.isNullOrEmpty()) put("album_name", albumName.trim())
            if (durationMs != null) put("duration_ms", durationMs)
            if (!isrc.isNullOrEmpty()) put("isrc", isrc)
            if (explicit != null) put("explicit", explicit)
            put("mode", "json")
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
