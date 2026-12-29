package com.muaraai.sonora.data.prefs

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import com.muaraai.sonora.playback.EqMath
import com.muaraai.sonora.playback.EqPreset
import com.muaraai.sonora.ui.theme.AppLanguage
import java.io.IOException
import java.time.ZoneId

enum class ThemeMode { DARK, AMOLED, LIGHT, SYSTEM }
enum class LibraryViewMode { LIST, GRID }
enum class AudioQuality(val label: String, val targetKbps: Int) {
    LOW("64 kbps", 64),
    MEDIUM("128 kbps", 128),
    HIGH("Best", 256)
}

data class SonoraPrefs(
    val displayName: String = "",
    val timezoneId: String = ZoneId.systemDefault().id,
    val themeMode: ThemeMode = ThemeMode.DARK,
    val libraryViewMode: LibraryViewMode = LibraryViewMode.LIST,
    val pinnedPlaylistIds: List<Long> = emptyList(),
    val localFolderUris: Set<String> = emptySet(),
    val excludedFolderUris: Set<String> = emptySet(),
    val minAudioDurationSec: Int = 60,
    val minAudioSizeKb: Int = 100,
    val searchHistory: List<String> = emptyList(),
    val dismissedUpdateTag: String = "",
    val autoplayEnabled: Boolean = true,
    val appLanguage: AppLanguage = AppLanguage.EN,
    val audioQuality: AudioQuality = AudioQuality.MEDIUM,
    val estimatedDataBytes: Long = 0L,
    val userNumberId: String = "",
    val userHashId: String = "",
    val profileAvatarUri: String = "",
    val lastSeenVersionCode: Int = 0,
    val offlineMode: Boolean = false,
    val wifiOnlyDownloads: Boolean = false,
    val eqEnabled: Boolean = false,
    val eqPreset: EqPreset = EqPreset.FLAT,
    val eqBandsDb: List<Int> = EqPreset.FLAT.bandsDb
)

object PinnedPlaylistRules {
    const val MAX_PINNED = 4

    fun togglePin(current: List<Long>, playlistId: Long): List<Long> {
        return if (current.contains(playlistId)) {
            current.filterNot { it == playlistId }
        } else {
            (listOf(playlistId) + current).distinct().take(MAX_PINNED)
        }
    }

    fun normalizeZoneId(candidate: String, fallback: String = ZoneId.systemDefault().id): String {
        val trimmed = candidate.trim()
        if (trimmed.isEmpty()) return fallback
        return runCatching { ZoneId.of(trimmed).id }.getOrDefault(fallback)
    }
}

private val Context.sonoraDataStore by preferencesDataStore(name = "sonora_prefs")

class UserPreferences(private val context: Context) {
    private object Keys {
        val DISPLAY_NAME = stringPreferencesKey("display_name")
        val TIMEZONE_ID = stringPreferencesKey("timezone_id")
        val THEME_MODE = stringPreferencesKey("theme_mode")
        val LIBRARY_VIEW_MODE = stringPreferencesKey("library_view_mode")
        val PINNED_PLAYLIST_IDS = stringPreferencesKey("pinned_playlist_ids")
        val LOCAL_FOLDER_URIS = stringSetPreferencesKey("local_folder_uris")
        val EXCLUDED_FOLDER_URIS = stringSetPreferencesKey("excluded_folder_uris")
        val MIN_AUDIO_DURATION_SEC = intPreferencesKey("min_audio_duration_sec")
        val MIN_AUDIO_SIZE_KB = intPreferencesKey("min_audio_size_kb")
        val SEARCH_HISTORY = stringPreferencesKey("search_history")
        val DISMISSED_UPDATE_TAG = stringPreferencesKey("dismissed_update_tag")
        val AUTOPLAY_ENABLED = booleanPreferencesKey("autoplay_enabled")
        val APP_LANGUAGE = stringPreferencesKey("app_language")
        val AUDIO_QUALITY = stringPreferencesKey("audio_quality")
        val ESTIMATED_DATA_BYTES = longPreferencesKey("estimated_data_bytes")
        val USER_NUMBER_ID = stringPreferencesKey("user_number_id")
        val USER_HASH_ID = stringPreferencesKey("user_hash_id")
        val PROFILE_AVATAR_URI = stringPreferencesKey("profile_avatar_uri")
        val LAST_SEEN_VERSION_CODE = intPreferencesKey("last_seen_version_code")
        val OFFLINE_MODE = booleanPreferencesKey("offline_mode")
        val WIFI_ONLY_DOWNLOADS = booleanPreferencesKey("wifi_only_downloads")
        val EQ_ENABLED = booleanPreferencesKey("eq_enabled")
        val EQ_PRESET = stringPreferencesKey("eq_preset")
        val EQ_BANDS_DB = stringPreferencesKey("eq_bands_db")
    }

