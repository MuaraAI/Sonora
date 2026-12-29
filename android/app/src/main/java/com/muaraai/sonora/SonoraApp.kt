package com.muaraai.sonora

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.disk.DiskCache
import coil3.disk.directory
import coil3.intercept.Interceptor
import coil3.memory.MemoryCache
import coil3.request.ImageResult
import coil3.request.transformations
import coil3.size.Size
import coil3.transform.Transformation
import com.muaraai.sonora.domain.model.isLetterboxCandidateYtimgUrl
import com.muaraai.sonora.domain.model.letterboxCropHeight4x3
import com.muaraai.sonora.data.db.SonoraDatabase
import com.muaraai.sonora.data.local.DownloadRepository
import com.muaraai.sonora.data.local.FolderTreeScanner
import com.muaraai.sonora.data.local.MediaStoreScanner
import com.muaraai.sonora.data.prefs.UserPreferences
import com.muaraai.sonora.domain.repository.LyricsRepository
import com.muaraai.sonora.domain.repository.PlaylistRepository
import com.muaraai.sonora.domain.repository.SearchRepository
import com.muaraai.sonora.domain.repository.TrackRepository
import com.muaraai.sonora.playback.PlaybackController

class AppContainer(app: Application) {
    val application: Application = app
    val database: SonoraDatabase = SonoraDatabase.build(app)
    val userPreferences: UserPreferences = UserPreferences(app)
    val mediaStoreScanner: MediaStoreScanner = MediaStoreScanner(app)
    val folderTreeScanner: FolderTreeScanner = FolderTreeScanner(app)
    val downloadRepository: DownloadRepository = DownloadRepository(app, database.trackDao())
    val trackRepository: TrackRepository = TrackRepository(
        trackDao = database.trackDao(),
        historyDao = database.historyDao(),
        listeningEventDao = database.listeningEventDao(),
        mediaStoreScanner = mediaStoreScanner,
        folderTreeScanner = folderTreeScanner
    )
    val playlistRepository: PlaylistRepository = PlaylistRepository(database.playlistDao())
    val searchRepository: SearchRepository = SearchRepository(database.trackDao())
    val lyricsRepository: LyricsRepository = LyricsRepository(database.lyricsDao())
    val playbackController: PlaybackController = PlaybackController(app, trackRepository)
}

class SonoraApp : Application(), SingletonImageLoader.Factory {
    lateinit var container: AppContainer
        private set

    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(base)
        installCrashHandler(base)
    }

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
    }

    private fun installCrashHandler(context: Context) {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            runCatching {
                val crashDir = File(context.filesDir, "crashes").apply { mkdirs() }
                // Keep at most 5 recent crash logs.
                crashDir.listFiles()
                    ?.sortedByDescending { it.lastModified() }
                    ?.drop(4)
                    ?.forEach { it.delete() }
                val sw = StringWriter()
                throwable.printStackTrace(PrintWriter(sw))
                val redacted = redactSensitive(sw.toString()).take(16_384)
                val out = File(crashDir, "crash_${System.currentTimeMillis()}.log")
                out.writeText("Thread: ${thread.name}\n\n$redacted")
            }
            previous?.uncaughtException(thread, throwable)
        }
    }

    private fun redactSensitive(raw: String): String {
        return raw
            .replace(Regex("(?i)\"?(authorization|cookie|set-cookie|sapisid|x-goog-signature)\"?\\s*[:=]\\s*[^\\r\\n]+"), "$1: [REDACTED]")
            .replace(Regex("(?i)([?&](?:sig|signature|n|lsig|pot|token|access_token|key|api_key)=)[^&\\s]+"), "$1[REDACTED]")
    }

    override fun newImageLoader(context: Context): ImageLoader {
        return ImageLoader.Builder(context)
            .components {
                add(YouTubeLetterboxCropInterceptor())
            }
            .memoryCache {
                MemoryCache.Builder()
                    .maxSizePercent(context, 0.12)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(context.cacheDir.resolve("image_cache"))
                    .maxSizeBytes(64L * 1024L * 1024L)
                    .build()
            }
            .build()
    }
}

