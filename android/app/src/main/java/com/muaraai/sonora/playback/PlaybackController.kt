package com.muaraai.sonora.playback

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import com.muaraai.sonora.data.db.TrackSource
import com.muaraai.sonora.data.local.DownloadFileHelper
import com.muaraai.sonora.data.native.MedioraBridge
import com.muaraai.sonora.data.prefs.AudioQuality
import com.muaraai.sonora.data.remote.YouTubeClient
import com.muaraai.sonora.domain.model.Track
import com.muaraai.sonora.domain.repository.TrackRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File

data class PlaybackUiState(
    val currentTrack: Track? = null,
    val queue: List<Track> = emptyList(),
    val currentIndex: Int = -1,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val positionMs: Long = 0L,
    val bufferedPositionMs: Long = 0L,
    val durationMs: Long = 0L,
    val shuffleEnabled: Boolean = false,
    val repeatMode: RepeatMode = RepeatMode.OFF,
    val playbackSpeed: Float = 1.0f,
    val sleepTimerMinutes: Int? = null,
    val sleepTimerRemainingSec: Int? = null,
    val sleepAtEndOfTrack: Boolean = false,
    val autoplayEnabled: Boolean = true,
    val currentRepeatIteration: Int = 1,
    val currentRepeatTarget: Int = 1,
    val errorMessage: String? = null
)

