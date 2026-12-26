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
import com.muaraai.sonora.data.db.TrackSource
import com.muaraai.sonora.data.native.MedioraBridge
import com.muaraai.sonora.domain.model.Track
import com.muaraai.sonora.domain.repository.TrackRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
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
    val durationMs: Long = 0L,
    val shuffleEnabled: Boolean = false,
    val repeatMode: RepeatMode = RepeatMode.OFF,
    val errorMessage: String? = null
)

class PlaybackController(
    private val context: Context,
    private val trackRepository: TrackRepository
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val queueManager = QueueManager()
    private val sessionTracker = ListeningSessionTracker()
    private var mediaController: MediaController? = null
    private var progressJob: Job? = null
    private var retriedExpiryForTrackId: String? = null

    private val _state = MutableStateFlow(PlaybackUiState())
    val state: StateFlow<PlaybackUiState> = _state.asStateFlow()

    init {
        val token = SessionToken(context, ComponentName(context, SonoraPlaybackService::class.java))
        val future = MediaController.Builder(context, token).buildAsync()
        future.addListener({
            val controller = future.get()
            mediaController = controller
            controller.addListener(playerListener)
            startProgressTicker()
        }, ContextCompat.getMainExecutor(context))
    }

    private val playerListener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            sessionTracker.onIsPlayingChanged(isPlaying)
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
                skipNext()
            }
        }

        override fun onPlayerError(error: PlaybackException) {
            val current = queueManager.currentTrack
            val isExpiredUrl = error.errorCode == PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS
            if (current != null &&
                current.source == TrackSource.YOUTUBE &&
                !current.isDownloaded &&
                isExpiredUrl &&
                retriedExpiryForTrackId != current.id
            ) {
                retriedExpiryForTrackId = current.id
                scope.launch { resolveAndPlay(current) }
                return
            }
            _state.update {
                it.copy(
                    isPlaying = false,
                    isBuffering = false,
                    errorMessage = error.message ?: "Playback error"
                )
            }
        }
    }

    fun playTrack(track: Track, queue: List<Track> = listOf(track)) {
        val startIndex = queue.indexOfFirst { it.id == track.id }.coerceAtLeast(0)
        queueManager.setQueue(queue, startIndex)
        retriedExpiryForTrackId = null
        syncQueueState()
        scope.launch { resolveAndPlay(track) }
    }

    fun playNext(track: Track) {
        queueManager.playNext(track)
        syncQueueState()
    }

    fun addToQueue(track: Track) {
        queueManager.addToEnd(track)
        syncQueueState()
    }

    fun removeFromQueue(index: Int) {
        queueManager.removeAt(index)
        syncQueueState()
    }

    fun moveQueueItem(fromIndex: Int, toIndex: Int) {
        queueManager.move(fromIndex, toIndex)
        syncQueueState()
    }

    fun clearQueue() {
        flushSession()
        mediaController?.stop()
        queueManager.clear()
        syncQueueState()
    }

    fun togglePlayPause() {
        val controller = mediaController ?: return
        if (controller.isPlaying) {
            controller.pause()
        } else {
            controller.play()
        }
    }

    fun seekTo(positionMs: Long) {
        mediaController?.seekTo(positionMs.coerceAtLeast(0L))
        _state.update { it.copy(positionMs = positionMs.coerceAtLeast(0L)) }
    }

    fun skipNext() {
        val next = queueManager.next() ?: return
        retriedExpiryForTrackId = null
        syncQueueState()
        scope.launch { resolveAndPlay(next) }
    }

    fun skipPrevious() {
        val controller = mediaController
        if (controller != null && controller.currentPosition > 3500L) {
            seekTo(0L)
            return
        }
        val prev = queueManager.previous() ?: return
        retriedExpiryForTrackId = null
        syncQueueState()
        scope.launch { resolveAndPlay(prev) }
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

    private suspend fun resolveAndPlay(track: Track) {
        flushSession()
        _state.update { it.copy(currentTrack = track, isBuffering = true, errorMessage = null) }
        trackRepository.upsert(track)

        val uri: Uri = when {
            !track.downloadedPath.isNullOrBlank() && File(track.downloadedPath).exists() ->
                Uri.fromFile(File(track.downloadedPath))
            track.source == TrackSource.LOCAL && !track.localUri.isNullOrBlank() ->
                Uri.parse(track.localUri)
            else -> {
                val videoId = track.id.removePrefix("yt:")
                val extracted = MedioraBridge.extractAudio(videoId)
                val streamUrl = extracted.getOrNull()?.streamUrl
                if (streamUrl.isNullOrBlank()) {
                    _state.update {
                        it.copy(
                            isBuffering = false,
                            errorMessage = extracted.exceptionOrNull()?.message ?: "Could not load audio stream"
                        )
                    }
                    return
                }
                Uri.parse(streamUrl)
            }
        }

        val metadata = MediaMetadata.Builder()
            .setTitle(track.title)
            .setArtist(track.artist)
            .setAlbumTitle(track.album)
            .setArtworkUri(track.artworkUri?.let { Uri.parse(it) })
            .build()

        val mediaItem = MediaItem.Builder()
            .setMediaId(track.id)
            .setUri(uri)
            .setMediaMetadata(metadata)
            .build()

        mediaController?.apply {
            setMediaItem(mediaItem)
            prepare()
            play()
        }

        sessionTracker.onTrackStarted(track, isPlaying = true)
        trackRepository.saveHistory(track.id, 0L)
    }

    private fun flushSession() {
        val completed = sessionTracker.flush() ?: return
        scope.launch(Dispatchers.IO) {
            trackRepository.recordListeningEvent(
                track = completed.track,
                startedAtEpochMs = completed.startedAtEpochMs,
                listenedMs = completed.listenedMs
            )
            trackRepository.saveHistory(completed.track.id, _state.value.positionMs)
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
                    _state.update {
                        it.copy(
                            positionMs = controller.currentPosition.coerceAtLeast(0L),
                            durationMs = controller.duration.coerceAtLeast(0L)
                        )
                    }
                }
                delay(500L)
            }
        }
    }
}
