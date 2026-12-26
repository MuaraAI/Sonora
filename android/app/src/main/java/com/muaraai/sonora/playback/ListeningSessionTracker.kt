package com.muaraai.sonora.playback

import com.muaraai.sonora.domain.model.Track

data class CompletedListeningSession(
    val track: Track,
    val startedAtEpochMs: Long,
    val listenedMs: Long
)

/**
 * Tracks ONLY active playing time (ignores pauses and seeks).
 */
class ListeningSessionTracker(
    private val clockMs: () -> Long = { System.currentTimeMillis() },
    private val minFlushMs: Long = 1000L
) {
    private var activeTrack: Track? = null
    private var sessionStartedAtMs: Long = 0L
    private var playingSinceMs: Long? = null
    private var accumulatedMs: Long = 0L

    fun onTrackStarted(track: Track, isPlaying: Boolean) {
        activeTrack = track
        sessionStartedAtMs = clockMs()
        accumulatedMs = 0L
        playingSinceMs = if (isPlaying) sessionStartedAtMs else null
    }

    fun onIsPlayingChanged(isPlaying: Boolean) {
        if (activeTrack == null) return
        val now = clockMs()
        if (isPlaying) {
            if (playingSinceMs == null) {
                playingSinceMs = now
            }
        } else {
            val started = playingSinceMs
            if (started != null) {
                accumulatedMs += (now - started).coerceAtLeast(0L)
                playingSinceMs = null
            }
        }
    }

    fun flush(): CompletedListeningSession? {
        val track = activeTrack ?: return null
        val now = clockMs()
        val liveDelta = playingSinceMs?.let { (now - it).coerceAtLeast(0L) } ?: 0L
        val total = accumulatedMs + liveDelta

        activeTrack = null
        playingSinceMs = null
        accumulatedMs = 0L

        return if (total >= minFlushMs) {
            CompletedListeningSession(
                track = track,
                startedAtEpochMs = sessionStartedAtMs,
                listenedMs = total
            )
        } else {
            null
        }
    }
}
