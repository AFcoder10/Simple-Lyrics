package com.lyrq.player.playback

import android.content.Context
import com.lyrq.player.core.AppContainer
import com.lyrq.player.core.Track
import com.lyrq.player.data.library.DownloadEntity
import com.lyrq.player.data.library.LibraryRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

/**
 * Clean progressive offline audio downloader backed by app-private storage + Room metadata.
 * PlayerService's ResolvingDataSource checks [getLocalFile] first so downloads play instantly
 * offline in Airplane Mode with zero buffering.
 */
class OfflineDownloadManager(
    context: Context,
    private val library: LibraryRepository,
) {
    private val downloadsDir = File(context.applicationContext.filesDir, "downloads").apply { mkdirs() }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _progress = MutableStateFlow<Map<String, Float>>(emptyMap())
    val progress: StateFlow<Map<String, Float>> = _progress.asStateFlow()

    private val _errors = MutableStateFlow<Map<String, String>>(emptyMap())
    val errors: StateFlow<Map<String, String>> = _errors.asStateFlow()

    fun getLocalFile(stableKey: String): File? {
        val entry = library.downloads.value.firstOrNull { it.stableKey == stableKey } ?: return null
        val file = File(entry.localPath)
        return file.takeIf { it.exists() && it.length() > 0L }
    }

    fun isDownloading(stableKey: String): Boolean = stableKey in _progress.value

    fun download(track: Track) {
        val key = track.stableKey
        if (key in _progress.value) return
        if (getLocalFile(key) != null) return

        _errors.update { it - key }
        _progress.update { it + (key to 0f) }

        scope.launch {
            var tmpFile: File? = null
            try {
                val stream = AppContainer.resolveStreamCached(track, forceRefresh = true)
                    ?: error("No playable stream found")
                val ext = when {
                    stream.mimeType.contains("flac", true) -> "flac"
                    stream.mimeType.contains("webm", true) || stream.mimeType.contains("opus", true) -> "webm"
                    stream.mimeType.contains("mp4", true) || stream.mimeType.contains("aac", true) -> "m4a"
                    stream.mimeType.contains("ogg", true) -> "ogg"
                    else -> "audio"
                }
                val hash = sha256(key).take(24)
                val dest = File(downloadsDir, "$hash.$ext")
                tmpFile = File(downloadsDir, "$hash.$ext.part")

                val conn = (URL(stream.url).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 12_000
                    readTimeout = 20_000
                    instanceFollowRedirects = true
                    stream.headers.forEach { (k, v) -> setRequestProperty(k, v) }
                }
                try {
                    if (conn.responseCode !in 200..299) {
                        error("HTTP ${conn.responseCode}")
                    }
                    val total = conn.contentLengthLong.takeIf { it > 0L } ?: -1L
                    var readTotal = 0L
                    var lastReported = -1
                    conn.inputStream.use { input ->
                        tmpFile.outputStream().use { output ->
                            val buf = ByteArray(16 * 1024)
                            while (true) {
                                val n = input.read(buf)
                                if (n < 0) break
                                output.write(buf, 0, n)
                                readTotal += n
                                if (total > 0L) {
                                    val pct = ((readTotal * 100L) / total).toInt().coerceIn(0, 100)
                                    if (pct != lastReported && pct % 2 == 0) {
                                        lastReported = pct
                                        _progress.update { it + (key to (pct / 100f)) }
                                    }
                                }
                            }
                        }
                    }
                } finally {
                    conn.disconnect()
                }

                if (dest.exists()) dest.delete()
                if (!tmpFile.renameTo(dest)) {
                    tmpFile.copyTo(dest, overwrite = true)
                    tmpFile.delete()
                }

                library.insertDownload(
                    DownloadEntity(
                        stableKey = key,
                        id = track.id,
                        title = track.title,
                        artist = track.artist,
                        album = track.album,
                        albumId = track.albumId,
                        artistId = track.artistId,
                        durationMs = track.durationMs,
                        artworkUrl = track.artworkUrl,
                        explicit = track.explicit,
                        sourceId = track.sourceId,
                        localPath = dest.absolutePath,
                        mimeType = stream.mimeType,
                        qualityBadge = stream.qualityBadge,
                        sizeBytes = dest.length(),
                        downloadedAtMs = System.currentTimeMillis(),
                    ),
                )
            } catch (e: Exception) {
                tmpFile?.delete()
                _errors.update { it + (key to (e.message ?: "Download failed")) }
            } finally {
                _progress.update { it - key }
            }
        }
    }

    fun remove(stableKey: String) {
        scope.launch {
            library.getDownload(stableKey)?.let { File(it.localPath).delete() }
            library.deleteDownloadRecord(stableKey)
        }
    }

    fun clearAll() {
        scope.launch {
            downloadsDir.listFiles()?.forEach { it.delete() }
            library.clearDownloadRecords()
        }
    }

    private fun sha256(raw: String): String =
        MessageDigest.getInstance("SHA-256")
            .digest(raw.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
}
