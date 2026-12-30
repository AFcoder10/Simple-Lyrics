package com.lyrq.player.data.sources

import com.lyrq.player.core.Track
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AddonClientTest {
    @Test
    fun normalizeBaseUrl_stripsManifestAndTrailingSlash() {
        assertEquals(
            "https://music.example.com/plex-1/abc",
            AddonClient.normalizeBaseUrl("https://music.example.com/plex-1/abc/manifest.json"),
        )
        assertEquals(
            "http://192.168.1.10:8080",
            AddonClient.normalizeBaseUrl("http://192.168.1.10:8080/"),
        )
        assertEquals(
            "https://example.org",
            AddonClient.normalizeBaseUrl("example.org?foo=bar"),
        )
    }

    @Test
    fun parseManifest_readsCapabilitiesAndAuthFlag() {
        val json = """
            {
              "id": "app.test.navidrome",
              "name": "My Navidrome",
              "version": "2.1.0",
              "description": "Self-hosted FLAC library",
              "bitchordAuth": { "version": 1 },
              "resources": ["search", "stream"],
              "endpoints": {
                "search": "/api/search",
                "stream": "/api/audio"
              }
            }
        """.trimIndent()
        val m = AddonClient.parseManifest(json, "https://nav.example.com/manifest.json")
        assertEquals("app.test.navidrome", m.id)
        assertEquals("My Navidrome", m.name)
        assertEquals("2.1.0", m.version)
        assertEquals("https://nav.example.com", m.baseUrl)
        assertEquals("/api/search", m.searchPath)
        assertEquals("/api/audio", m.streamPath)
        assertTrue(m.supportsSearch)
        assertTrue(m.supportsStream)
        assertTrue(m.supportsAuth)
    }

    @Test
    fun parseSearchTracks_handlesMultipleAddonShapes() {
        val manifest = AddonClient.parseManifest("""{"id":"a1","name":"Addon"}""", "https://addon.test")
        val json = """
            {
              "results": [
                {
                  "id": "t1",
                  "title": "After Hours",
                  "artists": [{"name": "The Weeknd"}],
                  "album": {"title": "After Hours"},
                  "duration": 361,
                  "cover": "/img/t1.jpg",
                  "url": "/stream/t1.flac"
                }
              ]
            }
        """.trimIndent()
        val tracks = AddonClient.parseSearchTracks(json, manifest)
        assertEquals(1, tracks.size)
        val t = tracks.first()
        assertEquals("t1", t.id)
        assertEquals("After Hours", t.title)
        assertEquals("The Weeknd", t.artist)
        assertEquals(361_000L, t.durationMs)
        assertEquals("https://addon.test/img/t1.jpg", t.artworkUrl)
        assertEquals("https://addon.test/stream/t1.flac", t.streamUrl)
        assertEquals("a1", t.sourceId)
    }

    @Test
    fun parseStreamInfo_detectsLosslessAndHiResBadge() {
        val manifest = AddonClient.parseManifest("""{"id":"hi","name":"HiRes"}""", "https://hires.test")
        val json = """
            {
              "url": "/audio/123.flac",
              "mimeType": "audio/flac",
              "bitDepth": 24,
              "sampleRateHz": 192000,
              "isLossless": true
            }
        """.trimIndent()
        val info = AddonClient.parseStreamInfo(json, manifest)
        assertNotNull(info)
        assertTrue(info!!.isLossless)
        assertEquals("Hi-Res 24/192", info.qualityBadge)
        assertEquals("https://hires.test/audio/123.flac", info.url)
    }

    @Test
    fun scoreMatch_prefersExactAndPenalizesVariantsOrWrongDuration() {
        val target = Track(id = "1", title = "Blinding Lights", artist = "The Weeknd", durationMs = 200_000L)
        val exact = Track(id = "2", title = "Blinding Lights (Official Audio)", artist = "The Weeknd", durationMs = 201_000L)
        val live = Track(id = "3", title = "Blinding Lights (Live)", artist = "The Weeknd", durationMs = 200_000L)
        val wrongLen = Track(id = "4", title = "Blinding Lights", artist = "The Weeknd", durationMs = 250_000L)

        assertTrue(AddonClient.scoreMatch(target, exact) >= 0.90)
        assertTrue(AddonClient.scoreMatch(target, live) < AddonClient.MIN_MATCH_SCORE)
        assertTrue(AddonClient.scoreMatch(target, wrongLen) < AddonClient.MIN_MATCH_SCORE)
        assertFalse(AddonClient.parseManifest("""{"id":"x","name":"X"}""", "https://x.test").supportsAuth)
        assertNull(AddonClient.parseStreamInfo("not json", AddonClient.parseManifest("""{"id":"x"}""", "https://x.test")))
    }
}
