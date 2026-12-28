package com.muaraai.sonora.domain

import com.muaraai.sonora.data.db.ListeningEventEntity
import com.muaraai.sonora.data.db.TrackSource
import com.muaraai.sonora.domain.model.RankedStat
import com.muaraai.sonora.domain.model.StatsPeriod
import com.muaraai.sonora.domain.model.StatsSummary
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAdjusters
import java.util.Locale

enum class StatsSourceFilter(val label: String) {
    ALL("All"),
    YOUTUBE("YouTube"),
    LOCAL("Local")
}

object StatsAggregator {

    fun aggregate(
        events: List<ListeningEventEntity>,
        period: StatsPeriod,
        zoneId: ZoneId,
        now: Instant = Instant.now(),
        topLimit: Int = 5,
        sourceFilter: StatsSourceFilter = StatsSourceFilter.ALL
    ): StatsSummary {
        val nowLocalDate = now.atZone(zoneId).toLocalDate()
        val windowStartDate: LocalDate? = when (period) {
            StatsPeriod.TODAY -> nowLocalDate
            StatsPeriod.THIS_WEEK -> nowLocalDate.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
            StatsPeriod.THIS_MONTH -> nowLocalDate.withDayOfMonth(1)
            StatsPeriod.ALL_TIME -> null
        }

        val filtered = events.filter { event ->
            if (event.listenedMs <= 0L) return@filter false
            when (sourceFilter) {
                StatsSourceFilter.LOCAL -> if (event.source != TrackSource.LOCAL) return@filter false
                StatsSourceFilter.YOUTUBE -> if (event.source != TrackSource.YOUTUBE) return@filter false
                StatsSourceFilter.ALL -> Unit
            }
            if (windowStartDate == null) return@filter true
            val eventDate = Instant.ofEpochMilli(event.startedAtEpochMs).atZone(zoneId).toLocalDate()
            !eventDate.isBefore(windowStartDate) && !eventDate.isAfter(nowLocalDate)
        }

        val totalMs = filtered.sumOf { it.listenedMs }
        val localMs = filtered.filter { it.source == TrackSource.LOCAL }.sumOf { it.listenedMs }
        val youtubeMs = filtered.filter { it.source == TrackSource.YOUTUBE }.sumOf { it.listenedMs }

        val topTracks = filtered
            .groupBy { it.trackId }
            .map { (trackId, items) ->
                val sample = items.first()
                RankedStat(
                    key = trackId,
                    title = sample.trackTitle,
                    subtitle = sample.artist,
                    listenedMs = items.sumOf { it.listenedMs },
                    playCount = items.size
                )
            }
            .sortedByDescending { it.listenedMs }
            .take(topLimit)

        val topArtists = filtered
            .groupBy { it.artist.trim().ifBlank { "Unknown Artist" }.lowercase(Locale.ROOT) }
            .map { (_, items) ->
                val displayArtist = items
                    .map { it.artist.trim().ifBlank { "Unknown Artist" } }
                    .groupingBy { it }
                    .eachCount()
                    .maxByOrNull { it.value }
                    ?.key ?: "Unknown Artist"
                RankedStat(
                    key = displayArtist,
                    title = displayArtist,
                    subtitle = if (items.size == 1) "1 play" else "${items.size} plays",
                    listenedMs = items.sumOf { it.listenedMs },
                    playCount = items.size
                )
            }
            .sortedByDescending { it.listenedMs }
            .take(topLimit)

        val activeDates = events
            .filter { event ->
                event.listenedMs > 0L && when (sourceFilter) {
                    StatsSourceFilter.LOCAL -> event.source == TrackSource.LOCAL
                    StatsSourceFilter.YOUTUBE -> event.source == TrackSource.YOUTUBE
                    StatsSourceFilter.ALL -> true
                }
            }
            .map { Instant.ofEpochMilli(it.startedAtEpochMs).atZone(zoneId).toLocalDate() }
            .toSet()

        val streakDays = computeStreak(activeDates, nowLocalDate)

        return StatsSummary(
            totalListenedMs = totalMs,
            localMs = localMs,
            youtubeMs = youtubeMs,
            streakDays = streakDays,
            topTracks = topTracks,
            topArtists = topArtists,
            zoneId = zoneId.id,
            period = period
        )
    }

    private fun computeStreak(activeDates: Set<LocalDate>, today: LocalDate): Int {
        if (activeDates.isEmpty()) return 0
        var cursor = when {
            activeDates.contains(today) -> today
            activeDates.contains(today.minusDays(1)) -> today.minusDays(1)
            else -> return 0
        }
        var streak = 0
        while (activeDates.contains(cursor)) {
            streak++
            cursor = cursor.minusDays(1)
        }
        return streak
    }

    fun formatDurationHuman(durationMs: Long): String {
        if (durationMs in 1L..59_999L) return "<1m"
        val totalMinutes = (durationMs / 60_000L).coerceAtLeast(0L)
        val hours = totalMinutes / 60L
        val minutes = totalMinutes % 60L
        return if (hours > 0L) "${hours}h ${minutes}m" else "${minutes}m"
    }

    fun formatTimerMono(durationMs: Long): String {
        val totalSeconds = (durationMs / 1000L).coerceAtLeast(0L)
        val hours = totalSeconds / 3600L
        val minutes = (totalSeconds % 3600L) / 60L
        val seconds = totalSeconds % 60L
        return if (hours > 0L) {
            String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format(Locale.US, "%d:%02d", minutes, seconds)
        }
    }

    fun formatDateRange(period: StatsPeriod, zoneId: ZoneId, now: Instant = Instant.now()): String {
        val fmt = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.US)
        val today = now.atZone(zoneId).toLocalDate()
        return when (period) {
            StatsPeriod.TODAY -> today.format(fmt)
            StatsPeriod.THIS_WEEK -> {
                val start = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
                if (start == today) today.format(fmt) else "${start.format(fmt)} - ${today.format(fmt)}"
            }
            StatsPeriod.THIS_MONTH -> {
                val start = today.withDayOfMonth(1)
                if (start == today) today.format(fmt) else "${start.format(fmt)} - ${today.format(fmt)}"
            }
            StatsPeriod.ALL_TIME -> "All time through ${today.format(fmt)}"
        }
    }

    fun formatExportTimestamp(zoneId: ZoneId, now: Instant = Instant.now()): String {
        val fmt = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm", Locale.US)
        return "${now.atZone(zoneId).format(fmt)} (${zoneId.id})"
    }
}
