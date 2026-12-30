package com.muaraai.sonora.data.db

import androidx.room.Dao
import androidx.room.Embedded
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

data class PlaylistTrackWithMeta(
    @Embedded val track: TrackEntity,
    val position: Int,
    val repeatCount: Int
)

@Dao
interface TrackDao {
    @Query("SELECT * FROM tracks ORDER BY addedAt DESC")
    fun observeAll(): Flow<List<TrackEntity>>

    @Query("SELECT * FROM tracks WHERE source = 'LOCAL' ORDER BY addedAt DESC")
    fun observeLocal(): Flow<List<TrackEntity>>

    @Query("SELECT * FROM tracks WHERE downloadedPath IS NOT NULL AND downloadedPath != '' ORDER BY addedAt DESC")
    fun observeDownloads(): Flow<List<TrackEntity>>

    @Query("SELECT * FROM tracks WHERE isLiked = 1 ORDER BY COALESCE(likedAt, addedAt) DESC")
    fun observeLiked(): Flow<List<TrackEntity>>

    @Query("UPDATE tracks SET isLiked = :liked, likedAt = :likedAt WHERE id = :trackId")
    suspend fun setLiked(trackId: String, liked: Boolean, likedAt: Long?)

    @Query(
        "UPDATE tracks SET title = :title, artist = :artist, album = :album, " +
            "artworkUri = :artworkUri, hasCustomMetadata = 1 WHERE id = :trackId"
    )
    suspend fun updateCustomMetadata(
        trackId: String,
        title: String,
        artist: String,
        album: String?,
        artworkUri: String?
    )

    @Query("SELECT * FROM tracks WHERE id = :id LIMIT 1")
    suspend fun getById(id: String): TrackEntity?

    @Query(
        "SELECT * FROM tracks WHERE " +
            "(source = 'LOCAL' OR (downloadedPath IS NOT NULL AND downloadedPath != '')) AND " +
            "(title LIKE '%' || :query || '%' ESCAPE '\\' OR artist LIKE '%' || :query || '%' ESCAPE '\\') " +
            "ORDER BY (CASE WHEN downloadedPath IS NOT NULL AND downloadedPath != '' THEN 0 ELSE 1 END), title ASC"
    )
    fun search(query: String): Flow<List<TrackEntity>>

    @Upsert
    suspend fun upsert(track: TrackEntity)

    @Upsert
    suspend fun upsertAll(tracks: List<TrackEntity>)

    @Query("UPDATE tracks SET downloadedPath = :path, mimeType = :mimeType WHERE id = :trackId")
    suspend fun updateDownloadPath(trackId: String, path: String?, mimeType: String?)

    @Query("UPDATE tracks SET downloadedPath = NULL, mimeType = NULL WHERE downloadedPath IS NOT NULL")
    suspend fun clearAllDownloadPaths()

    @Query("DELETE FROM tracks WHERE source = 'LOCAL' AND id NOT IN (:activeIds)")
    suspend fun deleteMissingLocalTracks(activeIds: List<String>)

    @Query("DELETE FROM tracks WHERE source = 'LOCAL' AND id IN (:ids)")
    suspend fun deleteLocalByIds(ids: List<String>)

    @Query("DELETE FROM tracks WHERE id IN (:ids)")
    suspend fun deleteByIds(ids: List<String>)

    @Query("DELETE FROM tracks WHERE source = 'LOCAL'")
    suspend fun deleteAllLocal()

    @Query("SELECT * FROM tracks WHERE source = 'LOCAL'")
    suspend fun getAllLocal(): List<TrackEntity>

    @Transaction
    suspend fun syncLocalTracks(scanned: List<TrackEntity>) {
        if (scanned.isEmpty()) {
            // Never cascade-delete playlists/history on an empty scan result.
            return
        }
        val existingById = getAllLocal().associateBy { it.id }
        val merged = scanned.map { incoming ->
            val existing = existingById[incoming.id]
            if (existing != null) {
                incoming.copy(
                    title = if (existing.hasCustomMetadata) existing.title else incoming.title,
                    artist = if (existing.hasCustomMetadata) existing.artist else incoming.artist,
                    album = if (existing.hasCustomMetadata) existing.album else incoming.album,
                    artworkUri = if (existing.hasCustomMetadata) existing.artworkUri else (incoming.artworkUri ?: existing.artworkUri),
                    downloadedPath = existing.downloadedPath ?: incoming.downloadedPath,
                    addedAt = existing.addedAt,
                    isLiked = existing.isLiked,
                    likedAt = existing.likedAt,
                    hasCustomMetadata = existing.hasCustomMetadata
                )
            } else {
                incoming
            }
        }
        upsertAll(merged)
        val activeIds = merged.mapTo(mutableSetOf()) { it.id }
        val toDelete = existingById.keys.filter { it !in activeIds }
        // Chunk deletes under SQLite's 999 bind-parameter limit on API 26-29.
        toDelete.chunked(500).forEach { batch ->
            deleteLocalByIds(batch)
        }
    }
}

@Dao
interface PlaylistDao {
    @Query("SELECT * FROM playlists ORDER BY updatedAt DESC")
    fun observeAll(): Flow<List<PlaylistEntity>>

    @Query("SELECT * FROM playlists")
    suspend fun getAll(): List<PlaylistEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(playlist: PlaylistEntity): Long

    @Query("UPDATE playlists SET name = :name, updatedAt = :updatedAt WHERE id = :id")
    suspend fun rename(id: Long, name: String, updatedAt: Long = System.currentTimeMillis())

    @Query("DELETE FROM playlists WHERE id = :id")
    suspend fun delete(id: Long)