    val prefsFlow: Flow<SonoraPrefs> = context.sonoraDataStore.data
        .catch { ex ->
            if (ex is IOException) emit(emptyPreferences()) else throw ex
        }
        .map { prefs ->
        val tz = PinnedPlaylistRules.normalizeZoneId(
            prefs[Keys.TIMEZONE_ID].orEmpty()
        )
        val theme = prefs[Keys.THEME_MODE]
            ?.let { raw -> runCatching { ThemeMode.valueOf(raw) }.getOrNull() }
            ?: ThemeMode.DARK
        val viewMode = prefs[Keys.LIBRARY_VIEW_MODE]
            ?.let { raw -> runCatching { LibraryViewMode.valueOf(raw) }.getOrNull() }
            ?: LibraryViewMode.LIST
        val pinned = prefs[Keys.PINNED_PLAYLIST_IDS]
            .orEmpty()
            .split(",")
            .mapNotNull { it.trim().toLongOrNull() }
            .distinct()
            .take(PinnedPlaylistRules.MAX_PINNED)

        SonoraPrefs(
            displayName = prefs[Keys.DISPLAY_NAME].orEmpty(),
            timezoneId = tz,
            themeMode = theme,
            libraryViewMode = viewMode,
            pinnedPlaylistIds = pinned,
            localFolderUris = prefs[Keys.LOCAL_FOLDER_URIS].orEmpty(),
            excludedFolderUris = prefs[Keys.EXCLUDED_FOLDER_URIS].orEmpty(),
            minAudioDurationSec = (prefs[Keys.MIN_AUDIO_DURATION_SEC] ?: 60).coerceAtLeast(0),
            minAudioSizeKb = (prefs[Keys.MIN_AUDIO_SIZE_KB] ?: 100).coerceAtLeast(0),
            searchHistory = prefs[Keys.SEARCH_HISTORY].orEmpty()
                .split("\n")
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .take(10),
            dismissedUpdateTag = prefs[Keys.DISMISSED_UPDATE_TAG].orEmpty(),
            autoplayEnabled = prefs[Keys.AUTOPLAY_ENABLED] ?: true,
            appLanguage = prefs[Keys.APP_LANGUAGE]
                ?.let { raw -> runCatching { AppLanguage.valueOf(raw) }.getOrNull() }
                ?: AppLanguage.EN,
            audioQuality = prefs[Keys.AUDIO_QUALITY]
                ?.let { raw -> runCatching { AudioQuality.valueOf(raw) }.getOrNull() }
                ?: AudioQuality.MEDIUM,
            estimatedDataBytes = (prefs[Keys.ESTIMATED_DATA_BYTES] ?: 0L).coerceAtLeast(0L),
            userNumberId = prefs[Keys.USER_NUMBER_ID].orEmpty(),
            userHashId = prefs[Keys.USER_HASH_ID].orEmpty(),
            profileAvatarUri = prefs[Keys.PROFILE_AVATAR_URI].orEmpty(),
            lastSeenVersionCode = (prefs[Keys.LAST_SEEN_VERSION_CODE] ?: 0).coerceAtLeast(0),
            offlineMode = prefs[Keys.OFFLINE_MODE] ?: false,
            wifiOnlyDownloads = prefs[Keys.WIFI_ONLY_DOWNLOADS] ?: false,
            eqEnabled = prefs[Keys.EQ_ENABLED] ?: false,
            eqPreset = prefs[Keys.EQ_PRESET]
                ?.let { raw -> runCatching { EqPreset.valueOf(raw) }.getOrNull() }
                ?: EqPreset.FLAT,
            eqBandsDb = EqMath.parseBandsCsv(prefs[Keys.EQ_BANDS_DB].orEmpty())
        )
    }

