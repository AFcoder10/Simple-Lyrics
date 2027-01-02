package com.lyrq.player.data.sources

import com.lyrq.player.core.Album
import com.lyrq.player.core.Artist
import com.lyrq.player.core.HomeShelf
import com.lyrq.player.core.Playlist
import com.lyrq.player.core.SearchFilter
import com.lyrq.player.core.SearchResult
import com.lyrq.player.core.ShelfItem
import com.lyrq.player.core.StreamInfo
import com.lyrq.player.core.Track
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.ConcurrentHashMap

/**
 * Tokenless YouTube Music (InnerTube) catalog & stream client.
 * - Uses WEB_REMIX for clean music catalog metadata (home, search, albums, artists, playlists, radio).
 * - Fetches & caches anonymous visitorData + per-request cpn so direct-URL player clients
 *   (VISIONOS -> ANDROID_VR -> IOS -> ANDROID) serve full playable streams without 403s.
 */
class InnerTubeClient : MusicSource {
    override val sourceId: String = Track.INNERTUBE_SOURCE_ID
    override val displayName: String = "YouTube Music"

    private val streamCache = ConcurrentHashMap<String, StreamInfo>()

    @Volatile
    private var cachedVisitorData: String? = null

    @Volatile
    private var visitorDataFetchedAtMs: Long = 0L

    private fun getVisitorData(): String? {
        val now = System.currentTimeMillis()
        val cached = cachedVisitorData
        if (!cached.isNullOrBlank() && now - visitorDataFetchedAtMs < VISITOR_TTL_MS) {
            return cached
        }
        val body = JSONObject().put(
            "context",
            JSONObject().put(
                "client",
                JSONObject()
                    .put("clientName", "WEB")
                    .put("clientVersion", "2.20250501.01.00"),
            ),
        )
        val resp = runCatching {
            HttpUtil.postJson(
                url = "$BASE_YT_URL/visitor_id?prettyPrint=false",
                jsonBody = body.toString(),
                headers = mapOf("User-Agent" to WEB_USER_AGENT),
            )
        }.getOrNull() ?: return cached
        if (!resp.isOk) return cached
        val fresh = runCatching {
            JSONObject(resp.body).optJSONObject("responseContext")?.optString("visitorData")
        }.getOrNull()?.takeIf { it.isNotBlank() } ?: return cached
        cachedVisitorData = fresh
        visitorDataFetchedAtMs = now
        return fresh
    }

    override suspend fun search(query: String, filter: SearchFilter): SearchResult =
        withContext(Dispatchers.IO) {
            val clean = query.trim()
            if (clean.isEmpty()) return@withContext SearchResult()
            if (filter != SearchFilter.ALL) {
                return@withContext searchRaw(clean, filter)
            }
            // Fetch ALL (for albums/artists/playlists) + SONGS (strict official ATV tracks) in parallel.
            coroutineScope {
                val allDeferred = async { searchRaw(clean, SearchFilter.ALL) }
                val songsDeferred = async { searchRaw(clean, SearchFilter.SONGS) }
                val all = allDeferred.await()
                val songs = songsDeferred.await()
                all.copy(tracks = songs.tracks.ifEmpty { all.tracks })
            }
        }

    private fun searchRaw(query: String, filter: SearchFilter): SearchResult {
        val body = JSONObject()
            .put("context", webRemixContext())
            .put("query", query)
            .apply {
                filterParam(filter)?.let { put("params", it) }
            }
        val resp = runCatching {
            HttpUtil.postJson(
                url = "$BASE_MUSIC_URL/search?prettyPrint=false",
                jsonBody = body.toString(),
                headers = webHeaders(),
            )
        }.getOrNull() ?: return SearchResult()
        if (!resp.isOk) return SearchResult()
        return parseSearchResult(resp.body)
    }

    override suspend fun getHomeShelves(): List<HomeShelf> = withContext(Dispatchers.IO) {
        val body = JSONObject()
            .put("context", webRemixContext())
            .put("browseId", "FEmusic_home")
        val resp = runCatching {
            HttpUtil.postJson(
                url = "$BASE_MUSIC_URL/browse?prettyPrint=false",
                jsonBody = body.toString(),
                headers = webHeaders(),
            )
        }.getOrNull() ?: return@withContext emptyList()
        if (!resp.isOk) return@withContext emptyList()
        parseHomeShelves(resp.body)
    }

    override suspend fun getAlbum(albumId: String): Album? = withContext(Dispatchers.IO) {
        val body = JSONObject()
            .put("context", webRemixContext())
            .put("browseId", albumId)
        val resp = runCatching {
            HttpUtil.postJson(
                url = "$BASE_MUSIC_URL/browse?prettyPrint=false",
                jsonBody = body.toString(),
                headers = webHeaders(),
            )
        }.getOrNull() ?: return@withContext null
        if (!resp.isOk) return@withContext null
        parseAlbumDetail(albumId, resp.body)
    }

    override suspend fun getArtist(artistId: String): Artist? = withContext(Dispatchers.IO) {
        val body = JSONObject()
            .put("context", webRemixContext())
            .put("browseId", artistId)
        val resp = runCatching {
            HttpUtil.postJson(
                url = "$BASE_MUSIC_URL/browse?prettyPrint=false",
                jsonBody = body.toString(),
                headers = webHeaders(),
            )
        }.getOrNull() ?: return@withContext null
        if (!resp.isOk) return@withContext null
        parseArtistDetail(artistId, resp.body)
    }

