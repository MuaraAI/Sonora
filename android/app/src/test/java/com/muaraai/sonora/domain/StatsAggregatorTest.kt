package com.muaraai.sonora.domain

import com.muaraai.sonora.data.db.ListeningEventEntity
import com.muaraai.sonora.data.db.TrackSource
import com.muaraai.sonora.domain.model.StatsPeriod
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Instant
import java.time.ZoneId

class StatsAggregatorTest {

    private fun event(
        trackId: String,
        title: String,
        artist: String,
        source: String,
        isoInstant: String,
        listenedMs: Long
    ) = ListeningEventEntity(
        trackId = trackId,
        trackTitle = title,
        artist = artist,
        source = source,
        startedAtEpochMs = Instant.parse(isoInstant).toEpochMilli(),
        listenedMs = listenedMs
    )

    @Test
    fun aggregate_todayRespectsWibVsUtcMidnightBoundary() {
        // 2026-12-26T18:00:00Z is 2026-12-27 01:00:00 in Asia/Jakarta (WIB, UTC+7)
        val lateUtc = event("t1", "Midnight Track", "Artist A", TrackSource.YOUTUBE, "2026-12-26T18:00:00Z", 180_000L)
        val now = Instant.parse("2026-12-27T02:00:00Z") // Dec 27 09:00 WIB / Dec 27 02:00 UTC

        val wibStats = StatsAggregator.aggregate(
            events = listOf(lateUtc),
            period = StatsPeriod.TODAY,
            zoneId = ZoneId.of("Asia/Jakarta"),
            now = now
        )
        val utcStats = StatsAggregator.aggregate(
            events = listOf(lateUtc),
            period = StatsPeriod.TODAY,
            zoneId = ZoneId.of("UTC"),
            now = now
        )

        assertEquals(180_000L, wibStats.totalListenedMs)
        assertEquals(0L, utcStats.totalListenedMs)
    }

    @Test
    fun aggregate_computesSourceSplitAndRanking() {
        val events = listOf(
            event("yt:1", "Online Song", "Artist A", TrackSource.YOUTUBE, "2026-12-26T10:00:00Z", 300_000L),
            event("yt:1", "Online Song", "Artist A", TrackSource.YOUTUBE, "2026-12-26T11:00:00Z", 120_000L),
            event("local:1", "Offline MP3", "Artist B", TrackSource.LOCAL, "2026-12-26T12:00:00Z", 200_000L)
        )
        val summary = StatsAggregator.aggregate(
            events = events,
            period = StatsPeriod.ALL_TIME,
            zoneId = ZoneId.of("Asia/Jakarta"),
            now = Instant.parse("2026-12-26T13:00:00Z")
        )

        assertEquals(620_000L, summary.totalListenedMs)
        assertEquals(420_000L, summary.youtubeMs)
        assertEquals(200_000L, summary.localMs)
        assertEquals("yt:1", summary.topTracks.first().key)
        assertEquals(2, summary.topTracks.first().playCount)
        assertEquals("Artist A", summary.topArtists.first().key)
    }

    @Test
    fun aggregate_countsConsecutiveStreakInUserZone() {
        val wib = ZoneId.of("Asia/Jakarta")
        val events = listOf(
            // Dec 25 WIB
            event("t1", "A", "X", TrackSource.LOCAL, "2026-12-25T05:00:00Z", 60_000L),
            // Dec 26 WIB (late night UTC Dec 25 18:00Z = Dec 26 01:00 WIB)
            event("t1", "A", "X", TrackSource.LOCAL, "2026-12-25T18:00:00Z", 60_000L),
            // Dec 27 WIB
            event("t1", "A", "X", TrackSource.LOCAL, "2026-12-27T01:00:00Z", 60_000L)
        )
        val summary = StatsAggregator.aggregate(
            events = events,
            period = StatsPeriod.ALL_TIME,
            zoneId = wib,
            now = Instant.parse("2026-12-27T03:00:00Z")
        )
        assertEquals(3, summary.streakDays)
    }

    @Test
    fun formatters_renderCleanHumanAndMonoStrings() {
        assertEquals("1h 25m", StatsAggregator.formatDurationHuman(85 * 60_000L))
        assertEquals("12m", StatsAggregator.formatDurationHuman(12 * 60_000L))
        assertEquals("3:45", StatsAggregator.formatTimerMono(225_000L))
        assertEquals("1:02:03", StatsAggregator.formatTimerMono(3723_000L))
    }
}
