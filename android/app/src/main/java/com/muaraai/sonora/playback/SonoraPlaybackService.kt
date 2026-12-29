package com.muaraai.sonora.playback

import android.app.PendingIntent
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Player
import androidx.media3.common.util.BitmapLoader
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DataSourceBitmapLoader
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.CacheBitmapLoader
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.MoreExecutors
import com.muaraai.sonora.MainActivity
import com.muaraai.sonora.R
import com.muaraai.sonora.cropYouTubeLetterboxBitmap
import com.muaraai.sonora.data.native.MedioraBridge
import com.muaraai.sonora.domain.model.isLetterboxCandidateYtimgUrl
import java.io.File

object StreamHeaderStore {
    private const val MAX_ENTRIES = 24
    private val headersByUri = object : LinkedHashMap<String, Map<String, String>>(MAX_ENTRIES, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Map<String, String>>?): Boolean {
            return size > MAX_ENTRIES
        }
    }
    @Volatile
    private var activeStreamHeaders: Map<String, String> = emptyMap()

    @Synchronized
    fun put(uri: String, headers: Map<String, String>) {
        if (headers.isEmpty()) {
            headersByUri.remove(uri)
        } else {
            headersByUri[uri] = headers
        }
    }

    fun setActiveStreamHeaders(headers: Map<String, String>) {
        activeStreamHeaders = headers
    }

    @Synchronized
    fun get(uri: String): Map<String, String> {
        headersByUri[uri]?.let { return it }
        return if (MedioraBridge.isAllowedStreamUrl(uri)) activeStreamHeaders else emptyMap()
    }

    @Synchronized
    fun clear() {
        headersByUri.clear()
        activeStreamHeaders = emptyMap()
    }
}

class SonoraPlaybackService : MediaSessionService() {
    private var mediaSession: MediaSession? = null

    companion object {
        @Volatile
        private var sharedCache: SimpleCache? = null

        @OptIn(UnstableApi::class)
        @Synchronized
        private fun acquireStreamCache(context: android.content.Context): SimpleCache {
            sharedCache?.let { return it }
            val dir = File(context.cacheDir, "stream_cache").apply { mkdirs() }
            val cache = SimpleCache(
                dir,
                LeastRecentlyUsedCacheEvictor(256L * 1024L * 1024L),
                StandaloneDatabaseProvider(context.applicationContext)
            )
            sharedCache = cache
            return cache
        }
    }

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

        // 256 MB LRU streaming cache (singleton-safe with non-cache fallback).
        val cache = runCatching {
            acquireStreamCache(this)
        }.getOrNull()
        val dataSourceFactory = if (cache != null) {
            CacheDataSource.Factory()
                .setCache(cache)
                .setUpstreamDataSourceFactory(resolvingFactory)
                .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
        } else {
            resolvingFactory
        }

        val player = ExoPlayer.Builder(this)
            .setMediaSourceFactory(DefaultMediaSourceFactory(dataSourceFactory))
            .setAudioAttributes(audioAttributes, true)
            .setHandleAudioBecomingNoisy(true)
            .build()
        AudioEqualizerHolder.attachToSession(player.audioSessionId)
        player.addListener(object : Player.Listener {
            override fun onAudioSessionIdChanged(audioSessionId: Int) {
                AudioEqualizerHolder.attachToSession(audioSessionId)
            }
        })

        val launchIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val bitmapLoader = CacheBitmapLoader(
            LetterboxCroppingBitmapLoader(DataSourceBitmapLoader(this))
        )

        mediaSession = MediaSession.Builder(this, player)
            .setSessionActivity(launchIntent)
            .setBitmapLoader(bitmapLoader)
            .build()

        val notificationProvider = DefaultMediaNotificationProvider.Builder(this).build().apply {
            setSmallIcon(R.drawable.ic_stat_sonora)
        }
        setMediaNotificationProvider(notificationProvider)
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? {
        val isSelf = controllerInfo.packageName == packageName
        val isTrusted = controllerInfo.isTrusted
        return if (isSelf || isTrusted) mediaSession else null
    }

    @OptIn(UnstableApi::class)
    override fun onDestroy() {
        AudioEqualizerHolder.release()
        StreamHeaderStore.clear()
        mediaSession?.run {
            player.release()
            release()
        }
        mediaSession = null
        super.onDestroy()
    }
}

@OptIn(UnstableApi::class)
private class LetterboxCroppingBitmapLoader(
    private val delegate: BitmapLoader
) : BitmapLoader {
    override fun supportsMimeType(mimeType: String): Boolean = delegate.supportsMimeType(mimeType)

    override fun decodeBitmap(data: ByteArray): ListenableFuture<Bitmap> =
        delegate.decodeBitmap(data)

    override fun loadBitmap(uri: Uri): ListenableFuture<Bitmap> {
        val future = delegate.loadBitmap(uri)
        if (!isLetterboxCandidateYtimgUrl(uri.toString())) {
            return future
        }
        return Futures.transform(
            future,
            { bmp -> if (bmp != null) cropYouTubeLetterboxBitmap(bmp) else bmp },
            MoreExecutors.directExecutor()
        )
    }
}
