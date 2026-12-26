package com.muaraai.sonora.domain.model

import com.muaraai.sonora.data.db.TrackEntity
import com.muaraai.sonora.data.db.TrackSource

data class Track(
    val id: String,
    val source: String,
    val title: String,
    val artist: String,
    val album: String? = null,
    val durationMs: Long = 0L,
    val artworkUri: String? = null,
    val localUri: String? = null,
    val downloadedPath: String? = null,
    val mimeType: String? = null,
    val isLiked: Boolean = false,
    val likedAt: Long? = null,
    val hasCustomMetadata: Boolean = false
) {
    val isOfflineAvailable: Boolean
        get() = !downloadedPath.isNullOrBlank() || (source == TrackSource.LOCAL && !localUri.isNullOrBlank())

    val isDownloaded: Boolean
        get() = !downloadedPath.isNullOrBlank()

    val sourceLabel: String
        get() = when {
            isDownloaded -> "Offline"
            source == TrackSource.LOCAL -> "Local"
            else -> "YouTube"
        }
}

private fun normalizeArtworkUri(uri: String?): String? =
    if (uri != null && uri.startsWith("https://i.ytimg.com/vi/") && uri.endsWith("/hqdefault.jpg")) {
        uri.removeSuffix("/hqdefault.jpg") + "/mqdefault.jpg"
    } else {
        uri
    }

fun TrackEntity.toDomain(): Track = Track(
    id = id,
    source = source,
    title = title,
    artist = artist,
    album = album,
    durationMs = durationMs,
    artworkUri = normalizeArtworkUri(artworkUri),
    localUri = localUri,
    downloadedPath = downloadedPath,
    mimeType = mimeType,
    isLiked = isLiked,
    likedAt = likedAt,
    hasCustomMetadata = hasCustomMetadata
)

fun Track.toEntity(addedAt: Long = System.currentTimeMillis()): TrackEntity = TrackEntity(
    id = id,
    source = source,
    title = title,
    artist = artist,
    album = album,
    durationMs = durationMs,
    artworkUri = artworkUri,
    localUri = localUri,
    downloadedPath = downloadedPath,
    mimeType = mimeType,
    addedAt = addedAt,
    isLiked = isLiked,
    likedAt = likedAt,
    hasCustomMetadata = hasCustomMetadata
)

enum class StatsPeriod(val label: String) {
    TODAY("Today"),
    THIS_WEEK("This Week"),
    THIS_MONTH("This Month"),
    ALL_TIME("All Time")
}

data class RankedStat(
    val key: String,
    val title: String,
    val subtitle: String,
    val listenedMs: Long,
    val playCount: Int
)

data class StatsSummary(
    val totalListenedMs: Long,
    val localMs: Long,
    val youtubeMs: Long,
    val streakDays: Int,
    val topTracks: List<RankedStat>,
    val topArtists: List<RankedStat>,
    val zoneId: String,
    val period: StatsPeriod
)
