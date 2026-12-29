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

internal fun normalizeArtworkUri(uri: String?): String? {
    val clean = uri?.trim().orEmpty()
    if (clean.isEmpty()) return uri
    if (clean.startsWith("https://i.ytimg.com/vi/")) {
        return when {
            clean.endsWith("/mqdefault.jpg") -> clean.removeSuffix("/mqdefault.jpg") + "/sddefault.jpg"
            clean.endsWith("/hqdefault.jpg") -> clean.removeSuffix("/hqdefault.jpg") + "/sddefault.jpg"
            else -> clean
        }
    }
    if (clean.startsWith("https://lh3.googleusercontent.com/") ||
        clean.startsWith("https://yt3.ggpht.com/")
    ) {
        return clean.replace(Regex("=w\\d+-h\\d+[^\"&]*"), "=w800-h800-l90-rj")
    }
    return clean
}

fun hdArtworkCandidates(uri: String?): List<String> {
    val normalized = normalizeArtworkUri(uri)?.trim().orEmpty()
    if (normalized.isEmpty()) return emptyList()
    val match = Regex("^(https://i\\.ytimg\\.com/vi/[A-Za-z0-9_-]{11})/[^/?#]+\\.jpg$")
        .find(normalized)
    if (match != null) {
        val base = match.groupValues[1]
        return listOf(
            "$base/maxresdefault.jpg",
            "$base/sddefault.jpg",
            "$base/hqdefault.jpg"
        )
    }
    return listOf(normalized)
}

internal fun isLetterboxCandidateYtimgUrl(url: String?): Boolean {
    val clean = url?.trim().orEmpty()
    return clean.startsWith("https://i.ytimg.com/vi/") &&
        (clean.endsWith("/sddefault.jpg") || clean.endsWith("/hqdefault.jpg"))
}

internal fun letterboxCropHeight4x3(width: Int, height: Int): Int? {
    if (width <= 0 || height <= 0) return null
    val ratio = width.toFloat() / height.toFloat()
    if (kotlin.math.abs(ratio - (4f / 3f)) > 0.05f) return null
    val targetH = (width * 9) / 16
    if (targetH <= 0 || targetH >= height) return null
    return targetH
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
