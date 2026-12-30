package com.lyrq.player.data.sources

import com.lyrq.player.core.SearchFilter
import com.lyrq.player.core.SearchResult
import com.lyrq.player.core.StreamInfo
import com.lyrq.player.core.Track
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

class SourceResolverTest {
    private class FakeSource(
        override val sourceId: String,
        override val displayName: String,
        private val stream: StreamInfo? = null,
        private val throwsOnResolve: Boolean = false,
    ) : MusicSource {
        override suspend fun search(query: String, filter: SearchFilter) = SearchResult()
        override suspend fun resolveStream(track: Track): StreamInfo? {
            if (throwsOnResolve) error("boom")
            return stream
        }
    }

    private val track = Track(id = "yt1", title = "Song", artist = "Artist")

    @Test
    fun resolveStream_prefersFirstMatchingAddon() = runTest {
        val flac = StreamInfo(url = "https://addon/song.flac", isLossless = true, sourceId = "a1", sourceName = "Addon 1")
        val yt = StreamInfo(url = "https://yt/song.webm", sourceId = "innertube", sourceName = "YouTube Music")
        val resolver = SourceResolver(
            addonSourcesProvider = { listOf(FakeSource("a1", "Addon 1", stream = flac)) },
            fallbackSource = FakeSource("innertube", "YouTube Music", stream = yt),
        )
        val result = resolver.resolveStream(track)
        assertNotNull(result)
        assertEquals("a1", result!!.sourceId)
        assertEquals("https://addon/song.flac", result.url)
    }

    @Test
    fun resolveStream_fallsBackToInnerTubeWhenAddonErrorsOrMisses() = runTest {
        val yt = StreamInfo(url = "https://yt/song.webm", sourceId = "innertube", sourceName = "YouTube Music")
        val resolver = SourceResolver(
            addonSourcesProvider = {
                listOf(
                    FakeSource("bad", "Broken Addon", throwsOnResolve = true),
                    FakeSource("miss", "Empty Addon", stream = null),
                )
            },
            fallbackSource = FakeSource("innertube", "YouTube Music", stream = yt),
        )
        val result = resolver.resolveStream(track)
        assertNotNull(result)
        assertEquals("innertube", result!!.sourceId)
    }
}
