package com.muaraai.sonora.data.local

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.muaraai.sonora.SonoraApp
import com.muaraai.sonora.data.native.MedioraBridge
import com.muaraai.sonora.data.remote.YouTubeClient
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL

class DownloadWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val trackId = inputData.getString(KEY_TRACK_ID)?.takeIf { it.isNotBlank() }
            ?: return@withContext Result.failure()
        val videoId = trackId.removePrefix("yt:")

        val appContainer = (applicationContext as SonoraApp).container
        val quality = runCatching { appContainer.userPreferences.prefsFlow.first().audioQuality }
            .getOrDefault(com.muaraai.sonora.data.prefs.AudioQuality.MEDIUM)
        val extracted = YouTubeClient.extractAudio(videoId, quality).getOrElse { err ->
            if (err is CancellationException) throw err
            val msg = err.message.orEmpty()
            val transient = msg.contains("HTTP 429") || msg.contains("HTTP 5") ||
                msg.contains("timed out", ignoreCase = true) ||
                msg.contains("cooldown", ignoreCase = true)
            return@withContext if (transient && runAttemptCount < MAX_RETRY_ATTEMPTS) {
                Result.retry()
            } else {
                Result.failure(workDataOf(KEY_ERROR to msg.ifBlank { "Extract failed" }))
            }
        }

        val downloadsDir = File(applicationContext.filesDir, "downloads").apply { mkdirs() }
        val target = DownloadFileHelper.targetFile(downloadsDir, videoId, extracted.ext)
        if (!DownloadFileHelper.isInsideDirectory(target, downloadsDir)) {
            return@withContext Result.failure(workDataOf(KEY_ERROR to "Invalid download path"))
        }
        val part = DownloadFileHelper.partFile(target)
        val partMeta = File(part.parentFile, "${part.name}.meta")
        val savedMeta = if (partMeta.exists()) runCatching { partMeta.readText() }.getOrNull().orEmpty() else ""
        val savedQuality = savedMeta.substringBefore('|', "")
        if (part.exists() && savedQuality.isNotEmpty() && savedQuality != quality.name) {
            DownloadFileHelper.cleanupPart(part)
            partMeta.delete()
        }

        var conn: HttpURLConnection? = null
        try {
            val existingBytes = if (part.exists()) part.length() else 0L
            conn = openValidatedConnection(
                initialUrl = extracted.streamUrl,
                headers = MedioraBridge.sanitizeHeaders(extracted.headers),
                rangeStart = existingBytes
            ) ?: return@withContext Result.failure(workDataOf(KEY_ERROR to "Download blocked by URL policy"))

            val code = conn.responseCode
            if (code != HttpURLConnection.HTTP_OK && code != HttpURLConnection.HTTP_PARTIAL) {
                conn.disconnect()
                val transient = code == 429 || code in 500..599
                return@withContext if (transient && runAttemptCount < MAX_RETRY_ATTEMPTS) {
                    Result.retry()
                } else {
                    Result.failure(workDataOf(KEY_ERROR to "HTTP $code"))
                }
            }

            val contentRange = conn.getHeaderField("Content-Range").orEmpty()
            val etag = conn.getHeaderField("ETag").orEmpty()
            val savedEtag = savedMeta.split('|').getOrNull(2).orEmpty()
            val etagCompatible = savedEtag.isEmpty() || etag.isEmpty() || savedEtag == etag
            val validResume = code == HttpURLConnection.HTTP_PARTIAL &&
                existingBytes > 0L &&
                contentRange.startsWith("bytes $existingBytes-") &&
                etagCompatible
            val contentLength = conn.contentLengthLong.coerceAtLeast(0L)
            val totalExpected = if (validResume) existingBytes + contentLength else contentLength
            var downloaded = if (validResume) existingBytes else 0L

            if (!validResume && part.exists()) {
                DownloadFileHelper.cleanupPart(part)
                partMeta.delete()
            }

            if (totalExpected > MAX_DOWNLOAD_BYTES) {
                conn.disconnect()
                DownloadFileHelper.cleanupPart(part)
                partMeta.delete()
                return@withContext Result.failure(workDataOf(KEY_ERROR to "Audio file exceeds size limit"))
            }

            runCatching { partMeta.writeText("${quality.name}|$totalExpected|$etag") }

            conn.inputStream.use { input ->
                FileOutputStream(part, validResume).use { output ->
                    val buffer = ByteArray(16 * 1024)
                    var lastReportedPct = -1
                    while (true) {
                        if (isStopped) {
                            conn.disconnect()
                            DownloadFileHelper.cleanupPart(part)
                            partMeta.delete()
                            return@withContext Result.failure(workDataOf(KEY_ERROR to "Cancelled"))
                        }
                        val read = input.read(buffer)
                        if (read <= 0) break
                        downloaded += read
                        if (downloaded > MAX_DOWNLOAD_BYTES) {
                            conn.disconnect()
                            DownloadFileHelper.cleanupPart(part)
                            partMeta.delete()
                            return@withContext Result.failure(workDataOf(KEY_ERROR to "Audio file exceeds size limit"))
                        }
                        output.write(buffer, 0, read)
                        if (totalExpected > 0L) {
                            val pct = ((downloaded * 100L) / totalExpected).toInt().coerceIn(0, 100)
                            if (pct != lastReportedPct) {
                                lastReportedPct = pct
                                setProgress(workDataOf(KEY_PROGRESS to pct))
                            }
                        }
                    }
                    output.flush()
                }
            }

            if (totalExpected > 0L && downloaded != totalExpected) {
                return@withContext if (runAttemptCount < MAX_RETRY_ATTEMPTS) {
                    Result.retry()
                } else {
                    DownloadFileHelper.cleanupPart(part)
                    partMeta.delete()
                    Result.failure(workDataOf(KEY_ERROR to "Incomplete download ($downloaded/$totalExpected)"))
                }
            }

            if (!DownloadFileHelper.finalizeAtomic(part, target)) {
                partMeta.delete()
                return@withContext Result.failure(workDataOf(KEY_ERROR to "Empty downloaded file"))
            }
            partMeta.delete()

            val db = appContainer.database
            db.trackDao().updateDownloadPath(
                trackId = trackId,
                path = target.absolutePath,
                mimeType = extracted.mimeType
            )
            runCatching {
                appContainer.userPreferences.addEstimatedDataBytes(target.length())
            }

            Result.success(workDataOf(KEY_OUTPUT_PATH to target.absolutePath))
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            // Keep .part file on transient IO failure so resume can continue; caller can cancel to wipe.
            if (runAttemptCount < MAX_RETRY_ATTEMPTS) {
                Result.retry()
            } else {
                Result.failure(workDataOf(KEY_ERROR to (t.message ?: "Download failed")))
            }
        } finally {
            conn?.disconnect()
        }
    }

    private fun openValidatedConnection(
        initialUrl: String,
        headers: Map<String, String>,
        rangeStart: Long,
        maxRedirects: Int = 5
    ): HttpURLConnection? {
        var currentUrl = initialUrl
        var hops = 0
        while (hops <= maxRedirects) {
            if (!MedioraBridge.isAllowedStreamUrl(currentUrl)) return null
            val conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                instanceFollowRedirects = false
                connectTimeout = 15_000
                readTimeout = 30_000
                if (hops == 0) {
                    headers.forEach { (k, v) -> setRequestProperty(k, v) }
                }
                if (rangeStart > 0L) {
                    setRequestProperty("Range", "bytes=$rangeStart-")
                }
            }
            conn.connect()
            val code = conn.responseCode
            if (code in 300..399) {
                val nextLocation = conn.getHeaderField("Location").orEmpty()
                conn.disconnect()
                if (nextLocation.isBlank()) return null
                currentUrl = URL(URL(currentUrl), nextLocation).toString()
                hops++
                continue
            }
            return conn
        }
        return null
    }

    companion object {
        private const val MAX_DOWNLOAD_BYTES = 200L * 1024L * 1024L
        private const val MAX_RETRY_ATTEMPTS = 3
        const val KEY_TRACK_ID = "track_id"
        const val KEY_PROGRESS = "progress"
        const val KEY_OUTPUT_PATH = "output_path"
        const val KEY_ERROR = "error"
    }
}
