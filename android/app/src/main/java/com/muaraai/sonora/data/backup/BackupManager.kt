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
import com.muaraai.sonora.data.prefs.LibraryViewMode
import com.muaraai.sonora.data.prefs.PinnedPlaylistRules
import com.muaraai.sonora.data.prefs.SonoraPrefs
import com.muaraai.sonora.data.prefs.ThemeMode
import com.muaraai.sonora.data.prefs.UserPreferences
import com.muaraai.sonora.ui.theme.AppLanguage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.ByteArrayOutputStream
import java.io.InputStream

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
    val addedAt: Long = 0L,
    val isLiked: Boolean = false,
    val likedAt: Long? = null,
    val hasCustomMetadata: Boolean = false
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
    val schemaVersion: Int = 2,
    val exportedAtMs: Long,
    val displayName: String = "",
    val userNumberId: String = "",
    val userHashId: String = "",
    val timezoneId: String,
    val themeMode: String,
    val libraryViewMode: String = LibraryViewMode.LIST.name,
    val appLanguage: String = AppLanguage.EN.name,
    val autoplayEnabled: Boolean = true,
    val pinnedPlaylistIds: List<Long> = emptyList(),
    val searchHistory: List<String> = emptyList(),
    val minAudioDurationSec: Int = 60,
    val minAudioSizeKb: Int = 100,
    val tracks: List<BackupTrackDto> = emptyList(),
    val playlists: List<BackupPlaylistDto> = emptyList(),
    val history: List<BackupHistoryDto> = emptyList(),
    val listeningEvents: List<BackupListeningEventDto> = emptyList()
)

