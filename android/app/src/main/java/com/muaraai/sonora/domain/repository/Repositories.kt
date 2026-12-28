package com.muaraai.sonora.domain.repository

import com.muaraai.sonora.data.db.HistoryDao
import com.muaraai.sonora.data.db.ListeningEventDao
import com.muaraai.sonora.data.db.ListeningEventEntity
import com.muaraai.sonora.data.db.PlaybackHistoryEntity
import com.muaraai.sonora.data.db.PlaylistDao
import com.muaraai.sonora.data.db.PlaylistEntity
import com.muaraai.sonora.data.db.TrackDao
import com.muaraai.sonora.data.db.TrackSource
import com.muaraai.sonora.data.local.FolderTreeScanner
import com.muaraai.sonora.data.local.LocalScanFilter
import com.muaraai.sonora.data.local.MediaStoreScanner
import com.muaraai.sonora.data.remote.YouTubeClient
import com.muaraai.sonora.domain.model.Track
import com.muaraai.sonora.domain.model.toDomain
import com.muaraai.sonora.domain.model.toEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map

class TrackRepository(
    private val trackDao: TrackDao,
    private val historyDao: HistoryDao,
    private val listeningEventDao: ListeningEventDao,
    private val mediaStoreScanner: MediaStoreScanner,
    private val folderTreeScanner: FolderTreeScanner
) {
    fun observeAll(): Flow<List<Track>> =
        trackDao.observeAll().map { list -> list.map { it.toDomain() } }

    fun observeLocal(): Flow<List<Track>> =
        trackDao.observeLocal().map { list -> list.map { it.toDomain() } }

    fun observeDownloads(): Flow<List<Track>> =
        trackDao.observeDownloads().map { list -> list.map { it.toDomain() } }

    fun observeLiked(): Flow<List<Track>> =
        trackDao.observeLiked().map { list -> list.map { it.toDomain() } }

    suspend fun setLiked(track: Track, liked: Boolean) {
        val likedAt = if (liked) System.currentTimeMillis() else null
        val merged = mergePreservingLocalState(track).copy(isLiked = liked, likedAt = likedAt)
        trackDao.upsert(merged.toEntity())
        trackDao.setLiked(track.id, liked, likedAt)
    }

    suspend fun updateTrackMetadata(
        track: Track,
        title: String,
        artist: String,
        album: String?,
        artworkUri: String?
    ): Track {
        val cleanTitle = title.trim().ifBlank { track.title }
        val cleanArtist = artist.trim().ifBlank { track.artist }
        val cleanAlbum = album?.trim()?.ifBlank { null }
        val updated = mergePreservingLocalState(track).copy(
            title = cleanTitle,
            artist = cleanArtist,
            album = cleanAlbum,
            artworkUri = artworkUri ?: track.artworkUri,
            hasCustomMetadata = true
        )
        trackDao.upsert(updated.toEntity())
        trackDao.updateCustomMetadata(track.id, cleanTitle, cleanArtist, cleanAlbum, updated.artworkUri)
        return updated
    }

    suspend fun mergePreservingLocalState(track: Track): Track {
        val existing = trackDao.getById(track.id) ?: return track
        return track.copy(
            title = if (existing.hasCustomMetadata) existing.title else track.title,
            artist = if (existing.hasCustomMetadata) existing.artist else track.artist,
            album = if (existing.hasCustomMetadata) existing.album else (track.album ?: existing.album),
            artworkUri = if (existing.hasCustomMetadata) existing.artworkUri else (track.artworkUri?.takeIf { it.isNotBlank() } ?: existing.artworkUri),
            localUri = track.localUri?.takeIf { it.isNotBlank() } ?: existing.localUri,
            downloadedPath = existing.downloadedPath ?: track.downloadedPath,
            mimeType = existing.mimeType ?: track.mimeType,
            isLiked = existing.isLiked || track.isLiked,
            likedAt = existing.likedAt ?: track.likedAt,
            hasCustomMetadata = existing.hasCustomMetadata
        )
    }

    fun observeRecent(limit: Int = 15): Flow<List<Track>> =
        historyDao.observeRecentTracks(limit).map { list -> list.map { it.toDomain() } }

    fun observeListeningEvents(): Flow<List<ListeningEventEntity>> =
        listeningEventDao.observeAll()

    suspend fun getById(id: String): Track? = trackDao.getById(id)?.toDomain()

    suspend fun upsert(track: Track) {
        val existing = trackDao.getById(track.id)
        val merged = if (existing != null) {
            track.toEntity(addedAt = existing.addedAt).copy(
                title = if (existing.hasCustomMetadata) existing.title else track.title,
                artist = if (existing.hasCustomMetadata) existing.artist else track.artist,
                album = if (existing.hasCustomMetadata) existing.album else (track.album ?: existing.album),
                artworkUri = if (existing.hasCustomMetadata) existing.artworkUri else (track.artworkUri?.takeIf { it.isNotBlank() } ?: existing.artworkUri),
                localUri = track.localUri?.takeIf { it.isNotBlank() } ?: existing.localUri,
                downloadedPath = existing.downloadedPath ?: track.downloadedPath,
                mimeType = existing.mimeType ?: track.mimeType,
                isLiked = existing.isLiked || track.isLiked,
                likedAt = existing.likedAt ?: track.likedAt,
                hasCustomMetadata = existing.hasCustomMetadata
            )
        } else {
            track.toEntity()
        }
        trackDao.upsert(merged)
    }

    suspend fun saveHistory(trackId: String, positionMs: Long) {
        historyDao.upsert(
            PlaybackHistoryEntity(
                trackId = trackId,
                playedAt = System.currentTimeMillis(),
                lastPositionMs = positionMs.coerceAtLeast(0L)
            )
        )
    }

    suspend fun removeFromHistory(trackIds: List<String>) {
        if (trackIds.isEmpty()) return
        trackIds.chunked(500).forEach { batch ->
            historyDao.deleteByTrackIds(batch)
        }
    }

    suspend fun deleteTracksByIds(trackIds: List<String>) {
        if (trackIds.isEmpty()) return
        trackIds.chunked(500).forEach { batch ->
            trackDao.deleteByIds(batch)
        }
    }

    suspend fun recordListeningEvent(
        track: Track,
        startedAtEpochMs: Long,
        listenedMs: Long
    ) {
        if (listenedMs < 1000L) return
        listeningEventDao.insert(
            ListeningEventEntity(
                trackId = track.id,
                trackTitle = track.title,
                artist = track.artist,
                source = track.source,
                startedAtEpochMs = startedAtEpochMs,
                listenedMs = listenedMs
            )
        )
    }

    suspend fun syncLocalMediaStore(
        customFolders: Set<String> = emptySet(),
        filter: LocalScanFilter = LocalScanFilter()
    ): Int {
        val fromMediaStore = if (mediaStoreScanner.hasAudioPermission()) {
            mediaStoreScanner.scanAudioTracks(filter)
        } else {
            emptyList()
        }
        val fromFolders = if (customFolders.isNotEmpty()) {
            folderTreeScanner.scanFolders(customFolders, filter)
        } else {
            emptyList()
        }
        // Prefer MediaStore entries when the same track is also found via SAF.
        val merged = (fromMediaStore + fromFolders)
            .distinctBy { entity ->
                if (entity.durationMs > 0L) {
                    "${entity.title.trim().lowercase()}|${entity.artist.trim().lowercase()}|${entity.durationMs / 1000L}"
                } else {
                    entity.localUri ?: entity.id
                }
            }
        trackDao.syncLocalTracks(merged)
        return merged.size
    }
}