    override suspend fun getPlaylist(playlistId: String): Playlist? = withContext(Dispatchers.IO) {
        val normalizedId = if (playlistId.startsWith("VL")) playlistId else "VL$playlistId"
        val body = JSONObject()
            .put("context", webRemixContext())
            .put("browseId", normalizedId)
        val resp = runCatching {
            HttpUtil.postJson(
                url = "$BASE_MUSIC_URL/browse?prettyPrint=false",
                jsonBody = body.toString(),
                headers = webHeaders(),
            )
        }.getOrNull() ?: return@withContext null
        if (!resp.isOk) return@withContext null
        parsePlaylistDetail(playlistId, resp.body)
    }

    override suspend fun getRadio(trackId: String): List<Track> = withContext(Dispatchers.IO) {
        val body = JSONObject()
            .put("context", webRemixContext())
            .put("videoId", trackId)
            .put("playlistId", "RDAMVM$trackId")
        val resp = runCatching {
            HttpUtil.postJson(
                url = "$BASE_MUSIC_URL/next?prettyPrint=false",
                jsonBody = body.toString(),
                headers = webHeaders(),
            )
        }.getOrNull() ?: return@withContext emptyList()
        if (!resp.isOk) return@withContext emptyList()
        parseRadioTracks(resp.body)
    }

    override suspend fun resolveStream(track: Track): StreamInfo? = withContext(Dispatchers.IO) {
        val videoId = track.id.trim()
        if (videoId.isEmpty()) return@withContext null

        streamCache[videoId]?.takeIf { !it.isExpired }?.let { return@withContext it }

        val visitorData = getVisitorData()
        val cpn = generateCpn()

        for (client in PLAYER_CLIENTS) {
            val body = JSONObject()
                .put("context", client.contextJson(visitorData))
                .put("videoId", videoId)
                .put("cpn", cpn)
                .put("contentCheckOk", true)
                .put("racyCheckOk", true)
            val headers = buildMap {
                put("User-Agent", client.userAgent)
                put("X-YouTube-Client-Name", client.headerClientName)
                put("X-YouTube-Client-Version", client.version)
                if (!visitorData.isNullOrBlank()) {
                    put("X-Goog-Visitor-Id", visitorData)
                }
            }
            val resp = runCatching {
                HttpUtil.postJson(
                    url = "${client.baseUrl}/player?prettyPrint=false",
                    jsonBody = body.toString(),
                    headers = headers,
                )
            }.getOrNull() ?: continue
            if (!resp.isOk) continue

            val parsed = parsePlayerStream(resp.body)
            if (parsed != null) {
                streamCache[videoId] = parsed
                return@withContext parsed
            }
        }
        null
    }

    private data class PlayerClientSpec(
        val name: String,
        val version: String,
        val headerClientName: String,
        val userAgent: String,
        val baseUrl: String,
        val extraClientFields: Map<String, Any> = emptyMap(),
    ) {
        fun contextJson(visitorData: String?): JSONObject {
            val client = JSONObject()
                .put("clientName", name)
                .put("clientVersion", version)
                .put("hl", "en")
                .put("gl", "US")
            if (!visitorData.isNullOrBlank()) {
                client.put("visitorData", visitorData)
            }
            extraClientFields.forEach { (k, v) -> client.put(k, v) }
            return JSONObject().put("client", client)
        }
    }