private class YouTubeLetterboxCropInterceptor : Interceptor {
    override suspend fun intercept(chain: Interceptor.Chain): ImageResult {
        val data = chain.request.data.toString()
        if (chain.request.transformations.isEmpty() && isLetterboxCandidateYtimgUrl(data)) {
            val updated = chain.request.newBuilder()
                .transformations(listOf(YouTubeLetterboxCropTransformation))
                .build()
            return chain.withRequest(updated).proceed()
        }
        return chain.proceed()
    }
}

internal fun cropYouTubeLetterboxBitmap(input: Bitmap): Bitmap {
    if (input.config == Bitmap.Config.HARDWARE) return input
    var current = input
    val w = current.width
    val h = current.height
    val targetH = letterboxCropHeight4x3(w, h)
    if (targetH != null) {
        val top = (h - targetH) / 2
        if (hasUniformDarkTopBottomBars(current, top)) {
            current = Bitmap.createBitmap(current, 0, top, w, targetH)
        }
    }
    // Also remove symmetric pure-black pillarbox bars around 1:1 Topic covers inside 16:9 frames.
    val cw = current.width
    val ch = current.height
    if (cw > ch + 16 && ch >= 32) {
        val sideBar = (cw - ch) / 2
        if (sideBar >= 8 && hasPureBlackSideBars(current, sideBar)) {
            current = Bitmap.createBitmap(current, sideBar, 0, ch, ch)
        }
    }
    return current
}

private fun hasUniformDarkTopBottomBars(bitmap: Bitmap, barHeight: Int): Boolean {
    val w = bitmap.width
    val h = bitmap.height
    if (barHeight < 4 || w < 16) return false
    val sampleYs = intArrayOf(
        (barHeight / 4).coerceAtLeast(1),
        (barHeight / 2).coerceAtLeast(1),
        ((barHeight * 3) / 4).coerceAtLeast(1),
        h - 1 - (barHeight / 4).coerceAtLeast(1),
        h - 1 - (barHeight / 2).coerceAtLeast(1),
        h - 1 - ((barHeight * 3) / 4).coerceAtLeast(1)
    )
    val steps = 12
    for (y in sampleYs) {
        for (i in 0 until steps) {
            val x = ((i + 0.5f) * w / steps).toInt().coerceIn(0, w - 1)
            val px = bitmap.getPixel(x, y)
            if (Color.red(px) > 24 || Color.green(px) > 24 || Color.blue(px) > 24) {
                return false
            }
        }
    }
    return true
}

private fun hasPureBlackSideBars(bitmap: Bitmap, sideBarWidth: Int): Boolean {
    val w = bitmap.width
    val h = bitmap.height
    val sampleXs = intArrayOf(
        (sideBarWidth / 4).coerceAtLeast(1),
        (sideBarWidth / 2).coerceAtLeast(1),
        ((sideBarWidth * 3) / 4).coerceAtLeast(1),
        w - 1 - (sideBarWidth / 4).coerceAtLeast(1),
        w - 1 - (sideBarWidth / 2).coerceAtLeast(1),
        w - 1 - ((sideBarWidth * 3) / 4).coerceAtLeast(1)
    )
    val steps = 12
    for (x in sampleXs) {
        for (i in 0 until steps) {
            val y = ((i + 0.5f) * h / steps).toInt().coerceIn(0, h - 1)
            val px = bitmap.getPixel(x, y)
            if (Color.red(px) > 12 || Color.green(px) > 12 || Color.blue(px) > 12) {
                return false
            }
        }
    }
    // Make sure the centered square actually has visible content.
    val cx = w / 2
    val cy = h / 2
    val center = bitmap.getPixel(cx, cy)
    return Color.red(center) > 16 || Color.green(center) > 16 || Color.blue(center) > 16
}

private object YouTubeLetterboxCropTransformation : Transformation() {
    override val cacheKey: String = "sonora:yt_letterbox_crop_16x9_v2"

    override suspend fun transform(input: Bitmap, size: Size): Bitmap {
        return cropYouTubeLetterboxBitmap(input)
    }
}
