package com.muaraai.sonora.domain

import com.muaraai.sonora.data.db.ListeningEventEntity
import com.muaraai.sonora.data.db.TrackSource
import com.muaraai.sonora.domain.model.Track
import kotlin.random.Random

object SmartDiscovery {
    private const val MAX_SINGLE_DURATION_MS = 10L * 60L * 1000L

    private val BLOCKED_TITLE_KEYWORDS = listOf(
        "full album",
        "compilation",
        "kumpulan",
        "playlist",
        "1 hour",
        "2 hour",
        "3 hour",
        "nonstop",
        "non stop",
        "megamix",
        "medley",
        "mixtape"
    )

    private val EXPLORE_POOL = listOf(
        "Hindia",
        "hipdut",
        "Nadin Amizah",
        "Tulus",
        "Bernadya",
        ".Feast",
        "nightcore",
        "indie indonesia",
        "lo-fi beats",
        "pop indonesia",
        "LANY",
        "Billie Eilish",
        "The Weeknd",
        "Daniel Caesar",
        "Juicy Luicy",
        "Sheila On 7"
    )

    fun buildQueries(
        events: List<ListeningEventEntity>,
        likedTracks: List<Track>,
        searchHistory: List<String>,
        random: Random = Random.Default
    ): List<String> {
        val ignoredArtists = setOf("", "youtube", "unknown artist", "local folder")
        val topArtists = events
            .filter { it.source == TrackSource.YOUTUBE && it.artist.trim().lowercase() !in ignoredArtists }
            .groupBy { it.artist.trim() }
            .entries
            .sortedByDescending { (_, items) -> items.sumOf { it.listenedMs } }
            .map { it.key }

        val likedArtists = likedTracks
            .filter { it.source == TrackSource.YOUTUBE && it.artist.trim().lowercase() !in ignoredArtists }
            .map { it.artist.trim() }

        val personalPool = (topArtists.take(5) + likedArtists.take(5) + searchHistory.take(4))
            .map { it.trim() }
            .filter { it.length >= 2 }
            .distinctBy { it.lowercase() }
            .shuffled(random)

        val exploreShuffled = EXPLORE_POOL.shuffled(random)
        val picked = mutableListOf<String>()

        if (personalPool.isNotEmpty()) {
            picked += personalPool.first()
        }
        for (q in exploreShuffled) {
            if (picked.size >= 2) break
            if (picked.none { it.equals(q, ignoreCase = true) }) {
                picked += q
            }
        }
        return picked
    }

    fun filterSingleTracks(
        tracks: List<Track>,
        excludeIds: Set<String> = emptySet(),
        random: Random = Random.Default
    ): List<Track> {
        return tracks
            .filter { track ->
                if (track.id in excludeIds) return@filter false
                if (track.durationMs > MAX_SINGLE_DURATION_MS) return@filter false
                val lower = track.title.lowercase()
                BLOCKED_TITLE_KEYWORDS.none { kw -> kw in lower }
            }
            .distinctBy { it.id }
            .shuffled(random)
    }
}
