package com.lyrq.player.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File

data class CachedArtworkBytes(
    val largeBytes: ByteArray?,
    val smallBytes: ByteArray?,
    val tallMasterUrl: String? = null,
    val squareMasterUrl: String? = null,
    val canvasUrl: String? = null,
    val canvasType: String? = null,
    val canvasTrackId: String? = null,
    val canvasCheckedAt: Long? = null,
    val staticArtworkUrl: String? = null,
    val matchedAlbum: String? = null,
    val isrc: String? = null,
    val durationMs: Int? = null,
)

data class CacheBreakdown(
    val lyricsBytes: Long,
    val artworkImagesBytes: Long,
    val liveArtworkLinkBytes: Long,
) {
    val totalBytes: Long
        get() = lyricsBytes + artworkImagesBytes + liveArtworkLinkBytes
}

data class CacheIndexEntry(
    val key: String,
    val title: String,
    val artist: String,
    val timestamp: Long,
)

/**
 * Disk cache for TTML lyrics and static/animated artwork metadata under filesDir.
 */
object CacheManager {
    private const val LYRICS_DIR = "lyrics_cache"
    private const val ARTWORK_DIR = "artwork_cache"
    private const val TTL_MS = 30L * 24 * 60 * 60 * 1000

    private val parenRegex = Regex("""\([^)]*\)|\[[^]]*]""")
    private val nonAlnumRegex = Regex("""[^a-z0-9]+""")

    fun makeKey(songName: String, artistName: String): String {
        val song = normalizeKey(songName)
        val artist = normalizeKey(artistName)
        return fnv1a64("$song|$artist")
    }

    private fun normalizeKey(value: String): String =
        value.lowercase()
            .replace(parenRegex, "")
            .replace(nonAlnumRegex, " ")
            .trim()

    private fun fnv1a64(input: String): String {
        var hash = -0x340d631b7bdddcdbL // 0xcbf29ce484222325
        val prime = 0x100000001b3L
        for (b in input.toByteArray(Charsets.UTF_8)) {
            hash = hash xor (b.toLong() and 0xFFL)
            hash *= prime
        }
        return java.lang.Long.toUnsignedString(hash, 16).padStart(16, '0')
    }

    private fun dir(context: Context, name: String): File =
        File(context.applicationContext.filesDir, name).apply { mkdirs() }

    suspend fun readLyrics(context: Context, key: String): String? = withContext(Dispatchers.IO) {
        try {
            val file = File(dir(context, LYRICS_DIR), "$key.ttml")
            if (!file.exists()) return@withContext null
            if (System.currentTimeMillis() - file.lastModified() > TTL_MS) {
                file.delete()
                return@withContext null
            }
            file.readText(Charsets.UTF_8)
        } catch (_: Exception) {
            null
        }
    }

    suspend fun readLyricsProvider(context: Context, key: String): String? = withContext(Dispatchers.IO) {
        try {
            val file = File(dir(context, LYRICS_DIR), "$key.src")
            if (!file.exists()) return@withContext null
            file.readText(Charsets.UTF_8).trim().ifEmpty { null }
        } catch (_: Exception) {
            null
        }
    }

    suspend fun isLyricsPinned(context: Context, key: String): Boolean = withContext(Dispatchers.IO) {
        File(dir(context, LYRICS_DIR), "$key.pin").exists()
    }

    suspend fun unpinAndClearLyrics(context: Context, key: String) = withContext(Dispatchers.IO) {
        val d = dir(context, LYRICS_DIR)
        File(d, "$key.ttml").delete()
        File(d, "$key.src").delete()
        File(d, "$key.pin").delete()
    }

    suspend fun writeLyrics(
        context: Context,
        key: String,
        ttml: String,
        title: String? = null,
        artist: String? = null,
        sourceProvider: String? = null,
        pinned: Boolean = false,
    ) = withContext(Dispatchers.IO) {
        try {
            val d = dir(context, LYRICS_DIR)
            File(d, "$key.ttml").writeText(ttml, Charsets.UTF_8)
            val srcFile = File(d, "$key.src")
            if (!sourceProvider.isNullOrBlank()) {
                srcFile.writeText(sourceProvider, Charsets.UTF_8)
            } else if (srcFile.exists()) {
                srcFile.delete()
            }
            val pinFile = File(d, "$key.pin")
            if (pinned) {
                pinFile.writeText("1", Charsets.UTF_8)
            } else if (pinFile.exists()) {
                pinFile.delete()
            }
            if (title != null && artist != null) {
                updateIndex(d, key, title, artist)
            }
        } catch (_: Exception) {
        }
    }

