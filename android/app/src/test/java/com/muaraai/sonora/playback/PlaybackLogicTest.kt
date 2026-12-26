package com.muaraai.sonora.playback

import com.muaraai.sonora.data.db.TrackSource
import com.muaraai.sonora.domain.model.Track
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PlaybackLogicTest {

    private fun track(id: String) = Track(
        id = id,
        source = TrackSource.YOUTUBE,
        title = "Title $id",
        artist = "Artist"
    )

    @Test
    fun queueManager_playNextPreservesExistingManualQueue() {
        val qm = QueueManager()
        qm.setQueue(listOf(track("1"), track("2"), track("3")), startIndex = 0)
        qm.playNext(track("99"))

        assertEquals(listOf("1", "99", "2", "3"), qm.items.map { it.id })
        assertEquals("1", qm.currentTrack?.id)
    }

    @Test
    fun queueManager_moveUpdatesCurrentIndex() {
        val qm = QueueManager()
        qm.setQueue(listOf(track("1"), track("2"), track("3")), startIndex = 0)
        qm.move(fromIndex = 2, toIndex = 0)

        assertEquals(listOf("3", "1", "2"), qm.items.map { it.id })
        assertEquals("1", qm.currentTrack?.id)
        assertEquals(1, qm.currentIndex)
    }

    @Test
    fun sessionTracker_ignoresPausedTime() {
        var now = 0L
        val tracker = ListeningSessionTracker(clockMs = { now }, minFlushMs = 1000L)
        tracker.onTrackStarted(track("1"), isPlaying = true)
        now = 10_000L
        tracker.onIsPlayingChanged(false)
        now = 60_000L // paused for 50s
        tracker.onIsPlayingChanged(true)
        now = 75_000L
        val completed = tracker.flush()

        assertEquals(25_000L, completed?.listenedMs)
    }

    @Test
    fun sessionTracker_dropsSubSecondBounce() {
        var now = 0L
        val tracker = ListeningSessionTracker(clockMs = { now }, minFlushMs = 1000L)
        tracker.onTrackStarted(track("1"), isPlaying = true)
        now = 400L

        assertNull(tracker.flush())
    }
}