object BackupManager {
    private val json = Json { ignoreUnknownKeys = true }
    private const val MAX_BACKUP_BYTES = 25 * 1024 * 1024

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
            val history = database.historyDao().getAll()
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
                userNumberId = prefs.userNumberId,
                userHashId = prefs.userHashId,
                timezoneId = PinnedPlaylistRules.normalizeZoneId(prefs.timezoneId),
                themeMode = prefs.themeMode.name,
                libraryViewMode = prefs.libraryViewMode.name,
                appLanguage = prefs.appLanguage.name,
                autoplayEnabled = prefs.autoplayEnabled,
                pinnedPlaylistIds = prefs.pinnedPlaylistIds,
                searchHistory = prefs.searchHistory,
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
                        addedAt = it.addedAt,
                        isLiked = it.isLiked,
                        likedAt = it.likedAt,
                        hasCustomMetadata = it.hasCustomMetadata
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
                readBytesLimited(input, MAX_BACKUP_BYTES)
            } ?: error("Cannot open backup file")

            val plainBytes = BackupCrypto.decrypt(encrypted, passphrase)
            val payload = json.decodeFromString<SonoraBackupPayload>(plainBytes.toString(Charsets.UTF_8))

            val mappedPinnedIds = mutableListOf<Long>()
            database.withTransaction {
                val existingTracks = database.trackDao().observeAll().first().associateBy { it.id }
                val trackEntities = payload.tracks.map { dto ->
                    val existing = existingTracks[dto.id]
                    val safeSource = when (dto.source) {
                        com.muaraai.sonora.data.db.TrackSource.LOCAL -> com.muaraai.sonora.data.db.TrackSource.LOCAL
                        else -> com.muaraai.sonora.data.db.TrackSource.YOUTUBE
                    }
                    val keepLocalCustom = existing?.hasCustomMetadata == true
                    TrackEntity(
                        id = dto.id,
                        source = safeSource,
                        title = if (keepLocalCustom) existing!!.title else dto.title,
                        artist = if (keepLocalCustom) existing!!.artist else dto.artist,
                        album = if (keepLocalCustom) existing!!.album else dto.album,
                        durationMs = dto.durationMs.coerceAtLeast(0L),
                        artworkUri = if (keepLocalCustom) existing!!.artworkUri else (sanitizeArtworkUri(dto.artworkUri) ?: existing?.artworkUri),
                        localUri = sanitizeLocalUri(dto.localUri) ?: existing?.localUri,
                        downloadedPath = existing?.downloadedPath,
                        mimeType = dto.mimeType ?: existing?.mimeType,
                        addedAt = existing?.addedAt ?: dto.addedAt.coerceAtLeast(0L),
                        isLiked = dto.isLiked || (existing?.isLiked == true),
                        likedAt = dto.likedAt ?: existing?.likedAt,
                        hasCustomMetadata = dto.hasCustomMetadata || keepLocalCustom
                    )
                }
                if (trackEntities.isNotEmpty()) {
                    database.trackDao().upsertAll(trackEntities)
                }

                val existingTrackIds = database.trackDao().observeAll().first().mapTo(mutableSetOf()) { it.id }
                val existingPlaylists = database.playlistDao().observeAll().first()
                    .associateBy { "${it.name.trim().lowercase()}|${it.createdAt}" }
                val idMap = mutableMapOf<Long, Long>()

                payload.playlists.forEach { pl ->
                    val key = "${pl.name.trim().lowercase()}|${pl.createdAt}"
                    val existing = existingPlaylists[key]
                    val targetPlaylistId = existing?.id ?: database.playlistDao().insert(
                        PlaylistEntity(
                            name = pl.name.trim().ifBlank { "Playlist" },
                            createdAt = pl.createdAt,
                            updatedAt = pl.updatedAt
                        )
                    )
                    idMap[pl.id] = targetPlaylistId
                    val basePos = database.playlistDao().nextPosition(targetPlaylistId)
                    pl.trackIds
                        .filter { it in existingTrackIds }
                        .distinct()
                        .forEachIndexed { idx, trackId ->
                            database.playlistDao().addTrackRef(
                                PlaylistTrackCrossRef(
                                    playlistId = targetPlaylistId,
                                    trackId = trackId,
                                    position = basePos + idx
                                )
                            )
                        }
                }

                payload.history
                    .filter { it.trackId in existingTrackIds }
                    .forEach { h ->
                        database.historyDao().upsert(
                            PlaybackHistoryEntity(
                                trackId = h.trackId,
                                playedAt = h.playedAt.coerceAtLeast(0L),
                                lastPositionMs = h.lastPositionMs.coerceAtLeast(0L)
                            )
                        )
                    }

                // Merge listening events without wiping newer local stats.
                val existingEventKeys = database.listeningEventDao().observeAll().first()
                    .mapTo(mutableSetOf()) { "${it.trackId}|${it.startedAtEpochMs}|${it.listenedMs}" }
                payload.listeningEvents.forEach { e ->
                    val key = "${e.trackId}|${e.startedAtEpochMs.coerceAtLeast(0L)}|${e.listenedMs.coerceAtLeast(0L)}"
                    if (existingEventKeys.add(key)) {
                        val safeEventSource = when (e.source) {
                            com.muaraai.sonora.data.db.TrackSource.LOCAL -> com.muaraai.sonora.data.db.TrackSource.LOCAL
                            else -> com.muaraai.sonora.data.db.TrackSource.YOUTUBE
                        }
                        database.listeningEventDao().insert(
                            ListeningEventEntity(
                                trackId = e.trackId,
                                trackTitle = e.trackTitle,
                                artist = e.artist,
                                source = safeEventSource,
                                startedAtEpochMs = e.startedAtEpochMs.coerceAtLeast(0L),
                                listenedMs = e.listenedMs.coerceAtLeast(0L)
                            )
                        )
                    }
                }

                mappedPinnedIds.addAll(payload.pinnedPlaylistIds.mapNotNull { idMap[it] }.distinct())
            }

            mappedPinnedIds.forEach { mappedId ->
                val currentPinned = userPreferences.prefsFlow.first().pinnedPlaylistIds
                if (mappedId !in currentPinned) {
                    userPreferences.togglePinnedPlaylist(mappedId)
                }
            }

            userPreferences.setDisplayName(payload.displayName)
            if (payload.userNumberId.isNotBlank() && payload.userHashId.isNotBlank()) {
                userPreferences.setUserIds(payload.userNumberId, payload.userHashId)
            }
            userPreferences.setTimezone(PinnedPlaylistRules.normalizeZoneId(payload.timezoneId))
            runCatching { ThemeMode.valueOf(payload.themeMode) }.getOrNull()?.let {
                userPreferences.setThemeMode(it)
            }
            runCatching { LibraryViewMode.valueOf(payload.libraryViewMode) }.getOrNull()?.let {
                userPreferences.setLibraryViewMode(it)
            }
            runCatching { AppLanguage.valueOf(payload.appLanguage) }.getOrNull()?.let {
                userPreferences.setAppLanguage(it)
            }
            userPreferences.setAutoplayEnabled(payload.autoplayEnabled)
            userPreferences.setMinAudioDurationSec(payload.minAudioDurationSec)
            userPreferences.setMinAudioSizeKb(payload.minAudioSizeKb)
            payload.searchHistory.take(10).reversed().forEach { userPreferences.addSearchHistory(it) }

            payload.tracks.size + payload.listeningEvents.size
        }
    }

    private fun readBytesLimited(input: InputStream, maxBytes: Int): ByteArray {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(16 * 1024)
        var total = 0
        while (true) {
            val n = input.read(buf)
            if (n <= 0) break
            total += n
            if (total > maxBytes) error("Backup file exceeds size limit")
            out.write(buf, 0, n)
        }
        return out.toByteArray()
    }

    private fun sanitizeArtworkUri(raw: String?): String? {
        val trimmed = raw?.trim().orEmpty()
        if (trimmed.isEmpty()) return null
        val scheme = runCatching { Uri.parse(trimmed).scheme?.lowercase() }.getOrNull() ?: return null
        return if (scheme == "https" || scheme == "content" || scheme == "android.resource") trimmed else null
    }

    private fun sanitizeLocalUri(raw: String?): String? {
        val trimmed = raw?.trim().orEmpty()
        if (trimmed.isEmpty()) return null
        val scheme = runCatching { Uri.parse(trimmed).scheme?.lowercase() }.getOrNull() ?: return null
        return if (scheme == "content") trimmed else null
    }
}