    suspend fun readArtwork(context: Context, key: String): CachedArtworkBytes? =
        withContext(Dispatchers.IO) {
            try {
                val d = dir(context, ARTWORK_DIR)
                val largeFile = File(d, "${key}_l.jpg")
                val smallFile = File(d, "${key}_s.jpg")
                val metaFile = File(d, "${key}_meta.json")
                val now = System.currentTimeMillis()

                if (largeFile.exists() && now - largeFile.lastModified() > TTL_MS) largeFile.delete()
                if (smallFile.exists() && now - smallFile.lastModified() > TTL_MS) smallFile.delete()

                val largeBytes = if (largeFile.exists()) largeFile.readBytes() else null
                val smallBytes = if (smallFile.exists()) smallFile.readBytes() else null

                var tallMasterUrl: String? = null
                var squareMasterUrl: String? = null
                var canvasUrl: String? = null
                var canvasType: String? = null
                var canvasTrackId: String? = null
                var canvasCheckedAt: Long? = null
                var staticArtworkUrl: String? = null
                var matchedAlbum: String? = null
                var isrc: String? = null
                var durationMs: Int? = null

                if (metaFile.exists()) {
                    runCatching {
                        val json = JSONObject(metaFile.readText(Charsets.UTF_8))
                        tallMasterUrl = json.optString("tall_master_url").ifEmpty { null }
                        squareMasterUrl = json.optString("square_master_url").ifEmpty { null }
                        canvasUrl = json.optString("canvas_url").ifEmpty { null }
                        canvasType = json.optString("canvas_type").ifEmpty { null }
                        canvasTrackId = json.optString("canvas_track_id").ifEmpty { null }
                        if (json.has("canvas_checked_at")) {
                            canvasCheckedAt = json.optLong("canvas_checked_at").takeIf { it > 0L }
                        }
                        staticArtworkUrl = json.optString("static_artwork_url").ifEmpty { null }
                        matchedAlbum = json.optString("matched_album").ifEmpty { null }
                        isrc = json.optString("isrc").ifEmpty { null }
                        if (json.has("duration_ms")) {
                            durationMs = json.optInt("duration_ms").takeIf { it >= 1000 }
                        }
                    }
                }

                if (largeBytes == null && smallBytes == null &&
                    tallMasterUrl == null && squareMasterUrl == null &&
                    canvasUrl == null && staticArtworkUrl == null
                ) {
                    return@withContext null
                }

                CachedArtworkBytes(
                    largeBytes = largeBytes ?: smallBytes,
                    smallBytes = smallBytes ?: largeBytes,
                    tallMasterUrl = tallMasterUrl,
                    squareMasterUrl = squareMasterUrl,
                    canvasUrl = canvasUrl,
                    canvasType = canvasType,
                    canvasTrackId = canvasTrackId,
                    canvasCheckedAt = canvasCheckedAt,
                    staticArtworkUrl = staticArtworkUrl,
                    matchedAlbum = matchedAlbum,
                    isrc = isrc,
                    durationMs = durationMs,
                )
            } catch (_: Exception) {
                null
            }
        }

    suspend fun writeArtwork(
        context: Context,
        key: String,
        largeBytes: ByteArray? = null,
        smallBytes: ByteArray? = null,
        tallMasterUrl: String? = null,
        squareMasterUrl: String? = null,
        staticArtworkUrl: String? = null,
        matchedAlbum: String? = null,
        isrc: String? = null,
        durationMs: Int? = null,
        title: String? = null,
        artist: String? = null,
    ) = withContext(Dispatchers.IO) {
        try {
            val d = dir(context, ARTWORK_DIR)
            if (largeBytes != null) File(d, "${key}_l.jpg").writeBytes(largeBytes)
            if (smallBytes != null) File(d, "${key}_s.jpg").writeBytes(smallBytes)

            val metaFile = File(d, "${key}_meta.json")
            val json = if (metaFile.exists()) {
                runCatching { JSONObject(metaFile.readText(Charsets.UTF_8)) }.getOrDefault(JSONObject())
            } else {
                JSONObject()
            }

            if (tallMasterUrl != null) json.put("tall_master_url", tallMasterUrl)
            if (squareMasterUrl != null) json.put("square_master_url", squareMasterUrl)
            if (staticArtworkUrl != null) json.put("static_artwork_url", staticArtworkUrl)
            if (!matchedAlbum.isNullOrEmpty()) json.put("matched_album", matchedAlbum)
            if (!isrc.isNullOrEmpty()) json.put("isrc", isrc)
            if (durationMs != null && durationMs >= 1000) json.put("duration_ms", durationMs)

            if (json.length() > 0) {
                metaFile.writeText(json.toString(), Charsets.UTF_8)
            }
            if (title != null && artist != null) {
                updateIndex(d, key, title, artist)
            }
        } catch (_: Exception) {
        }
    }

