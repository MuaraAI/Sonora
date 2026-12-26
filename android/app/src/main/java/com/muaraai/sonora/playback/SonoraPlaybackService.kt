package com.muaraai.sonora.playback

import android.app.PendingIntent
import android.content.Intent
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.muaraai.sonora.MainActivity
import java.util.concurrent.ConcurrentHashMap

object StreamHeaderStore {
    private val headersByUri = ConcurrentHashMap<String, Map<String, String>>()

    fun put(uri: String, headers: Map<String, String>) {
        if (headers.isEmpty()) {
            headersByUri.remove(uri)
        } else {
            headersByUri[uri] = headers
        }
    }

    fun get(uri: String): Map<String, String> = headersByUri[uri].orEmpty()

    fun clear() {
        headersByUri.clear()
    }
}

class SonoraPlaybackService : MediaSessionService() {
    private var mediaSession: MediaSession? = null

    @OptIn(UnstableApi::class)
    override fun onCreate() {
        super.onCreate()
        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()

        val httpFactory = DefaultHttpDataSource.Factory()
            .setConnectTimeoutMs(15_000)
            .setReadTimeoutMs(30_000)
            .setAllowCrossProtocolRedirects(false)

        val upstreamFactory = DefaultDataSource.Factory(this, httpFactory)
        val resolvingFactory = ResolvingDataSource.Factory(upstreamFactory) { dataSpec ->
            val extraHeaders = StreamHeaderStore.get(dataSpec.uri.toString())
            if (extraHeaders.isNotEmpty()) {
                dataSpec.withRequestHeaders(extraHeaders)
            } else {
                dataSpec
            }
        }

        val player = ExoPlayer.Builder(this)
            .setMediaSourceFactory(DefaultMediaSourceFactory(resolvingFactory))
            .setAudioAttributes(audioAttributes, true)
            .setHandleAudioBecomingNoisy(true)
            .build()

        val launchIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        mediaSession = MediaSession.Builder(this, player)
            .setSessionActivity(launchIntent)
            .build()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? {
        val isSelf = controllerInfo.packageName == packageName
        val isTrusted = controllerInfo.isTrusted
        return if (isSelf || isTrusted) mediaSession else null
    }

    override fun onDestroy() {
        StreamHeaderStore.clear()
        mediaSession?.run {
            player.release()
            release()
        }
        mediaSession = null
        super.onDestroy()
    }
}
