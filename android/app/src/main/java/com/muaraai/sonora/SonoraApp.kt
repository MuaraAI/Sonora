package com.muaraai.sonora

import android.app.Application
import android.content.Context
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import coil3.ImageLoader
import coil3.SingletonImageLoader
import coil3.disk.DiskCache
import coil3.disk.directory
import coil3.memory.MemoryCache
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
            .memoryCache {
                MemoryCache.Builder()
                    .maxSizePercent(context, 0.12)
                    .build()
            }
            .diskCache {
                DiskCache.Builder()
                    .directory(context.cacheDir.resolve("image_cache"))
                    .maxSizeBytes(32L * 1024L * 1024L)
                    .build()
            }
            .build()
    }
}
