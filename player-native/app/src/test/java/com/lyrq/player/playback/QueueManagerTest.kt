package com.lyrq.player.playback

import com.lyrq.player.core.Track
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class QueueManagerTest {
    private fun track(id: String) = Track(
        id = id,
        title = "Title $id",
        artist = "Artist $id",
        durationMs = 180_000L,
    )

    private class MemoryPersistence : QueuePersistence {
        var saved: QueueState? = null
        override fun save(state: QueueState) {
            saved = state
        }
        override fun load(): QueueState? = saved
    }

    @Test
    fun playTracksSetsCurrentAndOriginalOrder() {
        val qm = QueueManager()
        val list = listOf(track("1"), track("2"), track("3"))
        val state = qm.playTracks(list, startIndex = 1)
        assertEquals(3, state.items.size)
        assertEquals(1, state.currentIndex)
        assertEquals("2", state.currentTrack?.id)
        assertEquals(list, state.originalItems)
    }

    @Test
    fun playNextAndAddToQueueInsertInExpectedPositions() {
        val qm = QueueManager()
        qm.playTracks(listOf(track("1"), track("2")), startIndex = 0)
        qm.playNext(track("next"))
        qm.addToQueue(track("end"))
        assertEquals(listOf("1", "next", "2", "end"), qm.state.value.items.map { it.id })
        assertEquals(0, qm.state.value.currentIndex)
    }

    @Test
    fun moveUpdatesCurrentIndexCorrectly() {
        val qm = QueueManager()
        qm.playTracks(listOf(track("a"), track("b"), track("c"), track("d")), startIndex = 1)
        // Move "a" (0) after "b" (1) -> ["b", "a", "c", "d"], current stays "b" at 0
        qm.move(0, 1)
        assertEquals(listOf("b", "a", "c", "d"), qm.state.value.items.map { it.id })
        assertEquals(0, qm.state.value.currentIndex)
        // Move current "b" (0) to index 2 -> ["a", "c", "b", "d"], current is 2
        qm.move(0, 2)
        assertEquals(listOf("a", "c", "b", "d"), qm.state.value.items.map { it.id })
        assertEquals(2, qm.state.value.currentIndex)
    }

    @Test
    fun removeAdjustsCurrentIndexAndHandlesEmpty() {
        val qm = QueueManager()
        qm.playTracks(listOf(track("a"), track("b"), track("c")), startIndex = 1)
        qm.remove(0)
        assertEquals(listOf("b", "c"), qm.state.value.items.map { it.id })
        assertEquals(0, qm.state.value.currentIndex)
        qm.remove(0)
        assertEquals(listOf("c"), qm.state.value.items.map { it.id })
        assertEquals(0, qm.state.value.currentIndex)
        qm.remove(0)
        assertTrue(qm.state.value.isEmpty)
        assertEquals(-1, qm.state.value.currentIndex)
    }

    @Test
    fun shuffleKeepsCurrentFirstAndUnshuffleRestoresOriginalOrder() {
        val qm = QueueManager(random = Random(42))
        val list = listOf(track("1"), track("2"), track("3"), track("4"), track("5"))
        qm.playTracks(list, startIndex = 2)

        val shuffled = qm.toggleShuffle()
        assertTrue(shuffled.shuffleEnabled)
        assertEquals(0, shuffled.currentIndex)
        assertEquals("3", shuffled.currentTrack?.id)
        assertEquals(5, shuffled.items.size)

        val restored = qm.toggleShuffle()
        assertFalse(restored.shuffleEnabled)
        assertEquals(listOf("1", "2", "3", "4", "5"), restored.items.map { it.id })
        assertEquals(2, restored.currentIndex)
        assertEquals("3", restored.currentTrack?.id)
    }

    @Test
    fun repeatModeControlsNextIndex() {
        val qm = QueueManager()
        qm.playTracks(listOf(track("1"), track("2")), startIndex = 1)

        // OFF at end -> null
        assertNull(qm.nextIndex(auto = true))
        assertNull(qm.nextIndex(auto = false))

        // ALL at end -> wraps to 0
        qm.cycleRepeatMode()
        assertEquals(RepeatMode.ALL, qm.state.value.repeatMode)
        assertEquals(0, qm.nextIndex(auto = true))
        assertEquals(0, qm.nextIndex(auto = false))

        // ONE at end -> auto repeats 1, manual skip returns null
        qm.cycleRepeatMode()
        assertEquals(RepeatMode.ONE, qm.state.value.repeatMode)
        assertEquals(1, qm.nextIndex(auto = true))
        assertNull(qm.nextIndex(auto = false))
    }

    @Test
    fun previousActionRestartsPastThresholdAndWrapsOnRepeatAll() {
        val qm = QueueManager()
        qm.playTracks(listOf(track("1"), track("2"), track("3")), startIndex = 1)

        assertEquals(PreviousAction.RestartCurrent, qm.previousAction(3_001L))
        assertEquals(PreviousAction.GoTo(0), qm.previousAction(2_500L))

        qm.onTrackChanged(0)
        assertEquals(PreviousAction.RestartCurrent, qm.previousAction(500L))
        qm.setRepeatMode(RepeatMode.ALL)
        assertEquals(PreviousAction.GoTo(2), qm.previousAction(500L))
    }

    @Test
    fun appendRadioTracksDeduplicatesAgainstExistingQueue() {
        val qm = QueueManager()
        qm.playTracks(listOf(track("1"), track("2")), startIndex = 1)
        val added = qm.appendRadioTracks(listOf(track("2"), track("3"), track("3"), track("4")))
        assertEquals(listOf("3", "4"), added.map { it.id })
        assertEquals(listOf("1", "2", "3", "4"), qm.state.value.items.map { it.id })
    }

    @Test
    fun jsonCodecRoundTripsStateCleanly() {
        val original = QueueState(
            items = listOf(track("1").copy(artworkUrl = "https://img/1.jpg", explicit = true), track("2")),
            originalItems = listOf(track("2"), track("1").copy(artworkUrl = "https://img/1.jpg", explicit = true)),
            currentIndex = 1,
            shuffleEnabled = true,
            repeatMode = RepeatMode.ALL,
            autoRadioEnabled = false,
            lastPositionMs = 42_500L,
        )
        val encoded = QueueJsonCodec.encode(original)
        val decoded = QueueJsonCodec.decode(encoded)
        assertNotNull(decoded)
        assertEquals(original, decoded)
    }

    @Test
    fun persistenceRestoresQueueAcrossInstances() {
        val store = MemoryPersistence()
        val first = QueueManager(store)
        first.playTracks(listOf(track("a"), track("b")), startIndex = 1)
        first.updatePosition(12_345L)
        first.setRepeatMode(RepeatMode.ALL)

        val second = QueueManager(store)
        val restored = second.restore()
        assertEquals(listOf("a", "b"), restored.items.map { it.id })
        assertEquals(1, restored.currentIndex)
        assertEquals(12_345L, restored.lastPositionMs)
        assertEquals(RepeatMode.ALL, restored.repeatMode)
    }
}