    @Query(
        "SELECT t.* FROM tracks t " +
            "INNER JOIN playlist_tracks pt ON pt.trackId = t.id " +
            "WHERE pt.playlistId = :playlistId " +
            "ORDER BY pt.position ASC"
    )
    fun observeTracksForPlaylist(playlistId: Long): Flow<List<TrackEntity>>

    @Query(
        "SELECT t.*, pt.position AS position, pt.repeatCount AS repeatCount FROM tracks t " +
            "INNER JOIN playlist_tracks pt ON pt.trackId = t.id " +
            "WHERE pt.playlistId = :playlistId " +
            "ORDER BY pt.position ASC"
    )
    fun observeEntriesForPlaylist(playlistId: Long): Flow<List<PlaylistTrackWithMeta>>

    @Query("SELECT * FROM playlist_tracks WHERE playlistId = :playlistId ORDER BY position ASC")
    suspend fun getRefsForPlaylist(playlistId: Long): List<PlaylistTrackCrossRef>

    @Query("UPDATE playlist_tracks SET position = :position WHERE playlistId = :playlistId AND trackId = :trackId")
    suspend fun updateTrackPosition(playlistId: Long, trackId: String, position: Int)

    @Query("UPDATE playlist_tracks SET repeatCount = :repeatCount WHERE playlistId = :playlistId AND trackId = :trackId")
    suspend fun updateTrackRepeat(playlistId: Long, trackId: String, repeatCount: Int)

    @Transaction
    suspend fun moveTrack(playlistId: Long, fromIndex: Int, toIndex: Int) {
        val refs = getRefsForPlaylist(playlistId).toMutableList()
        if (fromIndex !in refs.indices || toIndex !in refs.indices || fromIndex == toIndex) return
        val moved = refs.removeAt(fromIndex)
        refs.add(toIndex, moved)
        refs.forEachIndexed { idx, ref ->
            if (ref.position != idx) {
                updateTrackPosition(playlistId, ref.trackId, idx)
            }
        }
    }

    @Query(
        "SELECT DISTINCT t.artworkUri FROM tracks t " +
            "INNER JOIN playlist_tracks pt ON pt.trackId = t.id " +
            "WHERE pt.playlistId = :playlistId AND t.artworkUri IS NOT NULL AND t.artworkUri != '' " +
            "ORDER BY pt.position ASC LIMIT 4"
    )
    fun observePreviewArtworks(playlistId: Long): Flow<List<String>>

    @Query("SELECT COALESCE(MAX(position), -1) + 1 FROM playlist_tracks WHERE playlistId = :playlistId")
    suspend fun nextPosition(playlistId: Long): Int

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun addTrackRef(ref: PlaylistTrackCrossRef): Long

    @Transaction
    suspend fun addTrack(playlistId: Long, trackId: String): Boolean {
        val pos = nextPosition(playlistId)
        val rowId = addTrackRef(
            PlaylistTrackCrossRef(playlistId = playlistId, trackId = trackId, position = pos, repeatCount = 1)
        )
        return rowId != -1L
    }

    @Query("UPDATE playlist_tracks SET position = position + 1 WHERE playlistId = :playlistId AND position >= :position")
    suspend fun shiftPositionsFrom(playlistId: Long, position: Int)

    @Transaction
    suspend fun addTrackAt(playlistId: Long, trackId: String, position: Int, repeatCount: Int = 1) {
        val safePos = position.coerceAtLeast(0)
        shiftPositionsFrom(playlistId, safePos)
        addTrackRef(
            PlaylistTrackCrossRef(
                playlistId = playlistId,
                trackId = trackId,
                position = safePos,
                repeatCount = repeatCount.coerceIn(1, 20)
            )
        )
    }

    @Query("DELETE FROM playlist_tracks WHERE playlistId = :playlistId AND trackId = :trackId")
    suspend fun removeTrack(playlistId: Long, trackId: String)
}

@Dao
interface HistoryDao {
    @Query(
        "SELECT t.* FROM tracks t " +
            "INNER JOIN playback_history h ON h.trackId = t.id " +
            "ORDER BY h.playedAt DESC LIMIT :limit"
    )
    fun observeRecentTracks(limit: Int = 20): Flow<List<TrackEntity>>

    @Query("SELECT * FROM playback_history WHERE trackId = :trackId LIMIT 1")
    suspend fun getForTrack(trackId: String): PlaybackHistoryEntity?

    @Query("SELECT * FROM playback_history")
    suspend fun getAll(): List<PlaybackHistoryEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(entry: PlaybackHistoryEntity)

    @Query("DELETE FROM playback_history WHERE trackId IN (:trackIds)")
    suspend fun deleteByTrackIds(trackIds: List<String>)
}

@Dao
interface LyricsDao {
    @Query("SELECT * FROM cached_lyrics WHERE trackId = :trackId LIMIT 1")
    suspend fun getByTrackId(trackId: String): CachedLyricsEntity?

    @Upsert
    suspend fun upsert(entity: CachedLyricsEntity)

    @Query("DELETE FROM cached_lyrics WHERE trackId = :trackId")
    suspend fun deleteByTrackId(trackId: String)
}

@Dao
interface ListeningEventDao {
    @Query("SELECT * FROM listening_events ORDER BY startedAtEpochMs DESC")
    fun observeAll(): Flow<List<ListeningEventEntity>>

    @Query("SELECT * FROM listening_events WHERE startedAtEpochMs >= :sinceEpochMs ORDER BY startedAtEpochMs ASC")
    suspend fun getSince(sinceEpochMs: Long): List<ListeningEventEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(event: ListeningEventEntity)

    @Query("DELETE FROM listening_events")
    suspend fun clearAll()
}
