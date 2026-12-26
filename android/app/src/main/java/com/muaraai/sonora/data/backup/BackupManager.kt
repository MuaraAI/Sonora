package com.muaraai.sonora.data.backup

import android.content.Context
import android.net.Uri
import androidx.room.withTransaction
import com.muaraai.sonora.data.db.ListeningEventEntity
import com.muaraai.sonora.data.db.PlaybackHistoryEntity
import com.muaraai.sonora.data.db.PlaylistEntity
import com.muaraai.sonora.data.db.PlaylistTrackCrossRef
import com.muaraai.sonora.data.db.SonoraDatabase
import com.muaraai.sonora.data.db.TrackEntity
import com.muaraai.sonora.data.prefs.SonoraPrefs
import com.muaraai.sonora.data.prefs.ThemeMode
import com.muaraai.sonora.data.prefs.UserPreferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
data class BackupTrackDto(
    val id: String,
    val source: String,
    val title: String,
    val artist: String,
    val album: String? = null,
    val durationMs: Long = 0L,
    val artworkUri: String? = null,
    val localUri: String? = null,
    val mimeType: String? = null,
    val addedAt: Long = 0L
)

@Serializable
data class BackupPlaylistDto(
    val id: Long,
    val name: String,
    val createdAt: Long,
    val updatedAt: Long,
    val trackIds: List<String> = emptyList()
)

@Serializable
data class BackupHistoryDto(
    val trackId: String,
    val playedAt: Long,
    val lastPositionMs: Long
)

@Serializable
data class BackupListeningEventDto(
    val trackId: String,
    val trackTitle: String,
    val artist: String,
    val source: String,
    val startedAtEpochMs: Long,
    val listenedMs: Long
)

@Serializable
data class SonoraBackupPayload(
    val schemaVersion: Int = 1,
    val exportedAtMs: Long,
    val displayName: String = "",
    val timezoneId: String,
    val themeMode: String,
    val minAudioDurationSec: Int = 60,
    val minAudioSizeKb: Int = 100,
    val tracks: List<BackupTrackDto> = emptyList(),
    val playlists: List<BackupPlaylistDto> = emptyList(),
    val history: List<BackupHistoryDto> = emptyList(),
    val listeningEvents: List<BackupListeningEventDto> = emptyList()
)

object BackupManager {
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun exportEncrypted(
        context: Context,
        destUri: Uri,
        passphrase: String,
        database: SonoraDatabase,
        userPreferences: UserPreferences
    ): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val prefs: SonoraPrefs = userPreferences.prefsFlow.first()
            val tracks = database.trackDao().observeAll().first()
            val playlists = database.playlistDao().observeAll().first()
            val history = database.historyDao().observeRecentTracks(500).first().mapNotNull { t ->
                database.historyDao().getForTrack(t.id)
            }
            val events = database.listeningEventDao().observeAll().first()

            val playlistDtos = playlists.map { pl ->
                val plTracks = database.playlistDao().observeTracksForPlaylist(pl.id).first()
                BackupPlaylistDto(
                    id = pl.id,
                    name = pl.name,
                    createdAt = pl.createdAt,
                    updatedAt = pl.updatedAt,
                    trackIds = plTracks.map { it.id }
                )
            }

            val payload = SonoraBackupPayload(
                exportedAtMs = System.currentTimeMillis(),
                displayName = prefs.displayName,
                timezoneId = prefs.timezoneId,
                themeMode = prefs.themeMode.name,
                minAudioDurationSec = prefs.minAudioDurationSec,
                minAudioSizeKb = prefs.minAudioSizeKb,
                tracks = tracks.map {
                    BackupTrackDto(
                        id = it.id,
                        source = it.source,
                        title = it.title,
                        artist = it.artist,
                        album = it.album,
                        durationMs = it.durationMs,
                        artworkUri = it.artworkUri,
                        localUri = it.localUri,
                        mimeType = it.mimeType,
                        addedAt = it.addedAt
                    )
                },
                playlists = playlistDtos,
                history = history.map {
                    BackupHistoryDto(it.trackId, it.playedAt, it.lastPositionMs)
                },
                listeningEvents = events.map {
                    BackupListeningEventDto(
                        it.trackId,
                        it.trackTitle,
                        it.artist,
                        it.source,
                        it.startedAtEpochMs,
                        it.listenedMs
                    )
                }
            )

            val plainBytes = json.encodeToString(payload).toByteArray(Charsets.UTF_8)
            val encrypted = BackupCrypto.encrypt(plainBytes, passphrase)
            context.contentResolver.openOutputStream(destUri)?.use { out ->
                out.write(encrypted)
                out.flush()
            } ?: error("Cannot open destination file")

            tracks.size + events.size
        }
    }

    suspend fun importEncrypted(
        context: Context,
        srcUri: Uri,
        passphrase: String,
        database: SonoraDatabase,
        userPreferences: UserPreferences
    ): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            val encrypted = context.contentResolver.openInputStream(srcUri)?.use { input ->
                input.readBytes()
            } ?: error("Cannot open backup file")

            val plainBytes = BackupCrypto.decrypt(encrypted, passphrase)
            val payload = json.decodeFromString<SonoraBackupPayload>(plainBytes.toString(Charsets.UTF_8))

            database.withTransaction {
                val trackEntities = payload.tracks.map {
                    TrackEntity(
                        id = it.id,
                        source = it.source,
                        title = it.title,
                        artist = it.artist,
                        album = it.album,
                        durationMs = it.durationMs,
                        artworkUri = it.artworkUri,
                        localUri = it.localUri,
                        mimeType = it.mimeType,
                        addedAt = it.addedAt
                    )
                }
                if (trackEntities.isNotEmpty()) {
                    database.trackDao().upsertAll(trackEntities)
                }

                payload.playlists.forEach { pl ->
                    val newId = database.playlistDao().insert(
                        PlaylistEntity(
                            name = pl.name,
                            createdAt = pl.createdAt,
                            updatedAt = pl.updatedAt
                        )
                    )
                    pl.trackIds.forEachIndexed { idx, trackId ->
                        database.playlistDao().addTrackRef(
                            PlaylistTrackCrossRef(playlistId = newId, trackId = trackId, position = idx)
                        )
                    }
                }

                payload.history.forEach { h ->
                    runCatching {
                        database.historyDao().upsert(
                            PlaybackHistoryEntity(h.trackId, h.playedAt, h.lastPositionMs)
                        )
                    }
                }

                database.listeningEventDao().clearAll()
                payload.listeningEvents.forEach { e ->
                    database.listeningEventDao().insert(
                        ListeningEventEntity(
                            trackId = e.trackId,
                            trackTitle = e.trackTitle,
                            artist = e.artist,
                            source = e.source,
                            startedAtEpochMs = e.startedAtEpochMs,
                            listenedMs = e.listenedMs
                        )
                    )
                }
            }

            userPreferences.setDisplayName(payload.displayName)
            userPreferences.setTimezone(payload.timezoneId)
            runCatching { ThemeMode.valueOf(payload.themeMode) }.getOrNull()?.let {
                userPreferences.setThemeMode(it)
            }
            userPreferences.setMinAudioDurationSec(payload.minAudioDurationSec)
            userPreferences.setMinAudioSizeKb(payload.minAudioSizeKb)

            payload.tracks.size + payload.listeningEvents.size
        }
    }
}