data class PlaylistTrackEntry(
    val track: Track,
    val position: Int,
    val repeatCount: Int = 1
)

class PlaylistRepository(private val playlistDao: PlaylistDao) {
    fun observeAll(): Flow<List<PlaylistEntity>> = playlistDao.observeAll()

    fun observeTracks(playlistId: Long): Flow<List<Track>> =
        playlistDao.observeTracksForPlaylist(playlistId).map { list -> list.map { it.toDomain() } }

    fun observeEntries(playlistId: Long): Flow<List<PlaylistTrackEntry>> =
        playlistDao.observeEntriesForPlaylist(playlistId).map { list ->
            list.map { row ->
                PlaylistTrackEntry(
                    track = row.track.toDomain(),
                    position = row.position,
                    repeatCount = row.repeatCount.coerceIn(1, 20)
                )
            }
        }

    fun observePreviewArtworks(playlistId: Long): Flow<List<String>> =
        playlistDao.observePreviewArtworks(playlistId)

    suspend fun create(name: String): Long =
        playlistDao.insert(PlaylistEntity(name = name.trim().ifBlank { "New Playlist" }))

    suspend fun rename(id: Long, name: String) {
        playlistDao.rename(id, name.trim().ifBlank { "Playlist" })
    }

    suspend fun delete(id: Long) {
        playlistDao.delete(id)
    }

    suspend fun addTrack(playlistId: Long, trackId: String): Boolean =
        playlistDao.addTrack(playlistId, trackId)

    suspend fun addTrackAt(playlistId: Long, trackId: String, position: Int, repeatCount: Int = 1) {
        playlistDao.addTrackAt(playlistId, trackId, position, repeatCount)
    }

    suspend fun moveTrack(playlistId: Long, fromIndex: Int, toIndex: Int) {
        playlistDao.moveTrack(playlistId, fromIndex, toIndex)
    }

    suspend fun setTrackRepeat(playlistId: Long, trackId: String, repeatCount: Int) {
        playlistDao.updateTrackRepeat(playlistId, trackId, repeatCount.coerceIn(1, 20))
    }

    suspend fun removeTrack(playlistId: Long, trackId: String) {
        playlistDao.removeTrack(playlistId, trackId)
    }
}

class SearchRepository(private val trackDao: TrackDao) {
    fun searchLocal(query: String): Flow<List<Track>> {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return flowOf(emptyList())
        val escaped = trimmed
            .replace("\\", "\\\\")
            .replace("%", "\\%")
            .replace("_", "\\_")
        return trackDao.search(escaped).map { list -> list.map { it.toDomain() } }
    }

    suspend fun searchYouTube(query: String, limit: Int = 15): Result<List<Track>> {
        return YouTubeClient.search(query, limit).map { items ->
            items.map { item ->
                Track(
                    id = "yt:${item.id}",
                    source = TrackSource.YOUTUBE,
                    title = item.title,
                    artist = item.author.ifBlank { "YouTube" },
                    durationMs = item.durationSec * 1000L,
                    artworkUri = item.thumbnailUrl
                )
            }
        }
    }
}