    suspend fun setDisplayName(name: String) {
        context.sonoraDataStore.edit { it[Keys.DISPLAY_NAME] = name.trim().take(40) }
    }

    suspend fun setTimezone(zoneId: String) {
        val safe = PinnedPlaylistRules.normalizeZoneId(zoneId)
        context.sonoraDataStore.edit { it[Keys.TIMEZONE_ID] = safe }
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        context.sonoraDataStore.edit { it[Keys.THEME_MODE] = mode.name }
    }

    suspend fun setLibraryViewMode(mode: LibraryViewMode) {
        context.sonoraDataStore.edit { it[Keys.LIBRARY_VIEW_MODE] = mode.name }
    }

    suspend fun togglePinnedPlaylist(playlistId: Long): Long? {
        var evictedId: Long? = null
        context.sonoraDataStore.edit { prefs ->
            val current = prefs[Keys.PINNED_PLAYLIST_IDS]
                .orEmpty()
                .split(",")
                .mapNotNull { it.trim().toLongOrNull() }
                .distinct()
            if (!current.contains(playlistId) && current.size >= PinnedPlaylistRules.MAX_PINNED) {
                evictedId = current.lastOrNull()
            }
            val updated = PinnedPlaylistRules.togglePin(current, playlistId)
            prefs[Keys.PINNED_PLAYLIST_IDS] = updated.joinToString(",")
        }
        return evictedId
    }

    suspend fun removePinnedPlaylist(playlistId: Long) {
        context.sonoraDataStore.edit { prefs ->
            val current = prefs[Keys.PINNED_PLAYLIST_IDS]
                .orEmpty()
                .split(",")
                .mapNotNull { it.trim().toLongOrNull() }
            if (current.contains(playlistId)) {
                prefs[Keys.PINNED_PLAYLIST_IDS] = current.filterNot { it == playlistId }.joinToString(",")
            }
        }
    }

    suspend fun addLocalFolderUri(uriString: String) {
        val clean = uriString.trim()
        if (clean.isEmpty()) return
        context.sonoraDataStore.edit { prefs ->
            val current = prefs[Keys.LOCAL_FOLDER_URIS].orEmpty()
            prefs[Keys.LOCAL_FOLDER_URIS] = current + clean
        }
    }

    suspend fun removeLocalFolderUri(uriString: String) {
        context.sonoraDataStore.edit { prefs ->
            val current = prefs[Keys.LOCAL_FOLDER_URIS].orEmpty()
            prefs[Keys.LOCAL_FOLDER_URIS] = current - uriString
        }
    }

    suspend fun addExcludedFolderUri(uriString: String) {
        val clean = uriString.trim()
        if (clean.isEmpty()) return
        context.sonoraDataStore.edit { prefs ->
            val current = prefs[Keys.EXCLUDED_FOLDER_URIS].orEmpty()
            prefs[Keys.EXCLUDED_FOLDER_URIS] = current + clean
        }
    }

    suspend fun removeExcludedFolderUri(uriString: String) {
        context.sonoraDataStore.edit { prefs ->
            val current = prefs[Keys.EXCLUDED_FOLDER_URIS].orEmpty()
            prefs[Keys.EXCLUDED_FOLDER_URIS] = current - uriString
        }
    }

    suspend fun setMinAudioDurationSec(seconds: Int) {
        context.sonoraDataStore.edit { prefs ->
            prefs[Keys.MIN_AUDIO_DURATION_SEC] = seconds.coerceAtLeast(0)
        }
    }

    suspend fun setMinAudioSizeKb(kb: Int) {
        context.sonoraDataStore.edit { prefs ->
            prefs[Keys.MIN_AUDIO_SIZE_KB] = kb.coerceAtLeast(0)
        }
    }

