package com.muaraai.sonora.playback

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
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
    private var networkRetryCount: Int = 0
    private var isFetchingAutoplay = false
    private var queueGeneration = 0L
    private var isPlaylistQueue = false
    private var preferredQuality: AudioQuality = AudioQuality.MEDIUM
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
                val next = queueManager.next(autoAdvance = true)
                if (next == null) {
                    val current = queueManager.currentTrack
                    val shouldAutoplay = _state.value.autoplayEnabled &&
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
                } else {
                    retriedExpiryForTrackId = null
                    networkRetryCount = 0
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
                !current.isDownloaded &&
                isExpiredUrl &&
                retriedExpiryForTrackId != current.id
            ) {
                retriedExpiryForTrackId = current.id
                launchResolve(current)
                return
            }
            if (current != null && isNetworkDrop && networkRetryCount < 2) {
                networkRetryCount += 1
                val delayMs = 1200L * networkRetryCount
                resolveJob?.cancel()
                resolveJob = scope.launch {
                    delay(delayMs)
                    if (queueManager.currentTrack?.id != current.id) return@launch
                    resolveAndPlay(current)
                }
                return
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

    fun playTrack(
        track: Track,
        queue: List<Track> = listOf(track),
        lockToQueue: Boolean = false
    ) {
        val startIndex = queue.indexOfFirst { it.id == track.id }.coerceAtLeast(0)
        queueGeneration++
        isPlaylistQueue = lockToQueue
        lastRemovedTrack = null
        queueManager.setQueue(queue, startIndex)
        retriedExpiryForTrackId = null
        networkRetryCount = 0
        syncQueueState()
        launchResolve(track)
    }

    fun skipToQueueIndex(index: Int) {
        val track = queueManager.skipToIndex(index) ?: return
        queueGeneration++
        lastRemovedTrack = null
        retriedExpiryForTrackId = null
        networkRetryCount = 0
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
        val removingCurrent = index == prevCurrentIdx
        lastRemovedTrack = Triple(index, removed, prevCurrentIdx)
        queueManager.removeAt(index)
        syncQueueState()
        if (removingCurrent) {
            queueGeneration++
            val replacement = queueManager.currentTrack
            if (replacement == null) {
                flushSession()
                mediaController?.stop()
                _state.update { it.copy(isPlaying = false, isBuffering = false, positionMs = 0L) }
            } else {
                retriedExpiryForTrackId = null
                networkRetryCount = 0
                launchResolve(replacement)
            }
        }
        return removed
    }

    fun undoLastRemove(): Boolean {
        val (index, track, _) = lastRemovedTrack ?: return false
        lastRemovedTrack = null
        queueManager.insertAt(index, track)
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
        val controller = mediaController ?: return
        if (controller.isPlaying) {
            controller.pause()
        } else {
            if (controller.playbackState == Player.STATE_ENDED) {
                queueManager.currentTrack?.let { current ->
                    sessionTracker.onTrackStarted(current, isPlaying = false)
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
        retriedExpiryForTrackId = null
        networkRetryCount = 0
        syncQueueState()
        launchResolve(next)
    }

    fun skipPrevious() {
        val controller = mediaController
        if (controller != null && controller.currentPosition > 3500L) {
            seekTo(0L)
            return
        }
        val prev = queueManager.previous()
        if (prev == null) {
            seekTo(0L)
            return
        }
        queueGeneration++
        retriedExpiryForTrackId = null
        networkRetryCount = 0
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
        flushSession()
        resolveJob?.cancel()
        sleepTimerJob?.cancel()
        progressJob?.cancel()
        mediaController?.removeListener(playerListener)
        controllerFuture?.let { MediaController.releaseFuture(it) }
        controllerFuture = null
        mediaController = null
        scope.cancel()
    }

    private fun launchResolve(track: Track) {
        resolveJob?.cancel()
        resolveJob = scope.launch { resolveAndPlay(track) }
    }

    private suspend fun fetchAndPlayAutoplay(seed: Track, expectedGeneration: Long) {
        isFetchingAutoplay = true
        try {
            val existingIds = queueManager.items.mapTo(mutableSetOf()) { it.id }
            val query = "${seed.artist} ${seed.title} mix".trim()
            val fetched = YouTubeClient.search(query, limit = 8).getOrNull().orEmpty()
                .filter { "yt:${it.id}" !in existingIds }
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

    private suspend fun resolveAndPlay(track: Track) {
        flushSession()
        val hydrated = runCatching { trackRepository.mergePreservingLocalState(track) }.getOrDefault(track)
        _state.update { it.copy(currentTrack = hydrated, isBuffering = true, errorMessage = null) }
        trackRepository.upsert(hydrated)

        val offlineFile = hydrated.downloadedPath?.takeIf { it.isNotBlank() }?.let { File(it) }
        val uri: Uri = when {
            offlineFile != null &&
                DownloadFileHelper.isInsideDirectory(offlineFile, downloadsDir) &&
                offlineFile.exists() -> {
                Uri.fromFile(offlineFile)
            }
            hydrated.source == TrackSource.LOCAL && !hydrated.localUri.isNullOrBlank() -> {
                Uri.parse(hydrated.localUri)
            }
            else -> {
                val videoId = hydrated.id.removePrefix("yt:")
                val prefetchKey = "$videoId|${preferredQuality.name}"
                val cached = synchronized(prefetchedAudio) { prefetchedAudio.remove(prefetchKey) }
                    ?.takeIf { (savedAt, _) -> System.currentTimeMillis() - savedAt < PREFETCH_TTL_MS }
                    ?.second
                val extracted = if (cached != null) {
                    cached
                } else {
                    val result = YouTubeClient.extractAudio(videoId, preferredQuality)
                    val got = result.getOrNull()
                    if (got == null) {
                        val detail = result.exceptionOrNull()?.message?.take(60)
                        _state.update {
                            it.copy(
                                isBuffering = false,
                                errorMessage = if (!detail.isNullOrBlank()) {
                                    "Stream error: $detail"
                                } else {
                                    "Could not load audio stream"
                                }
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
                StreamHeaderStore.put(streamUrl, MedioraBridge.sanitizeHeaders(extracted.headers))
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
            setMediaItem(mediaItem)
            prepare()
            play()
        }
    }

    private fun flushSession() {
        val completed = sessionTracker.flush() ?: return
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

    private fun syncQueueState() {
        _state.update {
            it.copy(
                currentTrack = queueManager.currentTrack,
                queue = queueManager.items,
                currentIndex = queueManager.currentIndex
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
    }
}
