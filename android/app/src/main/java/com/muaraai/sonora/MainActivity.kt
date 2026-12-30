package com.muaraai.sonora

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.os.Build
import android.os.Bundle
import android.provider.OpenableColumns
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.work.WorkInfo
import com.muaraai.sonora.data.backup.BackupCrypto
import com.muaraai.sonora.data.backup.BackupManager
import com.muaraai.sonora.data.backup.PlaylistImporter
import com.muaraai.sonora.data.db.PlaylistEntity
import com.muaraai.sonora.data.local.LocalScanFilter
import com.muaraai.sonora.data.local.SquareImageHelper
import com.muaraai.sonora.data.local.UserIdentityHelper
import com.muaraai.sonora.data.native.MedioraBridge
import com.muaraai.sonora.data.remote.YouTubeClient
import com.muaraai.sonora.data.prefs.LibraryViewMode
import com.muaraai.sonora.data.prefs.SonoraPrefs
import com.muaraai.sonora.data.prefs.ThemeMode
import com.muaraai.sonora.data.update.AppUpdateInfo
import com.muaraai.sonora.data.update.UpdateChecker
import com.muaraai.sonora.domain.SmartDiscovery
import com.muaraai.sonora.domain.StatsAggregator
import com.muaraai.sonora.domain.StatsSourceFilter
import com.muaraai.sonora.domain.model.StatsPeriod
import com.muaraai.sonora.domain.model.Track
import com.muaraai.sonora.domain.repository.LyricsResult
import com.muaraai.sonora.playback.AudioEqualizerHolder
import com.muaraai.sonora.playback.EqPreset
import com.muaraai.sonora.playback.EqSettings
import com.muaraai.sonora.ui.components.LocalActiveDownloads
import com.muaraai.sonora.ui.components.MiniPlayer
import com.muaraai.sonora.ui.components.SonoraBottomNavBar
import com.muaraai.sonora.ui.components.SonoraDialog
import com.muaraai.sonora.ui.components.SonoraTab
import com.muaraai.sonora.ui.components.SonoraTextField
import com.muaraai.sonora.ui.components.TrackActionSheet
import com.muaraai.sonora.ui.home.ArtistDetailScreen
import com.muaraai.sonora.ui.home.HomeScreen
import com.muaraai.sonora.ui.library.LibraryFilter
import com.muaraai.sonora.ui.library.LibraryScreen
import com.muaraai.sonora.ui.library.PlaylistDetailScreen
import com.muaraai.sonora.ui.player.EqualizerSheet
import com.muaraai.sonora.ui.player.LyricsSheet
import com.muaraai.sonora.ui.player.NowPlayingSheet
import com.muaraai.sonora.ui.player.QueueSheet
import com.muaraai.sonora.ui.search.SearchScreen
import com.muaraai.sonora.ui.settings.SettingsScreen
import com.muaraai.sonora.ui.stats.ShareCardFormat
import com.muaraai.sonora.ui.stats.ShareCardRenderer
import com.muaraai.sonora.ui.stats.StatsScreen
import com.muaraai.sonora.ui.theme.SonoraTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.time.ZoneId
import java.util.Locale

private enum class SubScreen { NONE, STATS, SETTINGS, PLAYLIST, ARTIST }

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val container = (application as SonoraApp).container

        setContent {
            val prefs by container.userPreferences.prefsFlow.collectAsState(initial = SonoraPrefs())
            val darkTheme = when (prefs.themeMode) {
                ThemeMode.DARK, ThemeMode.AMOLED -> true
                ThemeMode.LIGHT -> false
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
            }

            SonoraTheme(
                darkTheme = darkTheme,
                amoled = prefs.themeMode == ThemeMode.AMOLED,
                language = prefs.appLanguage
            ) {
                SonoraRoot(container = container, prefs = prefs)
            }
        }
    }
}