    suspend fun addSearchHistory(query: String) {
        val clean = query.trim().replace("\n", " ")
        if (clean.length < 2) return
        context.sonoraDataStore.edit { prefs ->
            val current = prefs[Keys.SEARCH_HISTORY].orEmpty()
                .split("\n")
                .map { it.trim() }
                .filter { it.isNotEmpty() && !it.equals(clean, ignoreCase = true) }
            prefs[Keys.SEARCH_HISTORY] = (listOf(clean) + current).take(10).joinToString("\n")
        }
    }

    suspend fun removeSearchHistoryItem(query: String) {
        val clean = query.trim()
        if (clean.isEmpty()) return
        context.sonoraDataStore.edit { prefs ->
            val current = prefs[Keys.SEARCH_HISTORY].orEmpty()
                .split("\n")
                .map { it.trim() }
                .filter { it.isNotEmpty() && !it.equals(clean, ignoreCase = true) }
            prefs[Keys.SEARCH_HISTORY] = current.joinToString("\n")
        }
    }

    suspend fun clearSearchHistory() {
        context.sonoraDataStore.edit { prefs ->
            prefs[Keys.SEARCH_HISTORY] = ""
        }
    }

    suspend fun dismissUpdateTag(tag: String) {
        context.sonoraDataStore.edit { prefs ->
            prefs[Keys.DISMISSED_UPDATE_TAG] = tag.trim()
        }
    }

    suspend fun setAutoplayEnabled(enabled: Boolean) {
        context.sonoraDataStore.edit { prefs ->
            prefs[Keys.AUTOPLAY_ENABLED] = enabled
        }
    }

    suspend fun setAppLanguage(language: AppLanguage) {
        context.sonoraDataStore.edit { prefs ->
            prefs[Keys.APP_LANGUAGE] = language.name
        }
    }

    suspend fun setAudioQuality(quality: AudioQuality) {
        context.sonoraDataStore.edit { prefs ->
            prefs[Keys.AUDIO_QUALITY] = quality.name
        }
    }

    suspend fun addEstimatedDataBytes(bytes: Long) {
        if (bytes <= 0L) return
        context.sonoraDataStore.edit { prefs ->
            val current = prefs[Keys.ESTIMATED_DATA_BYTES] ?: 0L
            prefs[Keys.ESTIMATED_DATA_BYTES] = current + bytes
        }
    }

    suspend fun resetEstimatedDataBytes() {
        context.sonoraDataStore.edit { prefs ->
            prefs[Keys.ESTIMATED_DATA_BYTES] = 0L
        }
    }

    suspend fun setUserIds(numberId: String, hashId: String) {
        val cleanNum = numberId.trim().take(20)
        val cleanHash = hashId.trim().take(32)
        if (cleanNum.isEmpty() || cleanHash.isEmpty()) return
        context.sonoraDataStore.edit { prefs ->
            prefs[Keys.USER_NUMBER_ID] = cleanNum
            prefs[Keys.USER_HASH_ID] = cleanHash
        }
    }

    suspend fun setProfileAvatarUri(uriString: String) {
        context.sonoraDataStore.edit { prefs ->
            prefs[Keys.PROFILE_AVATAR_URI] = uriString.trim()
        }
    }

    suspend fun setLastSeenVersionCode(versionCode: Int) {
        if (versionCode <= 0) return
        context.sonoraDataStore.edit { prefs ->
            prefs[Keys.LAST_SEEN_VERSION_CODE] = versionCode
        }
    }

    suspend fun setOfflineMode(enabled: Boolean) {
        context.sonoraDataStore.edit { prefs ->
            prefs[Keys.OFFLINE_MODE] = enabled
        }
    }

    suspend fun setWifiOnlyDownloads(enabled: Boolean) {
        context.sonoraDataStore.edit { prefs ->
            prefs[Keys.WIFI_ONLY_DOWNLOADS] = enabled
        }
    }

    suspend fun setEqEnabled(enabled: Boolean) {
        context.sonoraDataStore.edit { prefs ->
            prefs[Keys.EQ_ENABLED] = enabled
        }
    }

    suspend fun setEqPreset(preset: EqPreset, bandsDb: List<Int> = preset.bandsDb) {
        context.sonoraDataStore.edit { prefs ->
            prefs[Keys.EQ_PRESET] = preset.name
            prefs[Keys.EQ_BANDS_DB] = EqMath.toBandsCsv(bandsDb)
        }
    }
}