    suspend fun writeArtworkLinks(
        context: Context,
        key: String,
        staticArtworkUrl: String? = null,
        tallMasterUrl: String? = null,
        squareMasterUrl: String? = null,
        canvasUrl: String? = null,
        canvasType: String? = null,
        canvasTrackId: String? = null,
        canvasCheckedAt: Long? = null,
        matchedAlbum: String? = null,
        isrc: String? = null,
        durationMs: Int? = null,
    ) = withContext(Dispatchers.IO) {
        try {
            val d = dir(context, ARTWORK_DIR)
            val metaFile = File(d, "${key}_meta.json")
            val json = if (metaFile.exists()) {
                runCatching { JSONObject(metaFile.readText(Charsets.UTF_8)) }.getOrDefault(JSONObject())
            } else {
                JSONObject()
            }
            if (!staticArtworkUrl.isNullOrEmpty()) json.put("static_artwork_url", staticArtworkUrl)
            if (!tallMasterUrl.isNullOrEmpty()) json.put("tall_master_url", tallMasterUrl)
            if (!squareMasterUrl.isNullOrEmpty()) json.put("square_master_url", squareMasterUrl)
            if (canvasUrl != null) json.put("canvas_url", canvasUrl)
            if (canvasType != null) json.put("canvas_type", canvasType)
            if (canvasTrackId != null) json.put("canvas_track_id", canvasTrackId)
            if (canvasCheckedAt != null && canvasCheckedAt > 0L) json.put("canvas_checked_at", canvasCheckedAt)
            if (!matchedAlbum.isNullOrEmpty()) json.put("matched_album", matchedAlbum)
            if (!isrc.isNullOrEmpty()) json.put("isrc", isrc)
            if (durationMs != null && durationMs >= 1000) json.put("duration_ms", durationMs)
            metaFile.writeText(json.toString(), Charsets.UTF_8)
        } catch (_: Exception) {
        }
    }

    suspend fun getIndex(context: Context): List<CacheIndexEntry> = withContext(Dispatchers.IO) {
        val merged = linkedMapOf<String, CacheIndexEntry>()
        listOf(LYRICS_DIR, ARTWORK_DIR).forEach { folder ->
            val indexFile = File(File(context.applicationContext.filesDir, folder), "index.json")
            if (indexFile.exists()) {
                runCatching {
                    val json = JSONObject(indexFile.readText(Charsets.UTF_8))
                    val keys = json.keys()
                    while (keys.hasNext()) {
                        val k = keys.next()
                        if (merged.containsKey(k)) continue
                        val entry = json.optJSONObject(k) ?: continue
                        merged[k] = CacheIndexEntry(
                            key = k,
                            title = entry.optString("title"),
                            artist = entry.optString("artist"),
                            timestamp = entry.optLong("timestamp"),
                        )
                    }
                }
            }
        }
        merged.values.sortedByDescending { it.timestamp }
    }

    suspend fun getCacheBreakdown(context: Context): CacheBreakdown = withContext(Dispatchers.IO) {
        val base = context.applicationContext.filesDir
        var lyricsBytes = 0L
        var artworkImageBytes = 0L
        var artworkMetaBytes = 0L

        File(base, LYRICS_DIR).takeIf { it.exists() }?.walkTopDown()?.forEach {
            if (it.isFile) lyricsBytes += it.length()
        }
        File(base, ARTWORK_DIR).takeIf { it.exists() }?.walkTopDown()?.forEach {
            if (it.isFile) {
                if (it.name.endsWith("_meta.json")) artworkMetaBytes += it.length()
                else artworkImageBytes += it.length()
            }
        }

        CacheBreakdown(lyricsBytes, artworkImageBytes, artworkMetaBytes)
    }

    suspend fun clearSong(context: Context, key: String) = withContext(Dispatchers.IO) {
        val base = context.applicationContext.filesDir
        File(File(base, LYRICS_DIR), "$key.ttml").delete()
        File(File(base, LYRICS_DIR), "$key.src").delete()
        File(File(base, LYRICS_DIR), "$key.pin").delete()
        val artDir = File(base, ARTWORK_DIR)
        File(artDir, "${key}_l.jpg").delete()
        File(artDir, "${key}_s.jpg").delete()
        File(artDir, "${key}_meta.json").delete()

        listOf(LYRICS_DIR, ARTWORK_DIR).forEach { folder ->
            val indexFile = File(File(base, folder), "index.json")
            if (indexFile.exists()) {
                runCatching {
                    val json = JSONObject(indexFile.readText(Charsets.UTF_8))
                    if (json.has(key)) {
                        json.remove(key)
                        indexFile.writeText(json.toString(), Charsets.UTF_8)
                    }
                }
            }
        }
    }

    suspend fun clearArtworkOnly(context: Context) = withContext(Dispatchers.IO) {
        val base = context.applicationContext.filesDir
        File(base, ARTWORK_DIR).deleteRecursively()
    }

    suspend fun clearAll(context: Context) = withContext(Dispatchers.IO) {
        val base = context.applicationContext.filesDir
        File(base, LYRICS_DIR).deleteRecursively()
        File(base, ARTWORK_DIR).deleteRecursively()
    }

    private fun updateIndex(dir: File, key: String, title: String, artist: String) {
        val indexFile = File(dir, "index.json")
        val json = if (indexFile.exists()) {
            runCatching { JSONObject(indexFile.readText(Charsets.UTF_8)) }.getOrDefault(JSONObject())
        } else {
            JSONObject()
        }
        json.put(
            key,
            JSONObject().apply {
                put("title", title)
                put("artist", artist)
                put("timestamp", System.currentTimeMillis())
            },
        )
        indexFile.writeText(json.toString(), Charsets.UTF_8)
    }
}