    companion object {
        private const val BASE_MUSIC_URL = "https://music.youtube.com/youtubei/v1"
        private const val BASE_YT_URL = "https://www.youtube.com/youtubei/v1"
        private const val VISITOR_TTL_MS = 60L * 60L * 1000L
        private const val CPN_CHARS = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_"
        private const val WEB_USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/135.0.0.0 Safari/537.36"

        private fun generateCpn(): String =
            buildString(16) {
                val rand = java.security.SecureRandom()
                repeat(16) { append(CPN_CHARS[rand.nextInt(CPN_CHARS.length)]) }
            }

        private val PLAYER_CLIENTS = listOf(
            PlayerClientSpec(
                name = "VISIONOS",
                version = "0.1",
                headerClientName = "101",
                userAgent = "Mozilla/5.0 (Macintosh; Intel Mac OS X 10_15_7) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/18.0 Safari/605.1.15",
                baseUrl = BASE_YT_URL,
                extraClientFields = mapOf(
                    "deviceMake" to "Apple",
                    "deviceModel" to "RealityDevice14,1",
                    "osName" to "visionOS",
                    "osVersion" to "1.3.21O771",
                ),
            ),
            PlayerClientSpec(
                name = "ANDROID_VR",
                version = "1.65.10",
                headerClientName = "28",
                userAgent = "com.google.android.apps.youtube.vr.oculus/1.65.10 (Linux; U; Android 12L; eureka-user Build/SQ3A.220605.009.A1) gzip",
                baseUrl = BASE_YT_URL,
                extraClientFields = mapOf(
                    "deviceMake" to "Oculus",
                    "deviceModel" to "Quest 3",
                    "androidSdkVersion" to 32,
                    "osName" to "Android",
                    "osVersion" to "12L",
                ),
            ),
            PlayerClientSpec(
                name = "IOS",
                version = "20.10.4",
                headerClientName = "5",
                userAgent = "com.google.ios.youtube/20.10.4 (iPhone16,2; U; CPU iOS 18_3_2 like Mac OS X;)",
                baseUrl = BASE_YT_URL,
                extraClientFields = mapOf(
                    "deviceMake" to "Apple",
                    "deviceModel" to "iPhone16,2",
                    "osName" to "iPhone",
                    "osVersion" to "18.3.2.22D82",
                ),
            ),
            PlayerClientSpec(
                name = "ANDROID",
                version = "20.10.38",
                headerClientName = "3",
                userAgent = "com.google.android.youtube/20.10.38 (Linux; U; Android 14; en_US) gzip",
                baseUrl = BASE_YT_URL,
                extraClientFields = mapOf(
                    "androidSdkVersion" to 34,
                    "osName" to "Android",
                    "osVersion" to "14",
                ),
            ),
        )

        private fun filterParam(filter: SearchFilter): String? = when (filter) {
            SearchFilter.ALL -> null
            SearchFilter.SONGS -> "EgWKAQIIAWoKEAkQBRAKEAMQBA=="
            SearchFilter.ALBUMS -> "EgWKAQIYAWoKEAkQBRAKEAMQBA=="
            SearchFilter.ARTISTS -> "EgWKAQIgAWoKEAkQBRAKEAMQBA=="
            SearchFilter.PLAYLISTS -> "EgWKAQIoAWoKEAkQBRAKEAMQBA=="
        }

        private const val MUSIC_VIDEO_TYPE_ATV = "MUSIC_VIDEO_TYPE_ATV"

        internal fun isOfficialSong(videoType: String?): Boolean =
            videoType == null || videoType == MUSIC_VIDEO_TYPE_ATV

        internal fun extractMusicVideoType(renderer: JSONObject): String? {
            val fromOverlay = renderer
                .optJSONObject("overlay")
                ?.optJSONObject("musicItemThumbnailOverlayRenderer")
                ?.optJSONObject("content")
                ?.optJSONObject("musicPlayButtonRenderer")
                ?.optJSONObject("playNavigationEndpoint")
                ?.optJSONObject("watchEndpoint")
                ?.optJSONObject("watchEndpointMusicSupportedConfigs")
                ?.optJSONObject("watchEndpointMusicConfig")
                ?.optString("musicVideoType")
                ?.takeIf { it.isNotBlank() }
            if (fromOverlay != null) return fromOverlay

            val fromNav = renderer
                .optJSONObject("navigationEndpoint")
                ?.optJSONObject("watchEndpoint")
                ?.optJSONObject("watchEndpointMusicSupportedConfigs")
                ?.optJSONObject("watchEndpointMusicConfig")
                ?.optString("musicVideoType")
                ?.takeIf { it.isNotBlank() }
            if (fromNav != null) return fromNav

            val fromTitleRun = renderer
                .optJSONObject("title")
                ?.optJSONArray("runs")
                ?.optJSONObject(0)
                ?.optJSONObject("navigationEndpoint")
                ?.optJSONObject("watchEndpoint")
                ?.optJSONObject("watchEndpointMusicSupportedConfigs")
                ?.optJSONObject("watchEndpointMusicConfig")
                ?.optString("musicVideoType")
                ?.takeIf { it.isNotBlank() }
            if (fromTitleRun != null) return fromTitleRun

            val fromThumbnailOverlay = renderer
                .optJSONObject("thumbnailOverlay")
                ?.optJSONObject("musicItemThumbnailOverlayRenderer")
                ?.optJSONObject("content")
                ?.optJSONObject("musicPlayButtonRenderer")
                ?.optJSONObject("playNavigationEndpoint")
                ?.optJSONObject("watchEndpoint")
                ?.optJSONObject("watchEndpointMusicSupportedConfigs")
                ?.optJSONObject("watchEndpointMusicConfig")
                ?.optString("musicVideoType")
                ?.takeIf { it.isNotBlank() }
            return fromThumbnailOverlay
        }

        private fun webRemixContext(): JSONObject = JSONObject().put(
            "client",
            JSONObject()
                .put("clientName", "WEB_REMIX")
                .put("clientVersion", "1.20250501.01.00")
                .put("hl", "en")
                .put("gl", "US"),
        )

        private fun webHeaders(): Map<String, String> = mapOf(
            "User-Agent" to WEB_USER_AGENT,
            "Origin" to "https://music.youtube.com",
            "Referer" to "https://music.youtube.com/",
            "X-YouTube-Client-Name" to "67",
            "X-YouTube-Client-Version" to "1.20250501.01.00",
        )

        fun parsePlayerStream(jsonText: String): StreamInfo? {
            val root = runCatching { JSONObject(jsonText) }.getOrNull() ?: return null
            val status = root.optJSONObject("playabilityStatus")?.optString("status")
            if (status != null && status != "OK") return null
            val streamingData = root.optJSONObject("streamingData") ?: return null
            val adaptive = streamingData.optJSONArray("adaptiveFormats") ?: return null
            return selectBestAudioFormat(adaptive)
        }

        fun selectBestAudioFormat(formats: JSONArray): StreamInfo? {
            var bestObj: JSONObject? = null
            var bestScore = -1
            for (i in 0 until formats.length()) {
                val f = formats.optJSONObject(i) ?: continue
                val mime = f.optString("mimeType")
                if (!mime.startsWith("audio/", ignoreCase = true)) continue
                if (f.has("signatureCipher") || f.has("cipher")) continue
                val url = f.optString("url").trim()
                if (url.isEmpty()) continue
                val bitrate = f.optInt("averageBitrate", f.optInt("bitrate", 0))
                val isOpus = mime.contains("opus", ignoreCase = true) || mime.contains("webm", ignoreCase = true)
                val score = bitrate + if (isOpus) 16_000 else 0
                if (score > bestScore) {
                    bestScore = score
                    bestObj = f
                }
            }
            val chosen = bestObj ?: return null
            val url = chosen.optString("url").trim()
            val mime = chosen.optString("mimeType").substringBefore(';').trim()
            val bitrateBps = chosen.optInt("averageBitrate", chosen.optInt("bitrate", 0))
            val sampleRate = chosen.optString("audioSampleRate").toIntOrNull() ?: 0
            return StreamInfo(
                url = url,
                mimeType = mime.ifBlank { "audio/mp4" },
                bitrateKbps = if (bitrateBps > 0) bitrateBps / 1000 else 0,
                sampleRateHz = sampleRate,
                isLossless = false,
                sourceId = Track.INNERTUBE_SOURCE_ID,
                sourceName = "YouTube Music",
                expiresAtMs = extractExpiryMs(url),
            )
        }

        fun extractExpiryMs(url: String): Long {
            val match = Regex("""[?&]expire=(\d+)""").find(url) ?: return 0L
            val sec = match.groupValues[1].toLongOrNull() ?: return 0L
            return sec * 1000L
        }

        fun parseDurationMs(raw: String?): Long {
            if (raw.isNullOrBlank()) return 0L
            val parts = raw.trim().split(':').map { it.toLongOrNull() ?: return 0L }
            return when (parts.size) {
                2 -> (parts[0] * 60L + parts[1]) * 1000L
                3 -> (parts[0] * 3600L + parts[1] * 60L + parts[2]) * 1000L
                else -> 0L
            }
        }

        fun parseSearchResult(jsonText: String): SearchResult {
            val root = runCatching { JSONObject(jsonText) }.getOrNull() ?: return SearchResult()
            val tracks = mutableListOf<Track>()
            val albums = mutableListOf<Album>()
            val artists = mutableListOf<Artist>()
            val playlists = mutableListOf<Playlist>()

            val sectionContents = root
                .optJSONObject("contents")
                ?.optJSONObject("tabbedSearchResultsRenderer")
                ?.optJSONArray("tabs")
                ?.optJSONObject(0)
                ?.optJSONObject("tabRenderer")
                ?.optJSONObject("content")
                ?.optJSONObject("sectionListRenderer")
                ?.optJSONArray("contents")
                ?: return SearchResult()

            for (s in 0 until sectionContents.length()) {
                val sec = sectionContents.optJSONObject(s) ?: continue
                val card = sec.optJSONObject("musicCardShelfRenderer")
                if (card != null) {
                    parseCardShelfTrack(card)?.let { tracks.add(it) }
                }
                val shelf = sec.optJSONObject("musicShelfRenderer") ?: continue
                val items = shelf.optJSONArray("contents") ?: continue
                for (i in 0 until items.length()) {
                    val renderer = items.optJSONObject(i)?.optJSONObject("musicResponsiveListItemRenderer") ?: continue
                    val videoId = renderer.optJSONObject("playlistItemData")?.optString("videoId")?.takeIf { it.isNotBlank() }
                    val nav = renderer.optJSONObject("navigationEndpoint")?.optJSONObject("browseEndpoint")
                    val browseId = nav?.optString("browseId").orEmpty()
                    val pageType = nav
                        ?.optJSONObject("browseEndpointContextSupportedConfigs")
                        ?.optJSONObject("browseEndpointContextMusicConfig")
                        ?.optString("pageType")
                        .orEmpty()

                    if (videoId != null) {
                        parseResponsiveTrack(renderer, videoId)?.let { tracks.add(it) }
                    } else if (pageType.contains("ALBUM") || browseId.startsWith("MPREb_")) {
                        parseResponsiveAlbum(renderer, browseId)?.let { albums.add(it) }
                    } else if (pageType.contains("ARTIST") || browseId.startsWith("UC")) {
                        parseResponsiveArtist(renderer, browseId)?.let { artists.add(it) }
                    } else if (pageType.contains("PLAYLIST") || browseId.startsWith("VL") || browseId.startsWith("PL")) {
                        parseResponsivePlaylist(renderer, browseId)?.let { playlists.add(it) }
                    }
                }
            }
            return SearchResult(
                tracks = tracks.distinctBy { it.id },
                albums = albums.distinctBy { it.id },
                artists = artists.distinctBy { it.id },
                playlists = playlists.distinctBy { it.id },
            )
        }

        fun parseHomeShelves(jsonText: String): List<HomeShelf> {
            val root = runCatching { JSONObject(jsonText) }.getOrNull() ?: return emptyList()
            val sections = root
                .optJSONObject("contents")
                ?.optJSONObject("singleColumnBrowseResultsRenderer")
                ?.optJSONArray("tabs")
                ?.optJSONObject(0)
                ?.optJSONObject("tabRenderer")
                ?.optJSONObject("content")
                ?.optJSONObject("sectionListRenderer")
                ?.optJSONArray("contents")
                ?: return emptyList()

            val shelves = mutableListOf<HomeShelf>()
            for (s in 0 until sections.length()) {
                val carousel = sections.optJSONObject(s)?.optJSONObject("musicCarouselShelfRenderer") ?: continue
                val title = runsText(
                    carousel.optJSONObject("header")
                        ?.optJSONObject("musicCarouselShelfBasicHeaderRenderer")
                        ?.optJSONObject("title"),
                ).ifBlank { continue }
                val contents = carousel.optJSONArray("contents") ?: continue
                val items = mutableListOf<ShelfItem>()
                for (i in 0 until contents.length()) {
                    val obj = contents.optJSONObject(i) ?: continue
                    obj.optJSONObject("musicResponsiveListItemRenderer")?.let { r ->
                        val vid = r.optJSONObject("playlistItemData")?.optString("videoId")?.takeIf { it.isNotBlank() }
                        if (vid != null) {
                            parseResponsiveTrack(r, vid)?.let { items.add(ShelfItem.TrackItem(it)) }
                        }
                    }
                    obj.optJSONObject("musicTwoRowItemRenderer")?.let { r ->
                        parseTwoRowItem(r)?.let { items.add(it) }
                    }
                }
                if (items.isNotEmpty()) {
                    shelves.add(HomeShelf(title = title, items = items))
                }
            }
            return shelves
        }

        private fun parseAlbumDetail(albumId: String, jsonText: String): Album? {
            val root = runCatching { JSONObject(jsonText) }.getOrNull() ?: return null
            val header = root.optJSONObject("contents")
                ?.optJSONObject("twoColumnBrowseResultsRenderer")
                ?.optJSONArray("tabs")?.optJSONObject(0)
                ?.optJSONObject("tabRenderer")?.optJSONObject("content")
                ?.optJSONObject("sectionListRenderer")?.optJSONArray("contents")
                ?.optJSONObject(0)?.optJSONObject("musicResponsiveHeaderRenderer")
            val title = runsText(header?.optJSONObject("title")).ifBlank { "Album" }
            val artist = runsText(header?.optJSONObject("straplineTextOne"))
            val artwork = bestThumbnail(header?.optJSONObject("thumbnail"))
            val tracks = mutableListOf<Track>()
            val shelfContents = root.optJSONObject("contents")
                ?.optJSONObject("twoColumnBrowseResultsRenderer")
                ?.optJSONObject("secondaryContents")
                ?.optJSONObject("sectionListRenderer")
                ?.optJSONArray("contents")
                ?.optJSONObject(0)
                ?.optJSONObject("musicShelfRenderer")
                ?.optJSONArray("contents")
            if (shelfContents != null) {
                for (i in 0 until shelfContents.length()) {
                    val r = shelfContents.optJSONObject(i)?.optJSONObject("musicResponsiveListItemRenderer") ?: continue
                    val vid = r.optJSONObject("playlistItemData")?.optString("videoId")?.takeIf { it.isNotBlank() } ?: continue
                    parseResponsiveTrack(r, vid)?.let { t ->
                        tracks.add(
                            t.copy(
                                artist = t.artist.ifBlank { artist },
                                album = title,
                                albumId = albumId,
                                artworkUrl = t.artworkUrl ?: artwork,
                            ),
                        )
                    }
                }
            }
            return Album(id = albumId, title = title, artist = artist, artworkUrl = artwork, trackCount = tracks.size, tracks = tracks)
        }

        private fun parsePlaylistDetail(playlistId: String, jsonText: String): Playlist? {
            val root = runCatching { JSONObject(jsonText) }.getOrNull() ?: return null
            val header = root.optJSONObject("contents")
                ?.optJSONObject("twoColumnBrowseResultsRenderer")
                ?.optJSONArray("tabs")?.optJSONObject(0)
                ?.optJSONObject("tabRenderer")?.optJSONObject("content")
                ?.optJSONObject("sectionListRenderer")?.optJSONArray("contents")
                ?.optJSONObject(0)?.optJSONObject("musicResponsiveHeaderRenderer")
            val title = runsText(header?.optJSONObject("title")).ifBlank { "Playlist" }
            val author = runsText(header?.optJSONObject("straplineTextOne"))
            val artwork = bestThumbnail(header?.optJSONObject("thumbnail"))
            val tracks = mutableListOf<Track>()
            val shelfContents = root.optJSONObject("contents")
                ?.optJSONObject("twoColumnBrowseResultsRenderer")
                ?.optJSONObject("secondaryContents")
                ?.optJSONObject("sectionListRenderer")
                ?.optJSONArray("contents")
                ?.optJSONObject(0)
                ?.optJSONObject("musicPlaylistShelfRenderer")
                ?.optJSONArray("contents")
            if (shelfContents != null) {
                for (i in 0 until shelfContents.length()) {
                    val r = shelfContents.optJSONObject(i)?.optJSONObject("musicResponsiveListItemRenderer") ?: continue
                    val vid = r.optJSONObject("playlistItemData")?.optString("videoId")?.takeIf { it.isNotBlank() } ?: continue
                    parseResponsiveTrack(r, vid)?.let { tracks.add(it) }
                }
            }
            return Playlist(id = playlistId, title = title, author = author, artworkUrl = artwork, trackCount = tracks.size, tracks = tracks)
        }

        internal fun parseRadioTracks(jsonText: String): List<Track> {
            val root = runCatching { JSONObject(jsonText) }.getOrNull() ?: return emptyList()
            val items = root.optJSONObject("contents")
                ?.optJSONObject("singleColumnMusicWatchNextResultsRenderer")
                ?.optJSONObject("tabbedRenderer")
                ?.optJSONObject("watchNextTabbedResultsRenderer")
                ?.optJSONArray("tabs")?.optJSONObject(0)
                ?.optJSONObject("tabRenderer")?.optJSONObject("content")
                ?.optJSONObject("musicQueueRenderer")?.optJSONObject("content")
                ?.optJSONObject("playlistPanelRenderer")?.optJSONArray("contents")
                ?: return emptyList()
            val out = mutableListOf<Track>()
            for (i in 0 until items.length()) {
                val r = items.optJSONObject(i)?.optJSONObject("playlistPanelVideoRenderer") ?: continue
                if (!isOfficialSong(extractMusicVideoType(r))) continue
                val vid = r.optString("videoId").takeIf { it.isNotBlank() } ?: continue
                val title = runsText(r.optJSONObject("title")).ifBlank { continue }
                val bylineObj = r.optJSONObject("longBylineText")
                val bylineParts = runsText(bylineObj).split(" • ").map { it.trim() }.filter { it.isNotEmpty() }
                val artist = bylineParts.getOrNull(0).orEmpty()
                val album = bylineParts.getOrNull(1)?.takeUnless { it.length == 4 && it.all(Char::isDigit) }.orEmpty()
                var artistId: String? = null
                var albumId: String? = null
                val runs = bylineObj?.optJSONArray("runs")
                if (runs != null) {
                    for (j in 0 until runs.length()) {
                        val browse = runs.optJSONObject(j)
                            ?.optJSONObject("navigationEndpoint")?.optJSONObject("browseEndpoint") ?: continue
                        val bid = browse.optString("browseId").takeIf { it.isNotBlank() } ?: continue
                        val pt = browse.optJSONObject("browseEndpointContextSupportedConfigs")
                            ?.optJSONObject("browseEndpointContextMusicConfig")?.optString("pageType").orEmpty()
                        if (artistId == null && (pt.contains("ARTIST") || bid.startsWith("UC"))) artistId = bid
                        if (albumId == null && (pt.contains("ALBUM") || bid.startsWith("MPREb_"))) albumId = bid
                    }
                }
                val explicit = r.optJSONArray("badges")?.toString()?.contains("EXPLICIT") == true
                val dur = parseDurationMs(runsText(r.optJSONObject("lengthText")))
                val thumb = bestThumbnail(r)
                out.add(
                    Track(
                        id = vid,
                        title = title,
                        artist = artist,
                        album = album,
                        albumId = albumId,
                        artistId = artistId,
                        durationMs = dur,
                        artworkUrl = thumb,
                        explicit = explicit,
                    ),
                )
            }
            return out
        }

        private fun parseCardShelfTrack(card: JSONObject): Track? {
            if (!isOfficialSong(extractMusicVideoType(card))) return null
            val nav = card.optJSONObject("title")?.optJSONArray("runs")?.optJSONObject(0)
                ?.optJSONObject("navigationEndpoint")?.optJSONObject("watchEndpoint")
            val vid = nav?.optString("videoId")?.takeIf { it.isNotBlank() } ?: return null
            val title = runsText(card.optJSONObject("title")).ifBlank { return null }
            val subtitleObj = card.optJSONObject("subtitle")
            val parts = runsText(subtitleObj).split(" • ").map { it.trim() }.filter { it.isNotEmpty() }
            if (parts.any { it.equals("Video", true) || it.equals("Episode", true) }) return null
            val clean = parts.filterNot { it.equals("Song", true) || it.equals("Single", true) }
            val artist = clean.getOrNull(0).orEmpty()
            val album = clean.getOrNull(1)?.takeUnless { ':' in it || (it.length == 4 && it.all(Char::isDigit)) }.orEmpty()
            val dur = parts.lastOrNull()?.takeIf { ':' in it }?.let(::parseDurationMs) ?: 0L
            val explicit = card.optJSONArray("subtitleBadges")?.toString()?.contains("EXPLICIT") == true
            return Track(
                id = vid,
                title = title,
                artist = artist,
                album = album,
                durationMs = dur,
                artworkUrl = bestThumbnail(card.optJSONObject("thumbnail")),
                explicit = explicit,
            )
        }

        private fun parseArtistDetail(artistId: String, jsonText: String): Artist? {
            val root = runCatching { JSONObject(jsonText) }.getOrNull() ?: return null
            val header = root.optJSONObject("header")?.optJSONObject("musicImmersiveHeaderRenderer")
                ?: root.optJSONObject("header")?.optJSONObject("musicVisualHeaderRenderer")
            val name = runsText(header?.optJSONObject("title")).ifBlank { "Artist" }
            val subscribers = runsText(
                header?.optJSONObject("subscriptionButton")
                    ?.optJSONObject("subscribeButtonRenderer")
                    ?.optJSONObject("subscriberCountText"),
            ).ifBlank { null }
            val artwork = bestThumbnail(header?.optJSONObject("thumbnail"))

            val sections = root.optJSONObject("contents")
                ?.optJSONObject("singleColumnBrowseResultsRenderer")
                ?.optJSONArray("tabs")?.optJSONObject(0)
                ?.optJSONObject("tabRenderer")?.optJSONObject("content")
                ?.optJSONObject("sectionListRenderer")?.optJSONArray("contents")

            val topSongs = mutableListOf<Track>()
            val albums = mutableListOf<Album>()
            val singles = mutableListOf<Album>()
            if (sections != null) {
                for (s in 0 until sections.length()) {
                    val sec = sections.optJSONObject(s) ?: continue
                    sec.optJSONObject("musicShelfRenderer")?.optJSONArray("contents")?.let { items ->
                        for (i in 0 until items.length()) {
                            val r = items.optJSONObject(i)?.optJSONObject("musicResponsiveListItemRenderer") ?: continue
                            val vid = r.optJSONObject("playlistItemData")?.optString("videoId")?.takeIf { it.isNotBlank() } ?: continue
                            parseResponsiveTrack(r, vid)?.let { t ->
                                topSongs.add(t.copy(artist = t.artist.ifBlank { name }, artistId = t.artistId ?: artistId))
                            }
                        }
                    }
                    sec.optJSONObject("musicCarouselShelfRenderer")?.let { carousel ->
                        val title = runsText(
                            carousel.optJSONObject("header")
                                ?.optJSONObject("musicCarouselShelfBasicHeaderRenderer")
                                ?.optJSONObject("title"),
                        ).lowercase()
                        val items = carousel.optJSONArray("contents") ?: return@let
                        for (i in 0 until items.length()) {
                            val r = items.optJSONObject(i)?.optJSONObject("musicTwoRowItemRenderer") ?: continue
                            val item = parseTwoRowItem(r) as? ShelfItem.AlbumItem ?: continue
                            if ("single" in title || "ep" in title) {
                                singles.add(item.album.copy(artist = item.album.artist.ifBlank { name }, artistId = artistId))
                            } else if ("album" in title || "release" in title) {
                                albums.add(item.album.copy(artist = item.album.artist.ifBlank { name }, artistId = artistId))
                            }
                        }
                    }
                }
            }
            return Artist(
                id = artistId,
                name = name,
                artworkUrl = artwork,
                subscribers = subscribers,
                topSongs = topSongs,
                albums = albums,
                singles = singles,
            )
        }

        private fun parseResponsiveTrack(renderer: JSONObject, videoId: String): Track? {
            if (!isOfficialSong(extractMusicVideoType(renderer))) return null
            val cols = renderer.optJSONArray("flexColumns") ?: return null
            val title = flexColumnText(cols, 0).ifBlank { return null }
            val meta = flexColumnText(cols, 1)
            val rawParts = meta.split(" • ").map { it.trim() }.filter { it.isNotEmpty() }
            if (rawParts.any { it.equals("Video", true) || it.equals("Episode", true) || it.equals("Podcast", true) }) {
                return null
            }
            val parts = rawParts
                .filterNot { it.equals("Song", true) || it.equals("Video", true) || it.equals("Single", true) }
            val artist = parts.getOrNull(0).orEmpty()
            val durRaw = parts.lastOrNull()?.takeIf { ':' in it } ?: fixedDurationText(renderer)
            val album = if (parts.size >= 3 || (parts.size == 2 && ':' !in parts[1])) parts[1] else ""
            val thumb = bestThumbnail(renderer.optJSONObject("thumbnail"))
            val explicit = renderer.optJSONArray("badges")?.toString()?.contains("EXPLICIT") == true

            // Extract browseIds for "Go to Artist" and "Go to Album" actions.
            var artistId: String? = null
            var albumId: String? = null
            val runs = cols.optJSONObject(1)
                ?.optJSONObject("musicResponsiveListItemFlexColumnRenderer")
                ?.optJSONObject("text")?.optJSONArray("runs")
            if (runs != null) {
                for (i in 0 until runs.length()) {
                    val browse = runs.optJSONObject(i)
                        ?.optJSONObject("navigationEndpoint")?.optJSONObject("browseEndpoint") ?: continue
                    val bid = browse.optString("browseId").takeIf { it.isNotBlank() } ?: continue
                    val pt = browse.optJSONObject("browseEndpointContextSupportedConfigs")
                        ?.optJSONObject("browseEndpointContextMusicConfig")?.optString("pageType").orEmpty()
                    if (artistId == null && (pt.contains("ARTIST") || bid.startsWith("UC"))) artistId = bid
                    if (albumId == null && (pt.contains("ALBUM") || bid.startsWith("MPREb_"))) albumId = bid
                }
            }
            return Track(
                id = videoId,
                title = title,
                artist = artist,
                album = album,
                albumId = albumId,
                artistId = artistId,
                durationMs = parseDurationMs(durRaw),
                artworkUrl = thumb,
                explicit = explicit,
            )
        }

        private fun parseResponsiveAlbum(renderer: JSONObject, browseId: String): Album? {
            if (browseId.isBlank()) return null
            val cols = renderer.optJSONArray("flexColumns") ?: return null
            val title = flexColumnText(cols, 0).ifBlank { return null }
            val parts = flexColumnText(cols, 1).split(" • ").map { it.trim() }
            val artist = parts.getOrNull(1).orEmpty()
            val year = parts.lastOrNull()?.takeIf { it.length == 4 && it.all(Char::isDigit) }
            return Album(id = browseId, title = title, artist = artist, year = year, artworkUrl = bestThumbnail(renderer.optJSONObject("thumbnail")))
        }

        private fun parseResponsiveArtist(renderer: JSONObject, browseId: String): Artist? {
            if (browseId.isBlank()) return null
            val cols = renderer.optJSONArray("flexColumns") ?: return null
            val name = flexColumnText(cols, 0).ifBlank { return null }
            return Artist(id = browseId, name = name, artworkUrl = bestThumbnail(renderer.optJSONObject("thumbnail")))
        }

        private fun parseResponsivePlaylist(renderer: JSONObject, browseId: String): Playlist? {
            if (browseId.isBlank()) return null
            val cols = renderer.optJSONArray("flexColumns") ?: return null
            val title = flexColumnText(cols, 0).ifBlank { return null }
            val author = flexColumnText(cols, 1).split(" • ").firstOrNull().orEmpty()
            return Playlist(id = browseId, title = title, author = author, artworkUrl = bestThumbnail(renderer.optJSONObject("thumbnail")))
        }

        private fun parseTwoRowItem(r: JSONObject): ShelfItem? {
            val title = runsText(r.optJSONObject("title")).ifBlank { return null }
            val subtitle = runsText(r.optJSONObject("subtitle"))
            val thumb = bestThumbnail(r.optJSONObject("thumbnailRenderer"))
            val nav = r.optJSONObject("navigationEndpoint")
            val watchVid = nav?.optJSONObject("watchEndpoint")?.optString("videoId")?.takeIf { it.isNotBlank() }
            if (watchVid != null) {
                if (!isOfficialSong(extractMusicVideoType(r))) return null
                val parts = subtitle.split(" • ").map { it.trim() }.filter { it.isNotEmpty() }
                    .filterNot { it.equals("Song", true) || it.equals("Single", true) }
                val artist = parts.getOrNull(0).orEmpty()
                val album = parts.getOrNull(1)?.takeUnless { ':' in it || (it.length == 4 && it.all(Char::isDigit)) }.orEmpty()
                val explicit = r.optJSONArray("subtitleBadges")?.toString()?.contains("EXPLICIT") == true
                return ShelfItem.TrackItem(Track(id = watchVid, title = title, artist = artist, album = album, artworkUrl = thumb, explicit = explicit))
            }
            val browse = nav?.optJSONObject("browseEndpoint") ?: return null
            val id = browse.optString("browseId").takeIf { it.isNotBlank() } ?: return null
            val pageType = browse.optJSONObject("browseEndpointContextSupportedConfigs")
                ?.optJSONObject("browseEndpointContextMusicConfig")?.optString("pageType").orEmpty()
            return when {
                pageType.contains("ALBUM") || id.startsWith("MPREb_") ->
                    ShelfItem.AlbumItem(Album(id = id, title = title, artist = subtitle.substringBefore(" • ").trim(), artworkUrl = thumb))
                pageType.contains("ARTIST") || id.startsWith("UC") ->
                    ShelfItem.ArtistItem(Artist(id = id, name = title, artworkUrl = thumb))
                else ->
                    ShelfItem.PlaylistItem(Playlist(id = id, title = title, author = subtitle.substringBefore(" • ").trim(), artworkUrl = thumb))
            }
        }

        private fun flexColumnText(cols: JSONArray, index: Int): String {
            val textObj = cols.optJSONObject(index)
                ?.optJSONObject("musicResponsiveListItemFlexColumnRenderer")
                ?.optJSONObject("text")
            return runsText(textObj)
        }

        private fun fixedDurationText(renderer: JSONObject): String? {
            val cols = renderer.optJSONArray("fixedColumns") ?: return null
            val textObj = cols.optJSONObject(0)
                ?.optJSONObject("musicResponsiveListItemFixedColumnRenderer")
                ?.optJSONObject("text")
            return runsText(textObj).takeIf { it.isNotBlank() }
        }

        private fun runsText(obj: JSONObject?): String {
            val runs = obj?.optJSONArray("runs") ?: return ""
            return buildString {
                for (i in 0 until runs.length()) {
                    append(runs.optJSONObject(i)?.optString("text").orEmpty())
                }
            }.trim()
        }

        internal fun upgradeYtThumb(url: String?): String? {
            if (url.isNullOrBlank()) return url
            if (!url.contains("googleusercontent.com") && !url.contains("ggpht.com")) return url
            return Regex("""=w\d+-h\d+""").replace(url, "=w600-h600")
        }

        private fun bestThumbnail(container: JSONObject?): String? {
            if (container == null) return null
            val arr = container.optJSONObject("musicThumbnailRenderer")
                ?.optJSONObject("thumbnail")?.optJSONArray("thumbnails")
                ?: container.optJSONObject("croppedSquareThumbnailRenderer")
                    ?.optJSONObject("thumbnail")?.optJSONArray("thumbnails")
                ?: container.optJSONObject("thumbnail")?.optJSONArray("thumbnails")
                ?: container.optJSONArray("thumbnails")
                ?: return null
            var bestUrl: String? = null
            var bestW = -1
            for (i in 0 until arr.length()) {
                val t = arr.optJSONObject(i) ?: continue
                val w = t.optInt("width", 0)
                val u = t.optString("url").takeIf { it.isNotBlank() } ?: continue
                if (w >= bestW) {
                    bestW = w
                    bestUrl = u
                }
            }
            return upgradeYtThumb(bestUrl)
        }
    }
}