class PlaybackController(
    private val context: Context,
    private val trackRepository: TrackRepository
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val queueManager = QueueManager()
    private val sessionTracker = ListeningSessionTracker()
    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var mediaController: MediaController? = null
    private var progressJob: Job? = null
    private var sleepTimerJob: Job? = null
    private var resolveJob: Job? = null
    private var lastRemovedTrack: Triple<Int, Track, Int>? = null
    private var retriedExpiryForTrackId: String? = null
    private var fallbackToStreamForTrackId: String? = null
    private var triedHlsForCurrentTrack: Boolean = false
    private val failedClientsForCurrentTrack = mutableSetOf<String>()
    private var recoveryRefreshCount: Int = 0
    private var consecutiveAutoSkips: Int = 0
    private var healthyProgressMs: Long = 0L
    private var networkRetryCount: Int = 0
    private var playWhenResolved: Boolean = true
    private var isResolving: Boolean = false
    private var resolveGen: Long = 0L
    private var lastWatchdogPosMs: Long = -1L
    private var stallSinceMs: Long = 0L
    private var bufferingSinceMs: Long = 0L
    private var isFetchingAutoplay = false
    private var queueGeneration = 0L
    private var isPlaylistQueue = false
    private var preferredQuality: AudioQuality = AudioQuality.MEDIUM
    @Volatile
    private var offlineMode: Boolean = false
    private var onEstimatedDataBytes: ((Long) -> Unit)? = null
    private var prefetchedForTrackId: String? = null
    private val prefetchedAudio = object : LinkedHashMap<String, Pair<Long, com.muaraai.sonora.data.native.ExtractedAudio>>(4, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Pair<Long, com.muaraai.sonora.data.native.ExtractedAudio>>?): Boolean = size > 4
    }
    private val downloadsDir: File
        get() = File(context.filesDir, "downloads")

    private val _state = MutableStateFlow(PlaybackUiState())
    val state: StateFlow<PlaybackUiState> = _state.asStateFlow()

    init {
        val token = SessionToken(context, ComponentName(context, SonoraPlaybackService::class.java))
        val future = MediaController.Builder(context, token).buildAsync()
        controllerFuture = future
        future.addListener({
            runCatching { future.get() }.onSuccess { controller ->
                mediaController = controller
                controller.addListener(playerListener)
                val speed = _state.value.playbackSpeed
                if (speed != 1.0f) {
                    controller.setPlaybackSpeed(speed)
                }
                startProgressTicker()
            }.onFailure {
                _state.update { it.copy(errorMessage = "Could not connect to playback service") }
            }
        }, ContextCompat.getMainExecutor(context))
    }

    private val playerListener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            sessionTracker.onIsPlayingChanged(isPlaying)
            if (!isPlaying) {
                checkpointSession()
            }
            _state.update { it.copy(isPlaying = isPlaying, isBuffering = false) }
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            _state.update {
                it.copy(
                    isBuffering = playbackState == Player.STATE_BUFFERING,
                    durationMs = mediaController?.duration?.coerceAtLeast(0L) ?: it.durationMs
                )
            }
            if (playbackState == Player.STATE_ENDED) {
                if (_state.value.sleepAtEndOfTrack) {
                    flushSession()
                    _state.update {
                        it.copy(
                            isPlaying = false,
                            positionMs = 0L,
                            sleepAtEndOfTrack = false
                        )
                    }
                    return
                }
                val prevCurrent = queueManager.currentTrack
                val next = queueManager.next(autoAdvance = true)
                if (next == null) {
                    val current = queueManager.currentTrack
                    val shouldAutoplay = _state.value.autoplayEnabled &&
                        !offlineMode &&
                        !isPlaylistQueue &&
                        current != null &&
                        current.source == TrackSource.YOUTUBE &&
                        !isFetchingAutoplay
                    if (shouldAutoplay && current != null) {
                        val gen = queueGeneration
                        resolveJob?.cancel()
                        resolveJob = scope.launch { fetchAndPlayAutoplay(current, gen) }
                    } else {
                        flushSession()
                        _state.update { it.copy(isPlaying = false, positionMs = 0L) }
                    }
                } else if (prevCurrent != null &&
                    next.id == prevCurrent.id &&
                    mediaController?.currentMediaItem?.mediaId == next.id
                ) {
                    // Instant replay for RepeatMode.ONE or per-track repeat (e.g. 2/5).
                    flushSession()
                    syncQueueState()
                    sessionTracker.onTrackStarted(next, isPlaying = true)
                    mediaController?.seekTo(0L)
                    mediaController?.play()
                } else {
                    resetRecoveryCounters()
                    playWhenResolved = true
                    syncQueueState()
                    launchResolve(next)
                }
            }
        }

        override fun onPlayerError(error: PlaybackException) {
            val current = queueManager.currentTrack
            val isExpiredUrl = error.errorCode == PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS
            val isNetworkDrop = error.errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED ||
                error.errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT

            if (current != null &&
                current.source == TrackSource.YOUTUBE &&
                current.isDownloaded &&
                fallbackToStreamForTrackId != current.id
            ) {
                val resumePos = mediaController?.currentPosition?.coerceAtLeast(0L) ?: _state.value.positionMs
                fallbackToStreamForTrackId = current.id
                launchResolve(current, resumePositionMs = resumePos)
                return
            }

            if (current != null &&
                current.source == TrackSource.YOUTUBE &&
                !current.isDownloaded &&
                isExpiredUrl &&
                !triedHlsForCurrentTrack
            ) {
                val hlsFallback = YouTubeClient.getHlsFallback(current.id.removePrefix("yt:"))
                if (hlsFallback != null && MedioraBridge.isAllowedStreamUrl(hlsFallback.first)) {
                    triedHlsForCurrentTrack = true
                    val resumePos = mediaController?.currentPosition?.coerceAtLeast(0L) ?: _state.value.positionMs
                    val hlsHeaders = MedioraBridge.sanitizeHeaders(mapOf("User-Agent" to hlsFallback.second))
                    StreamHeaderStore.put(hlsFallback.first, hlsHeaders)
                    StreamHeaderStore.setActiveStreamHeaders(hlsHeaders)
                    val safeArtworkUri = mediaController?.currentMediaItem?.mediaMetadata?.artworkUri
                    val metadata = MediaMetadata.Builder()
                        .setTitle(current.title)
                        .setArtist(current.artist)
                        .setAlbumTitle(current.album)
                        .setArtworkUri(safeArtworkUri)
                        .build()
                    val hlsItem = MediaItem.Builder()
                        .setMediaId(current.id)
                        .setUri(Uri.parse(hlsFallback.first))
                        .setMimeType(MimeTypes.APPLICATION_M3U8)
                        .setMediaMetadata(metadata)
                        .build()
                    mediaController?.apply {
                        setMediaItem(hlsItem, resumePos)
                        prepare()
                        if (playWhenResolved) {
                            play()
                        } else {
                            pause()
                        }
                    }
                    return
                }
            }

            if (current != null &&
                current.source == TrackSource.YOUTUBE &&
                !current.isDownloaded &&
                isExpiredUrl &&
                recoveryRefreshCount < MAX_RECOVERY_REFRESHES
            ) {
                recoveryRefreshCount += 1
                retriedExpiryForTrackId = current.id
                YouTubeClient.reportStreamUrlFailed(current.id.removePrefix("yt:"))
                    ?.let { failedClientsForCurrentTrack.add(it) }
                val resumePos = mediaController?.currentPosition?.coerceAtLeast(0L) ?: 0L
                launchResolve(current, resumePositionMs = resumePos)
                return
            }
            if (current != null && isNetworkDrop && networkRetryCount < 2) {
                networkRetryCount += 1
                val delayMs = 1200L * networkRetryCount
                val resumePos = mediaController?.currentPosition?.coerceAtLeast(0L) ?: 0L
                resolveJob?.cancel()
                resolveJob = scope.launch {
                    delay(delayMs)
                    if (queueManager.currentTrack?.id != current.id) return@launch
                    resolveAndPlay(current, resumePositionMs = resumePos)
                }
                return
            }

            if (current != null && consecutiveAutoSkips < MAX_CONSECUTIVE_AUTO_SKIPS) {
                val next = queueManager.next(autoAdvance = true)
                if (next != null && next.id != current.id) {
                    consecutiveAutoSkips += 1
                    resetRecoveryCounters()
                    playWhenResolved = true
                    syncQueueState()
                    launchResolve(next)
                    return
                }
            }

            _state.update {
                it.copy(
                    isPlaying = false,
                    isBuffering = false,
                    errorMessage = "Playback failed. Please try again."
                )
            }
        }
    }

    fun setAutoplayEnabled(enabled: Boolean) {
        _state.update { it.copy(autoplayEnabled = enabled) }
    }

    fun setAudioQuality(quality: AudioQuality) {
        preferredQuality = quality
    }

    fun setOfflineMode(enabled: Boolean) {
        offlineMode = enabled
    }

    fun setDataUsageListener(listener: (Long) -> Unit) {
        onEstimatedDataBytes = listener
    }

    fun notifyTrackLiked(trackId: String, liked: Boolean) {
        val likedAt = if (liked) System.currentTimeMillis() else null
        _state.update { cur ->
            val updatedCurrent = if (cur.currentTrack?.id == trackId) {
                cur.currentTrack.copy(isLiked = liked, likedAt = likedAt)
            } else {
                cur.currentTrack
            }
            val updatedQueue = cur.queue.map { t ->
                if (t.id == trackId) t.copy(isLiked = liked, likedAt = likedAt) else t
            }
            cur.copy(currentTrack = updatedCurrent, queue = updatedQueue)
        }
    }

    fun notifyTrackUpdated(updated: Track) {
        _state.update { cur ->
            val updatedCurrent = if (cur.currentTrack?.id == updated.id) updated else cur.currentTrack
            val updatedQueue = cur.queue.map { t -> if (t.id == updated.id) updated else t }
            cur.copy(currentTrack = updatedCurrent, queue = updatedQueue)
        }
    }

    fun notifyDownloadsCleared() {
        fallbackToStreamForTrackId = null
        _state.update { cur ->
            val updatedCurrent = cur.currentTrack?.copy(downloadedPath = null, mimeType = null)
            val updatedQueue = cur.queue.map { t -> t.copy(downloadedPath = null, mimeType = null) }
            cur.copy(currentTrack = updatedCurrent, queue = updatedQueue)
        }
    }

    fun notifyDownloadRemoved(trackId: String) {
        if (fallbackToStreamForTrackId == trackId) fallbackToStreamForTrackId = null
        _state.update { cur ->
            val updatedCurrent = if (cur.currentTrack?.id == trackId) {
                cur.currentTrack.copy(downloadedPath = null, mimeType = null)
            } else {
                cur.currentTrack
            }
            val updatedQueue = cur.queue.map { t ->
                if (t.id == trackId) t.copy(downloadedPath = null, mimeType = null) else t
            }
            cur.copy(currentTrack = updatedCurrent, queue = updatedQueue)
        }
    }

    fun playTrack(
        track: Track,
        queue: List<Track> = listOf(track),
        lockToQueue: Boolean = false,
        startIndex: Int? = null,
        repeatCounts: List<Int> = emptyList()
    ) {
        val resolvedIndex = if (startIndex != null && startIndex in queue.indices) {
            startIndex
        } else {
            queue.indexOfFirst { it.id == track.id }.coerceAtLeast(0)
        }
        queueGeneration++
        isPlaylistQueue = lockToQueue
        lastRemovedTrack = null
        queueManager.setQueue(queue, resolvedIndex, repeatCounts)
        resetRecoveryCounters()
        playWhenResolved = true
        syncQueueState()
        launchResolve(track)
    }

    fun setTrackRepeatCount(index: Int, count: Int) {
        queueManager.setTrackRepeatCount(index, count)
        syncQueueState()
    }

    fun skipToQueueIndex(index: Int) {
        val track = queueManager.skipToIndex(index) ?: return
        queueGeneration++
        lastRemovedTrack = null
        resetRecoveryCounters()
        playWhenResolved = true
        syncQueueState()
        launchResolve(track)
    }

    fun playNext(track: Track) {
        lastRemovedTrack = null
        queueManager.playNext(track)
        syncQueueState()
    }

    fun addToQueue(track: Track) {
        lastRemovedTrack = null
        queueManager.addToEnd(track)
        syncQueueState()
    }

    fun removeFromQueue(index: Int): Track? {
        val removed = queueManager.items.getOrNull(index) ?: return null
        val prevCurrentIdx = queueManager.currentIndex
        val removedRepeat = queueManager.targetRepeatAt(index)
        val removingCurrent = index == prevCurrentIdx
        lastRemovedTrack = Triple(index, removed, removedRepeat)
        queueManager.removeAt(index)
        syncQueueState()
        if (removingCurrent) {
            queueGeneration++
            resolveJob?.cancel()
            mediaController?.stop()
            mediaController?.clearMediaItems()
            val replacement = queueManager.currentTrack
            if (replacement == null) {
                flushSession()
                _state.update {
                    it.copy(
                        isPlaying = false,
                        isBuffering = false,
                        positionMs = 0L,
                        bufferedPositionMs = 0L,
                        durationMs = 0L
                    )
                }
            } else {
                resetRecoveryCounters()
                playWhenResolved = true
                launchResolve(replacement)
            }
        }
        return removed
    }

    fun undoLastRemove(): Boolean {
        val (index, track, repeatCount) = lastRemovedTrack ?: return false
        lastRemovedTrack = null
        queueManager.insertAt(index, track, repeatCount)
        syncQueueState()
        return true
    }

    fun cyclePlaybackSpeed() {
        val speeds = listOf(0.75f, 1.0f, 1.25f, 1.5f, 2.0f)
        val cur = _state.value.playbackSpeed
        val idx = speeds.indexOfFirst { it == cur }.let { if (it == -1) 1 else (it + 1) % speeds.size }
        val next = speeds[idx]
        mediaController?.setPlaybackSpeed(next)
        _state.update { it.copy(playbackSpeed = next) }
    }

    fun cycleSleepTimer() {
        // Cycles: Off -> 15m -> 30m -> 60m -> End of song -> Off
        sleepTimerJob?.cancel()
        val cur = _state.value
        when {
            cur.sleepTimerMinutes == null && !cur.sleepAtEndOfTrack -> startTimedSleep(15)
            cur.sleepTimerMinutes == 15 -> startTimedSleep(30)
            cur.sleepTimerMinutes == 30 -> startTimedSleep(60)
            cur.sleepTimerMinutes == 60 -> _state.update {
                it.copy(
                    sleepTimerMinutes = null,
                    sleepTimerRemainingSec = null,
                    sleepAtEndOfTrack = true
                )
            }
            else -> _state.update {
                it.copy(
                    sleepTimerMinutes = null,
                    sleepTimerRemainingSec = null,
                    sleepAtEndOfTrack = false
                )
            }
        }
    }

    private fun startTimedSleep(minutes: Int) {
        var remainingSec = minutes * 60
        _state.update {
            it.copy(
                sleepTimerMinutes = minutes,
                sleepTimerRemainingSec = remainingSec,
                sleepAtEndOfTrack = false
            )
        }
        sleepTimerJob = scope.launch {
            while (remainingSec > 0) {
                delay(1000L)
                remainingSec -= 1
                _state.update { it.copy(sleepTimerRemainingSec = remainingSec) }
            }
            mediaController?.pause()
            checkpointSession()
            _state.update {
                it.copy(
                    sleepTimerMinutes = null,
                    sleepTimerRemainingSec = null,
                    sleepAtEndOfTrack = false
                )
            }
        }
    }

    fun moveQueueItem(fromIndex: Int, toIndex: Int) {
        lastRemovedTrack = null
        queueManager.move(fromIndex, toIndex)
        syncQueueState()
    }

    fun clearQueue() {
        flushSession()
        queueGeneration++
        isPlaylistQueue = false
        lastRemovedTrack = null
        mediaController?.stop()
        queueManager.clear()
        syncQueueState()
    }

    fun togglePlayPause() {
        val current = queueManager.currentTrack
        if (isResolving) {
            playWhenResolved = !playWhenResolved
            _state.update { it.copy(isPlaying = playWhenResolved) }
            return
        }
        val controller = mediaController ?: return
        if (current != null && controller.currentMediaItem?.mediaId != current.id) {
            playWhenResolved = true
            launchResolve(current)
            return
        }
        if (controller.isPlaying) {
            controller.pause()
        } else {
            if (controller.playbackState == Player.STATE_ENDED) {
                current?.let {
                    sessionTracker.onTrackStarted(it, isPlaying = false)
                }
                controller.seekTo(0L)
            }
            controller.play()
        }
    }

    fun seekTo(positionMs: Long) {
        mediaController?.seekTo(positionMs.coerceAtLeast(0L))
        _state.update { it.copy(positionMs = positionMs.coerceAtLeast(0L)) }
    }

    fun skipNext() {
        val next = queueManager.next() ?: return
        queueGeneration++
        resetRecoveryCounters()
        playWhenResolved = true
        syncQueueState()
        launchResolve(next)
    }

    fun skipPrevious() {
        val controller = mediaController
        val wasResolving = isResolving || resolveJob?.isActive == true
        if (!wasResolving && controller != null && controller.currentPosition > 3500L) {
            seekTo(0L)
            return
        }
        val prev = queueManager.previous()
        if (prev == null) {
            if (!wasResolving) seekTo(0L)
            return
        }
        queueGeneration++
        resetRecoveryCounters()
        playWhenResolved = true
        syncQueueState()
        launchResolve(prev)
    }

    fun toggleShuffle() {
        queueManager.toggleShuffle()
        _state.update { it.copy(shuffleEnabled = queueManager.shuffleEnabled) }
    }

    fun cycleRepeatMode() {
        queueManager.cycleRepeatMode()
        _state.update { it.copy(repeatMode = queueManager.repeatMode) }
    }

    fun clearError() {
        _state.update { it.copy(errorMessage = null) }
    }

    fun checkpointSession() {
        val completed = sessionTracker.checkpoint() ?: return
        val savedPositionMs = _state.value.positionMs
        scope.launch(Dispatchers.IO) {
            trackRepository.recordListeningEvent(
                track = completed.track,
                startedAtEpochMs = completed.startedAtEpochMs,
                listenedMs = completed.listenedMs
            )
            trackRepository.saveHistory(completed.track.id, savedPositionMs)
            if (completed.track.source == TrackSource.YOUTUBE && !completed.track.isDownloaded) {
                val estBytes = (completed.listenedMs * preferredQuality.targetKbps.toLong()) / 8L
                if (estBytes > 0L) onEstimatedDataBytes?.invoke(estBytes)
            }
        }
    }

    fun release() {
        flushSession(detached = true)
        resolveJob?.cancel()
        sleepTimerJob?.cancel()
        progressJob?.cancel()
        mediaController?.removeListener(playerListener)
        controllerFuture?.let { MediaController.releaseFuture(it) }
        controllerFuture = null
        mediaController = null
        scope.cancel()
    }

    private fun resetRecoveryCounters() {
        retriedExpiryForTrackId = null
        fallbackToStreamForTrackId = null
        triedHlsForCurrentTrack = false
        failedClientsForCurrentTrack.clear()
        recoveryRefreshCount = 0
        networkRetryCount = 0
        healthyProgressMs = 0L
        lastWatchdogPosMs = -1L
        stallSinceMs = 0L
    }

    private fun launchResolve(track: Track, resumePositionMs: Long = 0L) {
        resolveJob?.cancel()
        resolveJob = scope.launch { resolveAndPlay(track, resumePositionMs) }
    }

    private suspend fun fetchAndPlayAutoplay(seed: Track, expectedGeneration: Long) {
        isFetchingAutoplay = true
        try {
            val existingIds = queueManager.items.mapTo(mutableSetOf()) { it.id }
            val seedVideoId = seed.id.removePrefix("yt:")
            val related = YouTubeClient.fetchRelatedTracks(seedVideoId, limit = 10)
                .getOrNull()
                .orEmpty()
                .filter { "yt:${it.id}" !in existingIds }
            val rawItems = if (related.isNotEmpty()) {
                related
            } else {
                val query = "${seed.artist} ${seed.title} mix".trim()
                YouTubeClient.search(query, limit = 8).getOrNull().orEmpty()
                    .filter { "yt:${it.id}" !in existingIds }
            }
            val fetched = rawItems
                .map { item ->
                    Track(
                        id = "yt:${item.id}",
                        source = TrackSource.YOUTUBE,
                        title = item.title,
                        artist = item.author.ifBlank { "YouTube" },
                        durationMs = item.durationSec * 1000L,
                        artworkUri = item.thumbnailUrl
                    )
                }

            if (queueGeneration != expectedGeneration) return

            if (fetched.isEmpty()) {
                flushSession()
                _state.update { it.copy(isPlaying = false, positionMs = 0L) }
                return
            }
            fetched.forEach { queueManager.addToEnd(it) }
            val next = queueManager.next()
            if (next != null) {
                retriedExpiryForTrackId = null
                syncQueueState()
                resolveAndPlay(next)
            } else {
                syncQueueState()
            }
        } finally {
            isFetchingAutoplay = false
        }
    }

    private suspend fun resolveAndPlay(track: Track, resumePositionMs: Long = 0L) {
        val myGen = ++resolveGen
        isResolving = true
        try {
        flushSession()
        val hydrated = runCatching { trackRepository.mergePreservingLocalState(track) }.getOrDefault(track)
        _state.update {
            it.copy(
                currentTrack = hydrated,
                isBuffering = true,
                errorMessage = null,
                positionMs = resumePositionMs.coerceAtLeast(0L),
                bufferedPositionMs = resumePositionMs.coerceAtLeast(0L),
                durationMs = hydrated.durationMs.coerceAtLeast(0L)
            )
        }
        trackRepository.upsert(hydrated)

        val offlineFile = hydrated.downloadedPath?.takeIf { it.isNotBlank() }?.let { File(it) }
        val skipOfflineFile = fallbackToStreamForTrackId == hydrated.id
        val uri: Uri = when {
            !skipOfflineFile &&
                offlineFile != null &&
                DownloadFileHelper.isInsideDirectory(offlineFile, downloadsDir) &&
                offlineFile.exists() -> {
                Uri.fromFile(offlineFile)
            }
            hydrated.source == TrackSource.LOCAL && !hydrated.localUri.isNullOrBlank() -> {
                Uri.parse(hydrated.localUri)
            }
            offlineMode -> {
                _state.update {
                    it.copy(
                        isPlaying = false,
                        isBuffering = false,
                        errorMessage = "Offline mode is on. Download this track to play offline."
                    )
                }
                return
            }
            else -> {
                val videoId = hydrated.id.removePrefix("yt:")
                val prefetchKey = "$videoId|${preferredQuality.name}"
                val nowMs = System.currentTimeMillis()
                val cached = if (failedClientsForCurrentTrack.isNotEmpty()) {
                    null
                } else {
                    synchronized(prefetchedAudio) { prefetchedAudio.remove(prefetchKey) }
                        ?.takeIf { (savedAt, audio) ->
                            val urlExpiry = YouTubeClient.parseStreamExpiryMs(audio.streamUrl)
                            if (urlExpiry != null) {
                                nowMs + 60_000L < urlExpiry
                            } else {
                                nowMs - savedAt < PREFETCH_TTL_MS
                            }
                        }
                        ?.second
                }
                val extracted = if (cached != null) {
                    cached
                } else {
                    val result = YouTubeClient.extractAudio(
                        videoIdOrUrl = videoId,
                        quality = preferredQuality,
                        excludeClients = failedClientsForCurrentTrack.toSet()
                    )
                    val got = result.getOrNull()
                    if (got == null) {
                        val friendly = YouTubeClient.friendlyPlaybackError(result.exceptionOrNull()?.message)
                        _state.update {
                            it.copy(
                                isBuffering = false,
                                errorMessage = friendly
                            )
                        }
                        return
                    }
                    got
                }
                val streamUrl = extracted.streamUrl
                if (streamUrl.isBlank() || !MedioraBridge.isAllowedStreamUrl(streamUrl)) {
                    _state.update {
                        it.copy(
                            isBuffering = false,
                            errorMessage = "Could not load audio stream"
                        )
                    }
                    return
                }
                val sanitizedHeaders = MedioraBridge.sanitizeHeaders(extracted.headers)
                StreamHeaderStore.put(streamUrl, sanitizedHeaders)
                StreamHeaderStore.setActiveStreamHeaders(sanitizedHeaders)
                Uri.parse(streamUrl)
            }
        }

        val safeArtworkUri = hydrated.artworkUri
            ?.takeIf { it.isNotBlank() }
            ?.let { runCatching { Uri.parse(it) }.getOrNull() }
            ?.takeIf { parsed ->
                when (parsed.scheme?.lowercase()) {
                    "https", "content", "android.resource" -> true
                    "file" -> {
                        val file = parsed.path?.let { File(it) }
                        file != null && file.exists() && (
                            DownloadFileHelper.isInsideDirectory(file, context.filesDir) ||
                                DownloadFileHelper.isInsideDirectory(file, context.cacheDir)
                            )
                    }
                    else -> false
                }
            }

        val metadata = MediaMetadata.Builder()
            .setTitle(hydrated.title)
            .setArtist(hydrated.artist)
            .setAlbumTitle(hydrated.album)
            .setArtworkUri(safeArtworkUri)
            .build()

        val mediaItem = MediaItem.Builder()
            .setMediaId(hydrated.id)
            .setUri(uri)
            .setCustomCacheKey("${hydrated.id}|${preferredQuality.name}")
            .setMediaMetadata(metadata)
            .build()

        // Start paused in tracker; history is only saved after >= 1s of actual playback.
        sessionTracker.onTrackStarted(hydrated, isPlaying = false)

        mediaController?.apply {
            setMediaItem(mediaItem, resumePositionMs.coerceAtLeast(0L))
            prepare()
            if (playWhenResolved) {
                play()
            } else {
                pause()
            }
        }
        } finally {
            if (resolveGen == myGen) {
                isResolving = false
            }
        }
    }

    private fun flushSession(detached: Boolean = false) {
        val completed = sessionTracker.flush() ?: return
        val savedPositionMs = _state.value.positionMs
        val targetScope = if (detached) CoroutineScope(SupervisorJob() + Dispatchers.IO) else scope
        targetScope.launch(Dispatchers.IO) {
            trackRepository.recordListeningEvent(
                track = completed.track,
                startedAtEpochMs = completed.startedAtEpochMs,
                listenedMs = completed.listenedMs
            )
            trackRepository.saveHistory(completed.track.id, savedPositionMs)
            if (completed.track.source == TrackSource.YOUTUBE && !completed.track.isDownloaded) {
                val estBytes = (completed.listenedMs * preferredQuality.targetKbps.toLong()) / 8L
                if (estBytes > 0L) onEstimatedDataBytes?.invoke(estBytes)
            }
        }
    }

    private fun syncQueueState() {
        _state.update {
            it.copy(
                currentTrack = queueManager.currentTrack,
                queue = queueManager.items,
                currentIndex = queueManager.currentIndex,
                currentRepeatIteration = queueManager.currentPlayIteration,
                currentRepeatTarget = queueManager.currentRepeatTarget
            )
        }
    }

    private fun startProgressTicker() {
        progressJob?.cancel()
        progressJob = scope.launch {
            while (true) {
                val controller = mediaController
                if (controller != null && controller.isPlaying) {
                    val pos = controller.currentPosition.coerceAtLeast(0L)
                    val dur = controller.duration.coerceAtLeast(0L)
                    val buf = controller.bufferedPosition.coerceAtLeast(pos)
                    _state.update { it.copy(positionMs = pos, bufferedPositionMs = buf, durationMs = dur) }
                    if (dur > 10_000L && pos >= (dur * 7) / 10) {
                        maybePrefetchNext()
                    }
                    if (pos != lastWatchdogPosMs) {
                        if (lastWatchdogPosMs >= 0L && pos > lastWatchdogPosMs) {
                            healthyProgressMs += (pos - lastWatchdogPosMs).coerceAtMost(2_000L)
                            if (healthyProgressMs >= HEALTHY_RESET_MS) {
                                recoveryRefreshCount = 0
                                networkRetryCount = 0
                                consecutiveAutoSkips = 0
                            }
                        }
                        lastWatchdogPosMs = pos
                        stallSinceMs = 0L
                    } else if (!isResolving) {
                        val now = System.currentTimeMillis()
                        if (stallSinceMs == 0L) {
                            stallSinceMs = now
                        } else if (now - stallSinceMs >= STALL_WATCHDOG_MS) {
                            stallSinceMs = 0L
                            if (dur > 0L && pos >= dur - 2_000L) {
                                val next = queueManager.next(autoAdvance = true)
                                if (next != null) {
                                    resetRecoveryCounters()
                                    syncQueueState()
                                    launchResolve(next)
                                }
                            } else {
                                queueManager.currentTrack?.let { current ->
                                    if (recoveryRefreshCount < MAX_RECOVERY_REFRESHES) {
                                        recoveryRefreshCount += 1
                                        launchResolve(current, resumePositionMs = pos)
                                    }
                                }
                            }
                        }
                    }
                    bufferingSinceMs = 0L
                } else if (controller != null &&
                    controller.playbackState == Player.STATE_BUFFERING &&
                    controller.playWhenReady &&
                    !isResolving
                ) {
                    val now = System.currentTimeMillis()
                    if (bufferingSinceMs == 0L) {
                        bufferingSinceMs = now
                    } else if (now - bufferingSinceMs >= STALL_WATCHDOG_MS) {
                        bufferingSinceMs = 0L
                        val pos = controller.currentPosition.coerceAtLeast(0L)
                        queueManager.currentTrack?.let { current ->
                            if (recoveryRefreshCount < MAX_RECOVERY_REFRESHES) {
                                recoveryRefreshCount += 1
                                launchResolve(current, resumePositionMs = pos)
                            }
                        }
                    }
                } else {
                    bufferingSinceMs = 0L
                }
                delay(500L)
            }
        }
    }

    private fun maybePrefetchNext() {
        val current = queueManager.currentTrack ?: return
        if (prefetchedForTrackId == current.id) return
        val nextTrack = queueManager.peekNext() ?: return
        if (nextTrack.source != TrackSource.YOUTUBE || nextTrack.isDownloaded) return
        val nextVid = nextTrack.id.removePrefix("yt:")
        val quality = preferredQuality
        val key = "$nextVid|${quality.name}"
        prefetchedForTrackId = current.id
        scope.launch(Dispatchers.IO) {
            YouTubeClient.extractAudio(nextVid, quality).onSuccess { audio ->
                synchronized(prefetchedAudio) { prefetchedAudio[key] = System.currentTimeMillis() to audio }
            }
        }
    }

    companion object {
        private const val PREFETCH_TTL_MS = 15L * 60L * 1000L
        private const val MAX_RECOVERY_REFRESHES = 4
        private const val MAX_CONSECUTIVE_AUTO_SKIPS = 3
        private const val HEALTHY_RESET_MS = 30_000L
        private const val STALL_WATCHDOG_MS = 12_000L
    }
}
