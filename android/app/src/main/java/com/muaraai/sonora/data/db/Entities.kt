package com.muaraai.sonora.data.db

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

object TrackSource {
    const val LOCAL = "LOCAL"
    const val YOUTUBE = "YOUTUBE"
}

@Entity(tableName = "tracks")
data class TrackEntity(
    @PrimaryKey val id: String,
    val source: String,
    val title: String,
    val artist: String,
    val album: String? = null,
    val durationMs: Long = 0L,
    val artworkUri: String? = null,
    val localUri: String? = null,
    val downloadedPath: String? = null,
    val mimeType: String? = null,
    val addedAt: Long = System.currentTimeMillis(),
    val isLiked: Boolean = false,
    val likedAt: Long? = null,
    val hasCustomMetadata: Boolean = false
)

@Entity(tableName = "playlists")
data class PlaylistEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val name: String,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "playlist_tracks",
    primaryKeys = ["playlistId", "trackId"],
    foreignKeys = [
        ForeignKey(
            entity = PlaylistEntity::class,
            parentColumns = ["id"],
            childColumns = ["playlistId"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = TrackEntity::class,
            parentColumns = ["id"],
            childColumns = ["trackId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("trackId")]
)
data class PlaylistTrackCrossRef(
    val playlistId: Long,
    val trackId: String,
    val position: Int,
    val repeatCount: Int = 1
)

@Entity(tableName = "cached_lyrics")
data class CachedLyricsEntity(
    @PrimaryKey val trackId: String,
    val source: String,
    val isSynced: Boolean,
    val linesJson: String,
    val cachedAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "playback_history",
    foreignKeys = [
        ForeignKey(
            entity = TrackEntity::class,
            parentColumns = ["id"],
            childColumns = ["trackId"],
            onDelete = ForeignKey.CASCADE
        )
    ]
)
data class PlaybackHistoryEntity(
    @PrimaryKey val trackId: String,
    val playedAt: Long,
    val lastPositionMs: Long
)

@Entity(
    tableName = "listening_events",
    indices = [Index("startedAtEpochMs"), Index("trackId")]
)
data class ListeningEventEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val trackId: String,
    val trackTitle: String,
    val artist: String,
    val source: String,
    val startedAtEpochMs: Long,
    val listenedMs: Long
)