@Composable
private fun SonoraRoot(
    container: AppContainer,
    prefs: SonoraPrefs
) {
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    val pagerState = rememberPagerState(initialPage = 0) { SonoraTab.entries.size }
    var subScreen by remember { mutableStateOf(SubScreen.NONE) }
    var previousSubScreen by remember { mutableStateOf(SubScreen.NONE) }
    var selectedPlaylist by remember { mutableStateOf<PlaylistEntity?>(null) }
    var selectedArtistName by remember { mutableStateOf<String?>(null) }
    var artistYouTubeTracks by remember { mutableStateOf<List<Track>>(emptyList()) }
    var isLoadingArtistTracks by remember { mutableStateOf(false) }
    var libraryFilter by remember { mutableStateOf(LibraryFilter.ALL) }
    var showNowPlaying by remember { mutableStateOf(false) }
    var searchTrigger by remember { mutableStateOf(0) }
    var showQueue by remember { mutableStateOf(false) }
    var showLyrics by remember { mutableStateOf(false) }
    var showEqualizer by remember { mutableStateOf(false) }
    var currentLyrics by remember { mutableStateOf<LyricsResult?>(null) }
    var isLoadingLyrics by remember { mutableStateOf(false) }
    var lyricsError by remember { mutableStateOf<String?>(null) }
    var statsPeriod by remember { mutableStateOf(StatsPeriod.THIS_WEEK) }
    var statsSourceFilter by remember { mutableStateOf(StatsSourceFilter.ALL) }

    var searchQuery by remember { mutableStateOf("") }
    var searchSuggestions by remember { mutableStateOf<List<String>>(emptyList()) }
    var suppressSuggestions by remember { mutableStateOf(false) }
    var youtubeResults by remember { mutableStateOf<List<Track>>(emptyList()) }
    var popularTracks by remember { mutableStateOf<List<Track>>(emptyList()) }
    var isLoadingPopular by remember { mutableStateOf(true) }
    var isSearchingYt by remember { mutableStateOf(false) }
    var searchError by remember { mutableStateOf<String?>(null) }

    var medioraVersion by remember { mutableStateOf("checking...") }
    var downloadedBytes by remember { mutableStateOf(0L) }
    var hasAudioPermission by remember { mutableStateOf(container.mediaStoreScanner.hasAudioPermission()) }
    var availableUpdate by remember { mutableStateOf<AppUpdateInfo?>(null) }
    var isDownloadingUpdate by remember { mutableStateOf(false) }
    var showImportDialog by remember { mutableStateOf(false) }
    var importUrlInput by remember { mutableStateOf("") }
    var isImporting by remember { mutableStateOf(false) }
    val importFileLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null || isImporting) return@rememberLauncherForActivityResult
        scope.launch {
            isImporting = true
            val displayName = container.application.contentResolver.query(uri, null, null, null, null)?.use { c ->
                val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0 && c.moveToFirst()) c.getString(idx) else null
            } ?: "playlist.backup"
            val result = PlaylistImporter.importFromUri(container.application, uri, displayName, container.database)
            result.onSuccess { summary ->
                val skip = if (summary.unresolvedSkipped > 0) " (${summary.unresolvedSkipped} skipped)" else ""
                snackbarHostState.showSnackbar(
                    "Imported ${summary.tracksAdded} tracks into ${summary.playlistsCreated} playlists$skip"
                )
                showImportDialog = false
            }.onFailure { err ->
                snackbarHostState.showSnackbar(err.message ?: "Import failed")
            }
            isImporting = false
        }
    }
    var isCheckingUpdate by remember { mutableStateOf(false) }
    var lastUpdateCheckAtMs by remember { mutableLongStateOf(0L) }
    var showWhatsNewDialog by remember { mutableStateOf(false) }
    var pendingBackupPassphrase by remember { mutableStateOf("") }
    var pendingGallerySave by remember { mutableStateOf<Pair<Bitmap, ShareCardFormat>?>(null) }
    var actionSheetTrack by remember { mutableStateOf<Track?>(null) }
    var pendingCoverEditTrack by remember { mutableStateOf<Track?>(null) }

    val playbackState by container.playbackController.state.collectAsState()

    val syncContext = androidx.compose.ui.platform.LocalContext.current
    // Poll queued remote CLI/MCP commands from paired Desktop over encrypted LAN sync.
    LaunchedEffect(Unit) {
        val syncPrefs = syncContext.getSharedPreferences("sonora_sync_prefs", android.content.Context.MODE_PRIVATE)
        while (true) {
            kotlinx.coroutines.delay(3_000L)
            val peer = syncPrefs.getString("peer_id", null)?.let { pid ->
                val rawTok = syncPrefs.getString("device_token", null) ?: return@let null
                val tok = com.muaraai.sonora.data.sync.SyncTokenCipher.decrypt(rawTok) ?: return@let null
                val ip = syncPrefs.getString("host_ip", null) ?: return@let null
                val port = syncPrefs.getInt("host_port", 0)
                if (port <= 0) return@let null
                com.muaraai.sonora.data.sync.PairedPeer(
                    peerId = pid,
                    deviceToken = tok,
                    hostName = syncPrefs.getString("host_name", "Sonora Desktop").orEmpty(),
                    hostSnrId = syncPrefs.getString("host_snr_id", "").orEmpty(),
                    hostIp = ip,
                    hostPort = port
                )
            } ?: continue
            val cmds = com.muaraai.sonora.data.sync.SonoraSyncClient.pollAndroidCommands(peer)
                .getOrNull() ?: continue
            for ((cmd, posMs) in cmds) {
                when (cmd) {
                    "play" -> if (!container.playbackController.state.value.isPlaying) {
                        container.playbackController.togglePlayPause()
                    }
                    "pause" -> if (container.playbackController.state.value.isPlaying) {
                        container.playbackController.togglePlayPause()
                    }
                    "toggle" -> container.playbackController.togglePlayPause()
                    "next" -> container.playbackController.skipNext()
                    "prev" -> container.playbackController.skipPrevious()
                    "seek" -> if (posMs != null && posMs >= 0L) {
                        container.playbackController.seekTo(posMs)
                    }
                }
            }
        }
    }
    val allTracks by container.trackRepository.observeAll().collectAsState(initial = emptyList())
    val likedTracks by container.trackRepository.observeLiked().collectAsState(initial = emptyList())
    val likedIds = remember(likedTracks) { likedTracks.mapTo(mutableSetOf()) { it.id } }
    val localTracks by container.trackRepository.observeLocal().collectAsState(initial = emptyList())
    val downloadTracks by container.trackRepository.observeDownloads().collectAsState(initial = emptyList())
    val recentTracks by container.trackRepository.observeRecent(limit = 15).collectAsState(initial = emptyList())
    val historyTracks by container.trackRepository.observeRecent(limit = 150).collectAsState(initial = emptyList())
    val playlists by container.playlistRepository.observeAll().collectAsState(initial = emptyList())
    val listeningEvents by container.trackRepository.observeListeningEvents().collectAsState(initial = emptyList())
    val localSearchResults by remember(searchQuery) {
        container.searchRepository.searchLocal(searchQuery)
    }.collectAsState(initial = emptyList())
    val allDownloadStates by container.downloadRepository.observeAllDownloads().collectAsState(initial = emptyMap())
    val activeDownloads = remember(allDownloadStates) { allDownloadStates.filterValues { it.isActive } }
    var previousActiveDownloadIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var trackTitleById by remember { mutableStateOf<Map<String, String>>(emptyMap()) }

    val context = container.application
    val currentScanFilter = remember(prefs.minAudioDurationSec, prefs.minAudioSizeKb, prefs.excludedFolderUris) {
        LocalScanFilter(
            minDurationSec = prefs.minAudioDurationSec,
            minSizeKb = prefs.minAudioSizeKb,
            excludedFolderTokens = prefs.excludedFolderUris
                .map { LocalScanFilter.tokenFromTreeUri(it) }
                .filter { it.isNotBlank() }
                .toSet()
        )
    }

    val navigateBack: () -> Unit = {
        subScreen = if (subScreen == SubScreen.SETTINGS && previousSubScreen == SubScreen.STATS) {
            previousSubScreen = SubScreen.NONE
            SubScreen.STATS
        } else {
            previousSubScreen = SubScreen.NONE
            SubScreen.NONE
        }
    }

    BackHandler(enabled = subScreen != SubScreen.NONE) {
        navigateBack()
    }
    BackHandler(enabled = subScreen == SubScreen.NONE && pagerState.currentPage != SonoraTab.HOME.ordinal) {
        if (pagerState.currentPage == SonoraTab.SEARCH.ordinal && searchQuery.isNotBlank()) {
            searchQuery = ""
        } else {
            scope.launch { pagerState.animateScrollToPage(SonoraTab.HOME.ordinal) }
        }
    }

    val toggleLike: (Track) -> Unit = { track ->
        val nextLiked = !track.isLiked
        container.playbackController.notifyTrackLiked(track.id, nextLiked)
        scope.launch {
            container.trackRepository.setLiked(track, nextLiked)
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasAudioPermission = granted
        if (granted) {
            scope.launch { container.trackRepository.syncLocalMediaStore(prefs.localFolderUris, currentScanFilter) }
        }
    }

    val galleryPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        val pending = pendingGallerySave
        pendingGallerySave = null
        if (granted && pending != null) {
            scope.launch {
                ShareCardRenderer.saveToGallery(context, pending.first, pending.second)
                    .onSuccess { snackbarHostState.showSnackbar("Saved to Pictures/Sonora") }
                    .onFailure { snackbarHostState.showSnackbar("Could not save image") }
            }
        } else if (!granted) {
            scope.launch { snackbarHostState.showSnackbar("Storage permission required to save image") }
        }
    }

    val folderPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
            scope.launch {
                container.userPreferences.addLocalFolderUri(uri.toString())
                val count = container.trackRepository.syncLocalMediaStore(
                    prefs.localFolderUris + uri.toString(),
                    currentScanFilter
                )
                snackbarHostState.showSnackbar("Indexed $count local tracks")
            }
        }
    }

    val backupExportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri ->
        val pw = pendingBackupPassphrase
        pendingBackupPassphrase = ""
        if (uri != null && pw.isNotBlank() && pw.length >= BackupCrypto.MIN_PASSPHRASE_LEN) {
            scope.launch {
                BackupManager.exportEncrypted(context, uri, pw, container.database, container.userPreferences)
                    .onSuccess { count -> snackbarHostState.showSnackbar("Encrypted backup saved ($count items)") }
                    .onFailure { snackbarHostState.showSnackbar("Backup export failed") }
            }
        } else if (uri != null) {
            scope.launch {
                snackbarHostState.showSnackbar("Passphrase must be at least ${BackupCrypto.MIN_PASSPHRASE_LEN} characters")
            }
        }
    }

    val backupImportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        val pw = pendingBackupPassphrase
        pendingBackupPassphrase = ""
        if (uri != null && pw.isNotBlank()) {
            scope.launch {
                BackupManager.importEncrypted(context, uri, pw, container.database, container.userPreferences)
                    .onSuccess { count -> snackbarHostState.showSnackbar("Restored $count items") }
                    .onFailure { snackbarHostState.showSnackbar("Wrong passphrase or invalid backup") }
            }
        }
    }

    val excludedFolderPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                container.userPreferences.addExcludedFolderUri(uri.toString())
                val updatedFilter = currentScanFilter.copy(
                    excludedFolderTokens = currentScanFilter.excludedFolderTokens +
                        LocalScanFilter.tokenFromTreeUri(uri.toString())
                )
                val count = container.trackRepository.syncLocalMediaStore(prefs.localFolderUris, updatedFilter)
                snackbarHostState.showSnackbar("Excluded folder. $count tracks remaining.")
            }
        }
    }

    val profileAvatarPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val dest = SquareImageHelper.profileAvatarFile(context)
                SquareImageHelper.saveSquareJpeg(context, uri, dest, targetSizePx = 256)
                    .onSuccess { savedUri ->
                        container.userPreferences.setProfileAvatarUri(savedUri)
                        snackbarHostState.showSnackbar("Profile avatar updated")
                    }
                    .onFailure {
                        snackbarHostState.showSnackbar("Could not update avatar")
                    }
            }
        }
    }

    val trackCoverPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri ->
        val targetTrack = pendingCoverEditTrack
        pendingCoverEditTrack = null
        if (uri != null && targetTrack != null) {
            scope.launch {
                val dest = SquareImageHelper.customCoverFile(context, targetTrack.id)
                SquareImageHelper.saveSquareJpeg(context, uri, dest, targetSizePx = 512)
                    .onSuccess { savedUri ->
                        val updated = container.trackRepository.updateTrackMetadata(
                            track = targetTrack,
                            title = targetTrack.title,
                            artist = targetTrack.artist,
                            album = targetTrack.album,
                            artworkUri = savedUri
                        )
                        container.playbackController.notifyTrackUpdated(updated)
                        actionSheetTrack = updated
                        snackbarHostState.showSnackbar("Cover updated")
                    }
                    .onFailure {
                        snackbarHostState.showSnackbar("Could not update cover")
                    }
            }
        }
    }

    LaunchedEffect(prefs.autoplayEnabled) {
        container.playbackController.setAutoplayEnabled(prefs.autoplayEnabled)
    }

    LaunchedEffect(prefs.audioQuality) {
        container.playbackController.setAudioQuality(prefs.audioQuality)
    }

    LaunchedEffect(prefs.offlineMode) {
        container.playbackController.setOfflineMode(prefs.offlineMode)
    }

    LaunchedEffect(prefs.eqEnabled, prefs.eqPreset, prefs.eqBandsDb) {
        AudioEqualizerHolder.updateSettings(
            EqSettings(
                enabled = prefs.eqEnabled,
                preset = prefs.eqPreset,
                bandsDb = prefs.eqBandsDb
            )
        )
    }

    LaunchedEffect(Unit) {
        container.playbackController.setDataUsageListener { bytes ->
            scope.launch { container.userPreferences.addEstimatedDataBytes(bytes) }
        }
    }

    val dataUsageLabel = remember(prefs.estimatedDataBytes) {
        val mb = prefs.estimatedDataBytes / (1024.0 * 1024.0)
        if (mb >= 1024.0) String.format(Locale.US, "%.2f GB", mb / 1024.0)
        else String.format(Locale.US, "%.1f MB", mb)
    }

    LaunchedEffect(Unit) {
        val loadedPrefs = container.userPreferences.prefsFlow.first()
        if (loadedPrefs.userHashId.isBlank() || loadedPrefs.userNumberId.isBlank()) {
            val generated = UserIdentityHelper.generateOfflineId()
            container.userPreferences.setUserIds(generated.numberId, generated.hashId)
        }
        if (loadedPrefs.lastSeenVersionCode == 0) {
            container.userPreferences.setLastSeenVersionCode(BuildConfig.VERSION_CODE)
        } else if (loadedPrefs.lastSeenVersionCode < BuildConfig.VERSION_CODE) {
            showWhatsNewDialog = true
        }
        // Let the first Compose frame render smoothly before starting IO/network work.
        delay(350L)
        val startupFilter = LocalScanFilter(
            minDurationSec = loadedPrefs.minAudioDurationSec,
            minSizeKb = loadedPrefs.minAudioSizeKb,
            excludedFolderTokens = loadedPrefs.excludedFolderUris
                .map { LocalScanFilter.tokenFromTreeUri(it) }
                .filter { it.isNotBlank() }
                .toSet()
        )
        if (hasAudioPermission || loadedPrefs.localFolderUris.isNotEmpty()) {
            container.trackRepository.syncLocalMediaStore(loadedPrefs.localFolderUris, startupFilter)
        }
        downloadedBytes = container.downloadRepository.totalDownloadedBytes()
        if (!loadedPrefs.offlineMode) {
            isLoadingPopular = true
            val seedEvents = runCatching { container.trackRepository.observeListeningEvents().first() }.getOrDefault(emptyList())
            val seedLiked = runCatching { container.trackRepository.observeLiked().first() }.getOrDefault(emptyList())
            val discoveryQueries = SmartDiscovery.buildQueries(seedEvents, seedLiked, loadedPrefs.searchHistory)
            val discovered = mutableListOf<Track>()
            discoveryQueries.forEach { q ->
                container.searchRepository.searchYouTube(q, limit = 8)
                    .onSuccess { discovered += it }
            }
            popularTracks = SmartDiscovery.filterSingleTracks(discovered).take(12)
        }
        isLoadingPopular = false
    }

    // Check for app updates independently so slow local scans or discovery calls never block it.
    val lifecycleOwner = LocalLifecycleOwner.current
    val triggerAutoUpdateCheck: () -> Unit = {
        val now = System.currentTimeMillis()
        val elapsed = now - lastUpdateCheckAtMs
        if (!isCheckingUpdate &&
            !isDownloadingUpdate &&
            availableUpdate == null &&
            !prefs.offlineMode &&
            (lastUpdateCheckAtMs == 0L || elapsed >= 15L * 60L * 1000L)
        ) {
            isCheckingUpdate = true
            lastUpdateCheckAtMs = now
            scope.launch {
                try {
                    val latestPrefs = container.userPreferences.prefsFlow.first()
                    if (!latestPrefs.offlineMode) {
                        UpdateChecker.checkForUpdate(BuildConfig.VERSION_NAME).onSuccess { update ->
                            if (update != null && update.versionTag != latestPrefs.dismissedUpdateTag) {
                                availableUpdate = update
                            }
                        }
                    }
                } finally {
                    isCheckingUpdate = false
                }
            }
        }
    }
    LaunchedEffect(Unit) {
        delay(350L)
        triggerAutoUpdateCheck()
    }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                triggerAutoUpdateCheck()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(playbackState.errorMessage) {
        val msg = playbackState.errorMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        container.playbackController.clearError()
    }

    // Load cached YouTube artist avatars and lazily backfill missing ones from listening history.
    val backfilledArtists = remember { mutableSetOf<String>() }
    LaunchedEffect(Unit) {
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            YouTubeClient.loadAvatarCache(context.filesDir)
        }
    }
    LaunchedEffect(recentTracks, prefs.offlineMode) {
        if (prefs.offlineMode) return@LaunchedEffect
        val cached = YouTubeClient.artistAvatars.value
        val missing = recentTracks
            .filter { it.source == com.muaraai.sonora.data.db.TrackSource.YOUTUBE }
            .map { it.artist.trim() }
            .filter {
                it.isNotBlank() &&
                    it != "YouTube" &&
                    it != "Unknown Artist" &&
                    it.lowercase() !in cached &&
                    backfilledArtists.add(it.lowercase())
            }
            .distinct()
            .take(5)
        missing.forEach { artist ->
            container.searchRepository.searchYouTube(artist, limit = 3)
        }
    }

    LaunchedEffect(subScreen, selectedArtistName) {
        if (subScreen != SubScreen.ARTIST) return@LaunchedEffect
        val artist = selectedArtistName ?: return@LaunchedEffect
        artistYouTubeTracks = emptyList()
        isLoadingArtistTracks = true
        container.searchRepository.searchYouTube(artist, limit = 12)
            .onSuccess { artistYouTubeTracks = it }
        isLoadingArtistTracks = false
    }

    // Re-fetch lyrics automatically when the active track changes while LyricsSheet is open.
    LaunchedEffect(showLyrics, playbackState.currentTrack?.id) {
        if (!showLyrics) return@LaunchedEffect
        val track = playbackState.currentTrack ?: return@LaunchedEffect
        isLoadingLyrics = true
        lyricsError = null
        currentLyrics = null
        container.lyricsRepository.fetchLyrics(track)
            .onSuccess { currentLyrics = it }
            .onFailure { lyricsError = "Could not load lyrics" }
        isLoadingLyrics = false
    }

    // Debounced live YouTube search (350ms) and suggestions (220ms, in parallel so slow suggestions never block results).
    LaunchedEffect(searchQuery, searchTrigger, prefs.offlineMode) {
        val trimmed = searchQuery.trim()
        searchError = null
        if (trimmed.isEmpty() || prefs.offlineMode) {
            youtubeResults = emptyList()
            searchSuggestions = emptyList()
            isSearchingYt = false
            return@LaunchedEffect
        }
        val showSuggestions = !suppressSuggestions && trimmed.length >= 2
        if (showSuggestions) {
            launch {
                delay(220L)
                val items = YouTubeClient.fetchSearchSuggestions(trimmed, limit = 5)
                if (!suppressSuggestions && searchQuery.trim() == trimmed) {
                    searchSuggestions = items
                }
            }
        } else {
            searchSuggestions = emptyList()
        }
        delay(350L)
        isSearchingYt = true
        container.searchRepository.searchYouTube(trimmed)
            .onSuccess { youtubeResults = it }
            .onFailure { searchError = it.message ?: "YouTube search failed" }
        isSearchingYt = false
    }

    val zoneId = remember(prefs.timezoneId) {
        runCatching { ZoneId.of(prefs.timezoneId) }.getOrDefault(ZoneId.systemDefault())
    }
    val statsSummary = remember(listeningEvents, statsPeriod, zoneId, statsSourceFilter) {
        StatsAggregator.aggregate(
            events = listeningEvents,
            period = statsPeriod,
            zoneId = zoneId,
            sourceFilter = statsSourceFilter
        )
    }
    val artworkByTrackId = remember(allTracks) {
        allTracks.associate { it.id to it.artworkUri }
    }

    val palette = SonoraTheme.colors
    val strings = SonoraTheme.strings

    LaunchedEffect(playbackState.currentTrack) {
        if (playbackState.currentTrack == null) {
            showNowPlaying = false
            showLyrics = false
            showQueue = false
        }
    }

    LaunchedEffect(allDownloadStates) {
        val currentActive = allDownloadStates.filterValues { it.isActive }.keys
        val finishedIds = previousActiveDownloadIds - currentActive
        previousActiveDownloadIds = currentActive
        if (finishedIds.isEmpty()) return@LaunchedEffect
        for (id in finishedIds) {
            val done = allDownloadStates[id] ?: continue
            val title = trackTitleById[id] ?: allTracks.firstOrNull { it.id == id }?.title ?: id
            when (done.state) {
                WorkInfo.State.SUCCEEDED -> {
                    downloadedBytes = container.downloadRepository.totalDownloadedBytes()
                    container.trackRepository.getById(id)?.let { updated ->
                        container.playbackController.notifyTrackUpdated(updated)
                    }
                    snackbarHostState.showSnackbar(strings.downloadComplete(title))
                }
                WorkInfo.State.FAILED -> {
                    snackbarHostState.showSnackbar(strings.downloadFailed(done.error ?: title))
                }
                else -> Unit
            }
        }
    }

    val startDownload: (Track) -> Unit = { track ->
        trackTitleById = trackTitleById + (track.id to track.title)
        scope.launch {
            container.downloadRepository.enqueue(track, wifiOnly = prefs.wifiOnlyDownloads)
            snackbarHostState.showSnackbar(strings.downloadStarted(track.title))
        }
    }

    val cancelDownload: (Track) -> Unit = { track ->
        container.downloadRepository.cancel(track.id)
        scope.launch {
            snackbarHostState.showSnackbar(strings.downloadCancelled)
        }
    }

    CompositionLocalProvider(LocalActiveDownloads provides activeDownloads) {
    Scaffold(
        containerColor = palette.bg,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        bottomBar = {
            AnimatedVisibility(
                visible = subScreen == SubScreen.NONE,
                enter = fadeIn(tween(150)) + slideInVertically { it / 2 },
                exit = fadeOut(tween(120)) + slideOutVertically { it / 2 }
            ) {
                Column {
                    MiniPlayer(
                        state = playbackState,
                        onExpand = { showNowPlaying = true },
                        onTogglePlayPause = container.playbackController::togglePlayPause,
                        onSkipNext = container.playbackController::skipNext,
                        onSkipPrevious = container.playbackController::skipPrevious,
                        onToggleLike = toggleLike
                    )
                    SonoraBottomNavBar(
                        selectedTab = SonoraTab.entries[pagerState.targetPage],
                        onSelect = { tab ->
                            scope.launch { pagerState.animateScrollToPage(tab.ordinal) }
                        }
                    )
                }
            }
        }
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(palette.bg)
                .padding(padding)
        ) {
            AnimatedContent(
                targetState = subScreen,
                transitionSpec = {
                    (fadeIn(tween(180)) + slideInHorizontally { it / 12 }) togetherWith
                        (fadeOut(tween(140)) + slideOutHorizontally { -it / 16 })
                },
                label = "subScreenTransition"
            ) { screen ->
            when (screen) {
                SubScreen.STATS -> {
                    StatsScreen(
                        summary = statsSummary,
                        displayName = prefs.displayName,
                        dataUsageLabel = dataUsageLabel,
                        avatarUri = prefs.profileAvatarUri,
                        userHashId = prefs.userHashId,
                        userNumberId = prefs.userNumberId,
                        selectedPeriod = statsPeriod,
                        onSelectPeriod = { statsPeriod = it },
                        artworkByTrackId = artworkByTrackId,
                        selectedSourceFilter = statsSourceFilter,
                        onSelectSourceFilter = { statsSourceFilter = it },
                        onShareBitmap = { bitmap, format ->
                            scope.launch {
                                ShareCardRenderer.shareBitmap(context, bitmap, format)
                                    .onFailure { snackbarHostState.showSnackbar("Could not share card") }
                            }
                        },
                        onSaveBitmapToGallery = { bitmap, format ->
                            val needsLegacyPerm = Build.VERSION.SDK_INT <= Build.VERSION_CODES.P &&
                                ContextCompat.checkSelfPermission(
                                    context,
                                    Manifest.permission.WRITE_EXTERNAL_STORAGE
                                ) != PackageManager.PERMISSION_GRANTED
                            if (needsLegacyPerm) {
                                pendingGallerySave = bitmap to format
                                galleryPermissionLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                            } else {
                                scope.launch {
                                    ShareCardRenderer.saveToGallery(context, bitmap, format)
                                        .onSuccess { snackbarHostState.showSnackbar("Saved to Pictures/Sonora") }
                                        .onFailure { snackbarHostState.showSnackbar("Could not save image") }
                                }
                            }
                        },
                        onOpenTimezoneSettings = {
                            previousSubScreen = SubScreen.STATS
                            subScreen = SubScreen.SETTINGS
                        },
                        onBack = navigateBack
                    )
                }
                SubScreen.PLAYLIST -> {
                    val playlist = selectedPlaylist
                    if (playlist == null) {
                        subScreen = SubScreen.NONE
                    } else {
                        val playlistEntries by container.playlistRepository
                            .observeEntries(playlist.id)
                            .collectAsState(initial = emptyList())
                        val playlistTracks = remember(playlistEntries) { playlistEntries.map { it.track } }
                        val playlistRepeats = remember(playlistEntries) { playlistEntries.map { it.repeatCount } }
                        PlaylistDetailScreen(
                            playlist = playlist,
                            entries = playlistEntries,
                            currentTrackId = playbackState.currentTrack?.id,
                            activeDownloadIds = activeDownloads.keys,
                            onPlayAll = {
                                playlistTracks.firstOrNull()?.let { first ->
                                    container.playbackController.playTrack(
                                        track = first,
                                        queue = playlistTracks,
                                        lockToQueue = true,
                                        startIndex = 0,
                                        repeatCounts = playlistRepeats
                                    )
                                }
                            },
                            onShuffleAll = {
                                if (playlistEntries.isNotEmpty()) {
                                    val shuffledEntries = playlistEntries.shuffled()
                                    val shuffledTracks = shuffledEntries.map { it.track }
                                    val shuffledRepeats = shuffledEntries.map { it.repeatCount }
                                    container.playbackController.playTrack(
                                        track = shuffledTracks.first(),
                                        queue = shuffledTracks,
                                        lockToQueue = true,
                                        startIndex = 0,
                                        repeatCounts = shuffledRepeats
                                    )
                                }
                            },
                            onDownloadAll = {
                                val toDownload = playlistTracks.filter {
                                    !it.isOfflineAvailable && it.id !in activeDownloads.keys
                                }
                                if (toDownload.isNotEmpty()) {
                                    scope.launch {
                                        toDownload.forEach {
                                            container.downloadRepository.enqueue(it, wifiOnly = prefs.wifiOnlyDownloads)
                                        }
                                        snackbarHostState.showSnackbar("Queued ${toDownload.size} downloads")
                                    }
                                }
                            },
                            onRenamePlaylist = { newName ->
                                scope.launch {
                                    container.playlistRepository.rename(playlist.id, newName)
                                    selectedPlaylist = playlist.copy(name = newName)
                                }
                            },
                            onPlayTrack = { track, index ->
                                container.playbackController.playTrack(
                                    track = track,
                                    queue = playlistTracks,
                                    lockToQueue = true,
                                    startIndex = index,
                                    repeatCounts = playlistRepeats
                                )
                            },
                            onPlayNext = container.playbackController::playNext,
                            onMoveTrack = { fromIndex, toIndex ->
                                scope.launch {
                                    container.playlistRepository.moveTrack(playlist.id, fromIndex, toIndex)
                                }
                            },
                            onSetTrackRepeat = { track, count ->
                                scope.launch {
                                    container.playlistRepository.setTrackRepeat(playlist.id, track.id, count)
                                    val freshQueue = container.playbackController.state.value.queue
                                    val qIdx = freshQueue.indexOfFirst { it.id == track.id }
                                    if (qIdx >= 0) {
                                        container.playbackController.setTrackRepeatCount(qIdx, count)
                                    }
                                    snackbarHostState.showSnackbar("${track.title} → ${count}×")
                                }
                            },
                            onRemoveTrack = { entry ->
                                scope.launch {
                                    container.playlistRepository.removeTrack(playlist.id, entry.track.id)
                                    val res = snackbarHostState.showSnackbar(
                                        message = "Removed ${entry.track.title}",
                                        actionLabel = "Undo",
                                        duration = SnackbarDuration.Short
                                    )
                                    if (res == SnackbarResult.ActionPerformed) {
                                        container.playlistRepository.addTrackAt(
                                            playlistId = playlist.id,
                                            trackId = entry.track.id,
                                            position = entry.position,
                                            repeatCount = entry.repeatCount
                                        )
                                    }
                                }
                            },
                            onOpenTrackActions = { track -> actionSheetTrack = track },
                            onDeletePlaylist = {
                                scope.launch {
                                    container.playlistRepository.delete(playlist.id)
                                    container.userPreferences.removePinnedPlaylist(playlist.id)
                                }
                                selectedPlaylist = null
                                subScreen = SubScreen.NONE
                            },
                            onBack = navigateBack
                        )
                    }
                }
                SubScreen.SETTINGS -> {
                    val mb = downloadedBytes / (1024.0 * 1024.0)
                    val syncPrefs = remember {
                        context.getSharedPreferences("sonora_sync_prefs", android.content.Context.MODE_PRIVATE)
                    }
                    var pairedPeer by remember {
                        mutableStateOf(
                            syncPrefs.getString("peer_id", null)?.let { pid ->
                                val rawTok = syncPrefs.getString("device_token", null) ?: return@let null
                                val tok = com.muaraai.sonora.data.sync.SyncTokenCipher.decrypt(rawTok) ?: return@let null
                                val ip = syncPrefs.getString("host_ip", null) ?: return@let null
                                val port = syncPrefs.getInt("host_port", 0)
                                if (port <= 0) return@let null
                                com.muaraai.sonora.data.sync.PairedPeer(
                                    peerId = pid,
                                    deviceToken = tok,
                                    hostName = syncPrefs.getString("host_name", "Sonora Desktop").orEmpty(),
                                    hostSnrId = syncPrefs.getString("host_snr_id", "").orEmpty(),
                                    hostIp = ip,
                                    hostPort = port
                                )
                            }
                        )
                    }
                    var remoteState by remember {
                        mutableStateOf<com.muaraai.sonora.data.sync.RemotePlayerState?>(null)
                    }
                    var syncStatus by remember { mutableStateOf<String?>(null) }
                    SettingsScreen(
                        displayName = prefs.displayName,
                        profileAvatarUri = prefs.profileAvatarUri,
                        userNumberId = prefs.userNumberId,
                        userHashId = prefs.userHashId,
                        timezoneId = prefs.timezoneId,
                        themeMode = prefs.themeMode,
                        appLanguage = prefs.appLanguage,
                        audioQuality = prefs.audioQuality,
                        dataUsageLabel = dataUsageLabel,
                        autoplayEnabled = prefs.autoplayEnabled,
                        appVersion = BuildConfig.VERSION_NAME,
                        medioraVersion = medioraVersion,
                        downloadedSizeLabel = String.format(Locale.US, "%.1f MB", mb),
                        localFolders = prefs.localFolderUris,
                        excludedFolders = prefs.excludedFolderUris,
                        minAudioDurationSec = prefs.minAudioDurationSec,
                        minAudioSizeKb = prefs.minAudioSizeKb,
                        onSaveDisplayName = { name ->
                            scope.launch {
                                container.userPreferences.setDisplayName(name)
                                snackbarHostState.showSnackbar("Profile name saved")
                            }
                        },
                        onPickProfileAvatar = {
                            profileAvatarPickerLauncher.launch("image/*")
                        },
                        onSelectLanguage = { lang ->
                            scope.launch { container.userPreferences.setAppLanguage(lang) }
                        },
                        onSelectAudioQuality = { quality ->
                            scope.launch { container.userPreferences.setAudioQuality(quality) }
                        },
                        onResetDataUsage = {
                            scope.launch {
                                container.userPreferences.resetEstimatedDataBytes()
                                snackbarHostState.showSnackbar("Data usage counter reset")
                            }
                        },
                        onToggleAutoplay = { enabled ->
                            scope.launch { container.userPreferences.setAutoplayEnabled(enabled) }
                        },
                        onExportBackup = { pw ->
                            pendingBackupPassphrase = pw
                            backupExportLauncher.launch("sonora-backup.sonora")
                        },
                        onImportBackup = { pw ->
                            pendingBackupPassphrase = pw
                            backupImportLauncher.launch(arrayOf("*/*"))
                        },
                        onAddLocalFolder = { folderPickerLauncher.launch(null) },
                        onRemoveLocalFolder = { folderUri ->
                            scope.launch {
                                container.userPreferences.removeLocalFolderUri(folderUri)
                                container.trackRepository.syncLocalMediaStore(
                                    prefs.localFolderUris - folderUri,
                                    currentScanFilter
                                )
                            }
                        },
                        onAddExcludedFolder = { excludedFolderPickerLauncher.launch(null) },
                        onRemoveExcludedFolder = { folderUri ->
                            scope.launch {
                                container.userPreferences.removeExcludedFolderUri(folderUri)
                                val updatedFilter = currentScanFilter.copy(
                                    excludedFolderTokens = (prefs.excludedFolderUris - folderUri)
                                        .map { LocalScanFilter.tokenFromTreeUri(it) }
                                        .filter { it.isNotBlank() }
                                        .toSet()
                                )
                                container.trackRepository.syncLocalMediaStore(prefs.localFolderUris, updatedFilter)
                            }
                        },
                        onSelectMinDurationSec = { sec ->
                            scope.launch {
                                container.userPreferences.setMinAudioDurationSec(sec)
                                val updated = currentScanFilter.copy(minDurationSec = sec)
                                container.trackRepository.syncLocalMediaStore(prefs.localFolderUris, updated)
                            }
                        },
                        onSelectMinSizeKb = { kb ->
                            scope.launch {
                                container.userPreferences.setMinAudioSizeKb(kb)
                                val updated = currentScanFilter.copy(minSizeKb = kb)
                                container.trackRepository.syncLocalMediaStore(prefs.localFolderUris, updated)
                            }
                        },
                        onRescanLocalFolders = {
                            scope.launch {
                                val count = container.trackRepository.syncLocalMediaStore(
                                    prefs.localFolderUris,
                                    currentScanFilter
                                )
                                snackbarHostState.showSnackbar("Indexed $count local tracks")
                            }
                        },
                        onCheckForUpdates = {
                            scope.launch {
                                UpdateChecker.checkForUpdate(BuildConfig.VERSION_NAME)
                                    .onSuccess { update ->
                                        if (update != null) {
                                            availableUpdate = update
                                        } else {
                                            snackbarHostState.showSnackbar("You are on the latest version (${BuildConfig.VERSION_NAME})")
                                        }
                                    }
                                    .onFailure { err ->
                                        val msg = err.message?.takeIf { it.isNotBlank() }
                                            ?: "Could not check for updates"
                                        snackbarHostState.showSnackbar(msg)
                                    }
                            }
                        },
                        onSelectTimezone = { tz -> scope.launch { container.userPreferences.setTimezone(tz) } },
                        onSelectTheme = { mode -> scope.launch { container.userPreferences.setThemeMode(mode) } },
                        onClearDownloads = {
                            scope.launch {
                                container.downloadRepository.clearAllDownloads()
                                container.playbackController.notifyDownloadsCleared()
                                downloadedBytes = container.downloadRepository.totalDownloadedBytes()
                                snackbarHostState.showSnackbar("Cleared offline downloads")
                            }
                        },
                        offlineMode = prefs.offlineMode,
                        wifiOnlyDownloads = prefs.wifiOnlyDownloads,
                        eqEnabled = prefs.eqEnabled,
                        eqPresetLabel = prefs.eqPreset.label,
                        onToggleOfflineMode = { enabled ->
                            scope.launch { container.userPreferences.setOfflineMode(enabled) }
                        },
                        onToggleWifiOnlyDownloads = { enabled ->
                            scope.launch { container.userPreferences.setWifiOnlyDownloads(enabled) }
                        },
                        pairedPeer = pairedPeer,
                        remoteState = remoteState,
                        syncStatus = syncStatus,
                        onPairDesktop = { rawUri ->
                            val parsed = com.muaraai.sonora.data.sync.SonoraSyncClient.parsePairUri(rawUri)
                            if (parsed == null) {
                                syncStatus = "Invalid or non-LAN pairing URI"
                            } else {
                                syncStatus = "Pairing..."
                                scope.launch {
                                    com.muaraai.sonora.data.sync.SonoraSyncClient.pair(
                                        uri = parsed,
                                        deviceName = android.os.Build.MODEL ?: "Android",
                                        snrId = prefs.userHashId
                                    ).onSuccess { peer ->
                                        syncPrefs.edit()
                                            .putString("peer_id", peer.peerId)
                                            .putString("device_token", com.muaraai.sonora.data.sync.SyncTokenCipher.encrypt(peer.deviceToken))
                                            .putString("host_name", peer.hostName)
                                            .putString("host_snr_id", peer.hostSnrId)
                                            .putString("host_ip", peer.hostIp)
                                            .putInt("host_port", peer.hostPort)
                                            .apply()
                                        pairedPeer = peer
                                        syncStatus = "Paired with ${peer.hostName}"
                                    }.onFailure { err ->
                                        syncStatus = err.message ?: "Pairing failed"
                                    }
                                }
                            }
                        },
                        onScanQrDesktop = {
                            val options = com.google.mlkit.vision.codescanner.GmsBarcodeScannerOptions.Builder()
                                .setBarcodeFormats(com.google.mlkit.vision.barcode.common.Barcode.FORMAT_QR_CODE)
                                .enableAutoZoom()
                                .build()
                            val scanner = com.google.mlkit.vision.codescanner.GmsBarcodeScanning.getClient(context, options)
                            scanner.startScan()
                                .addOnSuccessListener { barcode ->
                                    val rawUri = barcode.rawValue.orEmpty()
                                    val parsed = com.muaraai.sonora.data.sync.SonoraSyncClient.parsePairUri(rawUri)
                                    if (parsed == null) {
                                        syncStatus = "QR is not a valid Sonora LAN pairing code"
                                    } else {
                                        syncStatus = "Pairing..."
                                        scope.launch {
                                            com.muaraai.sonora.data.sync.SonoraSyncClient.pair(
                                                uri = parsed,
                                                deviceName = android.os.Build.MODEL ?: "Android",
                                                snrId = prefs.userHashId
                                            ).onSuccess { peer ->
                                                syncPrefs.edit()
                                                    .putString("peer_id", peer.peerId)
                                                    .putString("device_token", com.muaraai.sonora.data.sync.SyncTokenCipher.encrypt(peer.deviceToken))
                                                    .putString("host_name", peer.hostName)
                                                    .putString("host_snr_id", peer.hostSnrId)
                                                    .putString("host_ip", peer.hostIp)
                                                    .putInt("host_port", peer.hostPort)
                                                    .apply()
                                                pairedPeer = peer
                                                syncStatus = "Paired with ${peer.hostName}"
                                            }.onFailure { err ->
                                                syncStatus = err.message ?: "Pairing failed"
                                            }
                                        }
                                    }
                                }
                                .addOnFailureListener { err ->
                                    syncStatus = err.message?.takeIf { it.isNotBlank() }
                                        ?: "QR scanner unavailable — use manual pairing link"
                                }
                        },
                        onSendRemoteCmd = { cmd ->
                            val peer = pairedPeer ?: return@SettingsScreen
                            scope.launch {
                                val first = com.muaraai.sonora.data.sync.SonoraSyncClient.sendRemoteCommand(peer, cmd)
                                val result = if (first.isSuccess) {
                                    first
                                } else {
                                    val found = com.muaraai.sonora.data.sync.SonoraSyncClient.discoverDesktopBySnrId(peer.hostSnrId)
                                    if (found != null) {
                                        val updated = peer.copy(hostIp = found.first, hostPort = found.second)
                                        syncPrefs.edit()
                                            .putString("host_ip", updated.hostIp)
                                            .putInt("host_port", updated.hostPort)
                                            .apply()
                                        pairedPeer = updated
                                        com.muaraai.sonora.data.sync.SonoraSyncClient.sendRemoteCommand(updated, cmd)
                                    } else {
                                        first
                                    }
                                }
                                result
                                    .onSuccess { st ->
                                        remoteState = st
                                        syncStatus = null
                                    }
                                    .onFailure { err ->
                                        syncStatus = err.message ?: "Desktop unreachable"
                                    }
                            }
                        },
                        onSyncLibrary = {
                            val peer = pairedPeer ?: return@SettingsScreen
                            syncStatus = "Syncing library..."
                            scope.launch {
                                val first = com.muaraai.sonora.data.sync.SonoraSyncClient.pullSnapshot(peer)
                                val result = if (first.isSuccess) {
                                    first
                                } else {
                                    val found = com.muaraai.sonora.data.sync.SonoraSyncClient.discoverDesktopBySnrId(peer.hostSnrId)
                                    if (found != null) {
                                        val updated = peer.copy(hostIp = found.first, hostPort = found.second)
                                        syncPrefs.edit()
                                            .putString("host_ip", updated.hostIp)
                                            .putInt("host_port", updated.hostPort)
                                            .apply()
                                        pairedPeer = updated
                                        com.muaraai.sonora.data.sync.SonoraSyncClient.pullSnapshot(updated)
                                    } else {
                                        first
                                    }
                                }
                                result
                                    .onSuccess { snap ->
                                        val summary = com.muaraai.sonora.data.sync.persistSyncSnapshot(
                                            container.database,
                                            snap
                                        )
                                        syncStatus = "Synced ${summary.likedCount} liked · ${summary.playlistCount} playlists (${summary.linkedTrackCount} new)"
                                    }
                                    .onFailure { err ->
                                        syncStatus = err.message ?: "Sync failed"
                                    }
                            }
                        },
                        onRevokeDesktop = {
                            syncPrefs.edit().clear().apply()
                            pairedPeer = null
                            remoteState = null
                            syncStatus = "Desktop revoked"
                        },
                        onOpenEqualizer = { showEqualizer = true },
                        onBack = navigateBack
                    )
                }
                SubScreen.ARTIST -> {
                    val artist = selectedArtistName
                    if (artist == null) {
                        subScreen = SubScreen.NONE
                    } else {
                        val ytAvatars by YouTubeClient.artistAvatars.collectAsState()
                        val localMatches = remember(allTracks, recentTracks, popularTracks, artist) {
                            (allTracks + recentTracks + popularTracks)
                                .filter { it.artist.equals(artist, ignoreCase = true) }
                                .distinctBy { it.id }
                        }
                        val combined = remember(localMatches, artistYouTubeTracks, likedIds) {
                            (localMatches + artistYouTubeTracks)
                                .distinctBy { it.id }
                                .map { it.copy(isLiked = it.id in likedIds) }
                        }
                        val avatar = ytAvatars[artist.trim().lowercase()]
                            ?: combined.firstOrNull { !it.artworkUri.isNullOrBlank() }?.artworkUri
                        ArtistDetailScreen(
                            artistName = artist,
                            avatarUri = avatar,
                            tracks = combined,
                            isLoading = isLoadingArtistTracks,
                            currentTrackId = playbackState.currentTrack?.id,
                            onBack = navigateBack,
                            onPlayTrack = container.playbackController::playTrack,
                            onPlayNext = container.playbackController::playNext,
                            onToggleLike = toggleLike,
                            onOpenTrackActions = { track -> actionSheetTrack = track },
                            onPlayAll = { list ->
                                list.firstOrNull()?.let { container.playbackController.playTrack(it, list) }
                            },
                            onShufflePlay = { list ->
                                val shuffled = list.shuffled()
                                shuffled.firstOrNull()?.let { container.playbackController.playTrack(it, shuffled) }
                            }
                        )
                    }
                }
                SubScreen.NONE -> {
                    HorizontalPager(
                        state = pagerState,
                        userScrollEnabled = false,
                        modifier = Modifier.fillMaxSize()
                    ) { page ->
                        when (SonoraTab.entries[page]) {
                            SonoraTab.HOME -> HomeScreen(
                                recentTracks = recentTracks,
                                popularTracks = popularTracks.map { it.copy(isLiked = it.id in likedIds) },
                                isLoadingPopular = isLoadingPopular,
                                downloadsCount = downloadTracks.size,
                                localCount = localTracks.size,
                                currentTrackId = playbackState.currentTrack?.id,
                                onPlayTrack = container.playbackController::playTrack,
                                onPlayNext = container.playbackController::playNext,
                                onDownloadTrack = startDownload,
                                onToggleLike = toggleLike,
                                onOpenTrackActions = { track -> actionSheetTrack = track },
                                onOpenDownloads = {
                                    libraryFilter = LibraryFilter.DOWNLOADS
                                    scope.launch { pagerState.animateScrollToPage(SonoraTab.LIBRARY.ordinal) }
                                },
                                onOpenLocal = {
                                    libraryFilter = LibraryFilter.LOCAL
                                    scope.launch { pagerState.animateScrollToPage(SonoraTab.LIBRARY.ordinal) }
                                },
                                onOpenStats = {
                                    container.playbackController.checkpointSession()
                                    previousSubScreen = SubScreen.NONE
                                    subScreen = SubScreen.STATS
                                },
                                onOpenSettings = {
                                    scope.launch {
                                        if (medioraVersion == "checking...") {
                                            medioraVersion = MedioraBridge.getVersion().getOrElse { err ->
                                                "error: ${err.message ?: err::class.java.simpleName}"
                                            }
                                        }
                                        downloadedBytes = container.downloadRepository.totalDownloadedBytes()
                                    }
                                    previousSubScreen = SubScreen.NONE
                                    subScreen = SubScreen.SETTINGS
                                },
                                onOpenArtist = { artist ->
                                    selectedArtistName = artist
                                    previousSubScreen = SubScreen.NONE
                                    subScreen = SubScreen.ARTIST
                                },
                                onRefreshPopular = if (prefs.offlineMode) {
                                    null
                                } else {
                                    {
                                        scope.launch {
                                            isLoadingPopular = true
                                            val queries = SmartDiscovery.buildQueries(
                                                listeningEvents,
                                                likedTracks,
                                                prefs.searchHistory
                                            )
                                            val discovered = mutableListOf<Track>()
                                            queries.forEach { q ->
                                                container.searchRepository.searchYouTube(q, limit = 8)
                                                    .onSuccess { discovered += it }
                                            }
                                            val fresh = SmartDiscovery.filterSingleTracks(discovered)
                                            if (fresh.isNotEmpty()) popularTracks = fresh.take(12)
                                            isLoadingPopular = false
                                        }
                                    }
                                }
                            )
                            SonoraTab.SEARCH -> SearchScreen(
                                query = searchQuery,
                                localResults = localSearchResults,
                                youtubeResults = youtubeResults.map { it.copy(isLiked = it.id in likedIds) },
                                popularTracks = popularTracks.map { it.copy(isLiked = it.id in likedIds) },
                                searchHistory = prefs.searchHistory,
                                isSearchingYouTube = isSearchingYt,
                                errorMessage = searchError,
                                currentTrackId = playbackState.currentTrack?.id,
                                onQueryChange = {
                                    suppressSuggestions = false
                                    searchQuery = it
                                },
                                onSubmitQuery = { submitted ->
                                    suppressSuggestions = true
                                    searchSuggestions = emptyList()
                                    searchTrigger += 1
                                    scope.launch { container.userPreferences.addSearchHistory(submitted) }
                                },
                                suggestions = searchSuggestions,
                                onSuggestionClick = { suggestion ->
                                    suppressSuggestions = true
                                    searchSuggestions = emptyList()
                                    searchQuery = suggestion
                                    searchTrigger += 1
                                    scope.launch { container.userPreferences.addSearchHistory(suggestion) }
                                },
                                offlineMode = prefs.offlineMode,
                                onClearHistory = {
                                    scope.launch { container.userPreferences.clearSearchHistory() }
                                },
                                onRemoveHistoryItem = { item ->
                                    scope.launch { container.userPreferences.removeSearchHistoryItem(item) }
                                },
                                onRetry = { searchTrigger += 1 },
                                isLoadingPopular = isLoadingPopular,
                                onPlayTrack = container.playbackController::playTrack,
                                onPlayNext = container.playbackController::playNext,
                                onDownloadTrack = startDownload,
                                onToggleLike = toggleLike,
                                onOpenTrackActions = { track -> actionSheetTrack = track }
                            )
                            SonoraTab.LIBRARY -> {
                                val filtered = when (libraryFilter) {
                                    LibraryFilter.ALL -> allTracks
                                    LibraryFilter.LIKED -> likedTracks
                                    LibraryFilter.HISTORY -> historyTracks
                                    LibraryFilter.DOWNLOADS -> downloadTracks
                                    LibraryFilter.LOCAL -> localTracks
                                    LibraryFilter.PLAYLISTS -> emptyList()
                                }
                                LibraryScreen(
                                    tracks = filtered,
                                    playlists = playlists,
                                    pinnedPlaylistIds = prefs.pinnedPlaylistIds,
                                    selectedFilter = libraryFilter,
                                    viewMode = prefs.libraryViewMode,
                                    currentTrackId = playbackState.currentTrack?.id,
                                    hasAudioPermission = hasAudioPermission,
                                    onSelectFilter = { libraryFilter = it },
                                    onToggleViewMode = {
                                        val next = if (prefs.libraryViewMode == LibraryViewMode.LIST) {
                                            LibraryViewMode.GRID
                                        } else {
                                            LibraryViewMode.LIST
                                        }
                                        scope.launch { container.userPreferences.setLibraryViewMode(next) }
                                    },
                                    onRequestAudioPermission = {
                                        val perm = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                            Manifest.permission.READ_MEDIA_AUDIO
                                        } else {
                                            Manifest.permission.READ_EXTERNAL_STORAGE
                                        }
                                        permissionLauncher.launch(perm)
                                    },
                                    onCreatePlaylist = { name ->
                                        scope.launch { container.playlistRepository.create(name) }
                                    },
                                    onOpenImport = { showImportDialog = true },
                                    onOpenPlaylist = { pl ->
                                        selectedPlaylist = pl
                                        previousSubScreen = SubScreen.NONE
                                        subScreen = SubScreen.PLAYLIST
                                    },
                                    onTogglePinPlaylist = { id ->
                                        scope.launch {
                                            val evictedId = container.userPreferences.togglePinnedPlaylist(id)
                                            if (evictedId != null) {
                                                val evictedName = playlists.firstOrNull { it.id == evictedId }?.name
                                                val msg = if (!evictedName.isNullOrBlank()) {
                                                    "Max 4 pinned — unpinned \"$evictedName\""
                                                } else {
                                                    "Max 4 pinned playlists"
                                                }
                                                snackbarHostState.showSnackbar(msg)
                                            }
                                        }
                                    },
                                    onPlayTrack = container.playbackController::playTrack,
                                    onPlayNext = container.playbackController::playNext,
                                    onToggleLike = toggleLike,
                                    onOpenTrackActions = { track -> actionSheetTrack = track },
                                    onBulkAddToPlaylist = { playlistId, items ->
                                        val plName = playlists.firstOrNull { it.id == playlistId }?.name ?: "Playlist"
                                        scope.launch {
                                            items.forEach { t ->
                                                container.trackRepository.upsert(t)
                                                container.playlistRepository.addTrack(playlistId, t.id)
                                            }
                                            snackbarHostState.showSnackbar(strings.addedTracksToPlaylist(items.size, plName))
                                        }
                                    },
                                    onBulkCreatePlaylistAndAdd = { name, items ->
                                        scope.launch {
                                            val newId = container.playlistRepository.create(name)
                                            items.forEach { t ->
                                                container.trackRepository.upsert(t)
                                                container.playlistRepository.addTrack(newId, t.id)
                                            }
                                            snackbarHostState.showSnackbar(strings.addedTracksToPlaylist(items.size, name))
                                        }
                                    },
                                    onBulkLike = { items ->
                                        scope.launch {
                                            val toLike = items.filterNot { it.isLiked }
                                            toLike.forEach { t ->
                                                container.trackRepository.setLiked(t, true)
                                                container.playbackController.notifyTrackLiked(t.id, true)
                                            }
                                            snackbarHostState.showSnackbar(strings.likedTracksCount(toLike.size))
                                        }
                                    },
                                    onBulkDelete = { items, filter ->
                                        scope.launch {
                                            val ids = items.map { it.id }
                                            when (filter) {
                                                LibraryFilter.DOWNLOADS -> {
                                                    ids.forEach {
                                                        container.downloadRepository.deleteDownload(it)
                                                        container.playbackController.notifyDownloadRemoved(it)
                                                    }
                                                }
                                                LibraryFilter.HISTORY -> {
                                                    container.trackRepository.removeFromHistory(ids)
                                                }
                                                LibraryFilter.LIKED -> {
                                                    items.forEach { t ->
                                                        container.trackRepository.setLiked(t, false)
                                                        container.playbackController.notifyTrackLiked(t.id, false)
                                                    }
                                                }
                                                else -> {
                                                    items.forEach {
                                                        container.downloadRepository.cancel(it.id)
                                                        if (it.isDownloaded) {
                                                            container.downloadRepository.deleteDownload(it.id)
                                                            container.playbackController.notifyDownloadRemoved(it.id)
                                                        }
                                                    }
                                                    container.trackRepository.deleteTracksByIds(ids)
                                                }
                                            }
                                            downloadedBytes = container.downloadRepository.totalDownloadedBytes()
                                            snackbarHostState.showSnackbar(strings.removedTracksCount(items.size))
                                        }
                                    },
                                    playlistArtworkFlow = container.playlistRepository::observePreviewArtworks
                                )
                            }
                        }
                    }
                }
            }
            }
        }
    }

    if (showNowPlaying) {
        NowPlayingSheet(
            state = playbackState,
            playlists = playlists,
            onDismiss = { showNowPlaying = false },
            onTogglePlayPause = container.playbackController::togglePlayPause,
            onSkipNext = container.playbackController::skipNext,
            onSkipPrevious = container.playbackController::skipPrevious,
            onSeek = container.playbackController::seekTo,
            onToggleShuffle = container.playbackController::toggleShuffle,
            onCycleRepeat = container.playbackController::cycleRepeatMode,
            onCycleSpeed = container.playbackController::cyclePlaybackSpeed,
            onCycleSleepTimer = container.playbackController::cycleSleepTimer,
            onToggleLike = toggleLike,
            onDownload = startDownload,
            onCancelDownload = cancelDownload,
            onAddToPlaylist = { playlistId, track ->
                scope.launch {
                    container.trackRepository.upsert(track)
                    container.playlistRepository.addTrack(playlistId, track.id)
                    snackbarHostState.showSnackbar("Added to playlist")
                }
            },
            onCreatePlaylistAndAdd = { name, track ->
                scope.launch {
                    container.trackRepository.upsert(track)
                    val newId = container.playlistRepository.create(name)
                    container.playlistRepository.addTrack(newId, track.id)
                    snackbarHostState.showSnackbar("Added to \"$name\"")
                }
            },
            onOpenLyrics = { showLyrics = true },
            onOpenQueue = { showQueue = true },
            onOpenEqualizer = { showEqualizer = true }
        )
    }

    if (showEqualizer) {
        EqualizerSheet(
            settings = EqSettings(
                enabled = prefs.eqEnabled,
                preset = prefs.eqPreset,
                bandsDb = prefs.eqBandsDb
            ),
            onToggleEnabled = { enabled ->
                scope.launch { container.userPreferences.setEqEnabled(enabled) }
            },
            onSelectPreset = { preset ->
                scope.launch { container.userPreferences.setEqPreset(preset, preset.bandsDb) }
            },
            onBandChange = { bandIndex, valueDb ->
                val updated = prefs.eqBandsDb.toMutableList()
                while (updated.size < 5) updated.add(0)
                updated[bandIndex] = valueDb
                scope.launch { container.userPreferences.setEqPreset(EqPreset.CUSTOM, updated) }
            },
            onReset = {
                scope.launch { container.userPreferences.setEqPreset(EqPreset.FLAT, EqPreset.FLAT.bandsDb) }
            },
            onDismiss = { showEqualizer = false }
        )
    }

    if (showLyrics) {
        LyricsSheet(
            trackTitle = playbackState.currentTrack?.title.orEmpty(),
            trackArtist = playbackState.currentTrack?.artist.orEmpty(),
            lyrics = currentLyrics,
            isLoading = isLoadingLyrics,
            errorMessage = lyricsError,
            positionMs = playbackState.positionMs,
            onSeek = container.playbackController::seekTo,
            onShareQuote = { quoteText ->
                val active = playbackState.currentTrack ?: return@LyricsSheet
                scope.launch {
                    val bmp = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                        ShareCardRenderer.renderLyricQuoteBitmap(
                            quoteText = quoteText,
                            trackTitle = active.title,
                            trackArtist = active.artist,
                            displayName = prefs.displayName,
                            context = context
                        )
                    }
                    ShareCardRenderer.shareBitmap(context, bmp, ShareCardFormat.PORTRAIT)
                        .onFailure { snackbarHostState.showSnackbar("Could not share quote card") }
                }
            },
            onDismiss = { showLyrics = false }
        )
    }

    if (showQueue) {
        QueueSheet(
            queue = playbackState.queue,
            currentIndex = playbackState.currentIndex,
            onSkipToIndex = container.playbackController::skipToQueueIndex,
            onMove = container.playbackController::moveQueueItem,
            onRemove = { idx ->
                val removed = container.playbackController.removeFromQueue(idx)
                if (removed != null) {
                    scope.launch {
                        val res = snackbarHostState.showSnackbar(
                            message = "Removed ${removed.title}",
                            actionLabel = "Undo",
                            duration = SnackbarDuration.Short
                        )
                        if (res == SnackbarResult.ActionPerformed) {
                            container.playbackController.undoLastRemove()
                        }
                    }
                }
            },
            onClear = container.playbackController::clearQueue,
            onDismiss = { showQueue = false }
        )
    }

    val sheetTrack = actionSheetTrack
    if (sheetTrack != null) {
        val syncedSheetTrack = sheetTrack.copy(isLiked = sheetTrack.id in likedIds)
        TrackActionSheet(
            track = syncedSheetTrack,
            playlists = playlists,
            onToggleLike = toggleLike,
            onPlayNext = { t ->
                container.playbackController.playNext(t)
                scope.launch { snackbarHostState.showSnackbar("Playing next: ${t.title}") }
            },
            onAddToQueue = { t ->
                container.playbackController.addToQueue(t)
                scope.launch { snackbarHostState.showSnackbar("Added to queue: ${t.title}") }
            },
            onAddToPlaylist = { playlistId, t ->
                scope.launch {
                    container.trackRepository.upsert(t)
                    container.playlistRepository.addTrack(playlistId, t.id)
                    snackbarHostState.showSnackbar("Added to playlist")
                }
            },
            onCreatePlaylistAndAdd = { name, t ->
                scope.launch {
                    container.trackRepository.upsert(t)
                    val newId = container.playlistRepository.create(name)
                    container.playlistRepository.addTrack(newId, t.id)
                    snackbarHostState.showSnackbar("Added to \"$name\"")
                }
            },
            onDownload = startDownload,
            onCancelDownload = cancelDownload,
            onRemoveDownload = { t ->
                scope.launch {
                    container.downloadRepository.deleteDownload(t.id)
                    container.playbackController.notifyDownloadRemoved(t.id)
                    downloadedBytes = container.downloadRepository.totalDownloadedBytes()
                    snackbarHostState.showSnackbar("Removed offline download")
                }
            },
            onViewArtist = { artist ->
                selectedArtistName = artist
                previousSubScreen = SubScreen.NONE
                subScreen = SubScreen.ARTIST
            },
            onShareLink = { t ->
                val vid = t.id.removePrefix("yt:")
                val isValidVid = Regex("^[A-Za-z0-9_-]{11}$").matches(vid)
                val shareText = if (t.source == com.muaraai.sonora.data.db.TrackSource.YOUTUBE && isValidVid) {
                    "${t.title} — ${t.artist}\nhttps://www.youtube.com/watch?v=$vid"
                } else {
                    "${t.title} — ${t.artist}"
                }
                val intent = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(android.content.Intent.EXTRA_TEXT, shareText)
                    addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                runCatching {
                    context.startActivity(android.content.Intent.createChooser(intent, "Share track").apply {
                        addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                    })
                }
            },
            onEditMetadata = { t, title, artist, album ->
                scope.launch {
                    val updated = container.trackRepository.updateTrackMetadata(
                        track = t,
                        title = title,
                        artist = artist,
                        album = album,
                        artworkUri = t.artworkUri
                    )
                    container.playbackController.notifyTrackUpdated(updated)
                    snackbarHostState.showSnackbar("Track info saved")
                }
            },
            onPickCustomCover = { t ->
                pendingCoverEditTrack = t
                trackCoverPickerLauncher.launch("image/*")
            },
            onDeleteFromLibrary = if (allTracks.any { it.id == syncedSheetTrack.id }) {
                { t ->
                    scope.launch {
                        container.downloadRepository.cancel(t.id)
                        if (t.isDownloaded) {
                            container.downloadRepository.deleteDownload(t.id)
                            container.playbackController.notifyDownloadRemoved(t.id)
                        }
                        container.trackRepository.deleteTracksByIds(listOf(t.id))
                        downloadedBytes = container.downloadRepository.totalDownloadedBytes()
                        snackbarHostState.showSnackbar(strings.removedTracksCount(1))
                    }
                }
            } else {
                null
            },
            onDismiss = { actionSheetTrack = null }
        )
    }

    val pendingUpdate = availableUpdate
    if (showWhatsNewDialog && pendingUpdate == null) {
        SonoraDialog(
            title = strings.whatsNewTitle(BuildConfig.VERSION_NAME),
            onDismissRequest = {
                showWhatsNewDialog = false
                scope.launch { container.userPreferences.setLastSeenVersionCode(BuildConfig.VERSION_CODE) }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showWhatsNewDialog = false
                        scope.launch { container.userPreferences.setLastSeenVersionCode(BuildConfig.VERSION_CODE) }
                    }
                ) {
                    Text(strings.gotIt, color = palette.accent)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        val url = if (prefs.appLanguage == com.muaraai.sonora.ui.theme.AppLanguage.ID) {
                            "https://github.com/MuaraAI/Sonora/blob/main/CHANGELOG_ID.md"
                        } else {
                            "https://github.com/MuaraAI/Sonora/blob/main/CHANGELOG.md"
                        }
                        runCatching {
                            val intent = android.content.Intent(
                                android.content.Intent.ACTION_VIEW,
                                android.net.Uri.parse(url)
                            ).apply {
                                addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                            }
                            context.startActivity(intent)
                        }
                        showWhatsNewDialog = false
                        scope.launch { container.userPreferences.setLastSeenVersionCode(BuildConfig.VERSION_CODE) }
                    }
                ) {
                    Text("Changelog", color = palette.muted)
                }
            }
        ) {
            Text(
                text = strings.whatsNewNotes,
                color = palette.muted
            )
        }
    }

    if (pendingUpdate != null) {
        SonoraDialog(
            title = strings.updateAvailable(pendingUpdate.versionTag),
            onDismissRequest = { if (!isDownloadingUpdate) availableUpdate = null },
            confirmButton = {
                TextButton(
                    enabled = !isDownloadingUpdate,
                    onClick = {
                        isDownloadingUpdate = true
                        scope.launch {
                            UpdateChecker.downloadAndLaunchInstaller(context, pendingUpdate)
                                .onFailure { err ->
                                    val msg = err.message?.takeIf { it.isNotBlank() }
                                        ?: "Update download failed"
                                    snackbarHostState.showSnackbar(msg)
                                }
                            isDownloadingUpdate = false
                            availableUpdate = null
                        }
                    }
                ) {
                    Text(
                        text = if (isDownloadingUpdate) strings.downloading + "..." else strings.update,
                        color = palette.accent
                    )
                }
            },
            dismissButton = {
                TextButton(
                    enabled = !isDownloadingUpdate,
                    onClick = {
                        scope.launch { container.userPreferences.dismissUpdateTag(pendingUpdate.versionTag) }
                        availableUpdate = null
                    }
                ) {
                    Text(strings.later, color = palette.muted)
                }
            }
        ) {
            if (isDownloadingUpdate) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Downloading update APK from GitHub Releases...",
                        color = palette.muted
                    )
                    LinearProgressIndicator(
                        color = palette.accent,
                        trackColor = palette.surfaceAlt,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            } else {
                Text(
                    text = pendingUpdate.releaseNotes.take(400),
                    color = palette.muted
                )
            }
        }
    }

    if (showImportDialog) {
        SonoraDialog(
            title = "Import playlist",
            onDismissRequest = {
                if (!isImporting) {
                    showImportDialog = false
                }
            },
            confirmButton = {
                TextButton(
                    enabled = !isImporting && importUrlInput.isNotBlank(),
                    onClick = {
                        val pid = PlaylistImporter.extractPlaylistId(importUrlInput)
                        if (pid == null) {
                            scope.launch {
                                snackbarHostState.showSnackbar("Paste a valid YouTube / YT Music playlist URL")
                            }
                            return@TextButton
                        }
                        scope.launch {
                            isImporting = true
                            val res = PlaylistImporter.fetchYouTubePlaylist(pid)
                            res.onSuccess { pl ->
                                val summary = PlaylistImporter.applyImport(container.database, listOf(pl))
                                snackbarHostState.showSnackbar(
                                    "Imported ${summary.tracksAdded} tracks into \"${pl.name}\""
                                )
                                importUrlInput = ""
                                showImportDialog = false
                            }.onFailure { err ->
                                snackbarHostState.showSnackbar(err.message ?: "Import failed")
                            }
                            isImporting = false
                        }
                    }
                ) {
                    Text(
                        text = if (isImporting) "Importing..." else "Import",
                        color = if (!isImporting && importUrlInput.isNotBlank()) palette.accent else palette.muted
                    )
                }
            },
            dismissButton = {
                TextButton(
                    enabled = !isImporting,
                    onClick = { showImportDialog = false }
                ) {
                    Text(strings.cancel, color = palette.muted)
                }
            }
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = "Supports public YouTube Music playlist URLs, Metrolist/InnerTune backups (.backup/.zip/.db), Spotify CSV, and M3U — no login required.",
                    color = palette.muted
                )
                SonoraTextField(
                    value = importUrlInput,
                    onValueChange = { importUrlInput = it },
                    placeholder = "https://music.youtube.com/playlist?list=..."
                )
                TextButton(
                    enabled = !isImporting,
                    onClick = { importFileLauncher.launch(arrayOf("*/*")) }
                ) {
                    Text(
                        text = "Choose file (.backup / .zip / .db / .csv / .m3u)",
                        color = if (!isImporting) palette.accent else palette.muted
                    )
                }
            }
        }
    }
    }
}
