package com.muaraai.sonora.data.local

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.muaraai.sonora.SonoraApp
import com.muaraai.sonora.data.native.MedioraBridge
import kotlinx.coroutines.Dispatchers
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

        val extracted = MedioraBridge.extractAudio(videoId).getOrElse { err ->
            return@withContext Result.failure(workDataOf(KEY_ERROR to (err.message ?: "Extract failed")))
        }

        val downloadsDir = File(applicationContext.filesDir, "downloads").apply { mkdirs() }
        val target = DownloadFileHelper.targetFile(downloadsDir, videoId, extracted.ext)
        val part = DownloadFileHelper.partFile(target)

        try {
            val existingBytes = if (part.exists()) part.length() else 0L
            val conn = (URL(extracted.streamUrl).openConnection() as HttpURLConnection).apply {
                connectTimeout = 15_000
                readTimeout = 30_000
                extracted.headers.forEach { (k, v) -> setRequestProperty(k, v) }
                if (existingBytes > 0L) {
                    setRequestProperty("Range", "bytes=$existingBytes-")
                }
            }

            conn.connect()
            val code = conn.responseCode
            if (code != HttpURLConnection.HTTP_OK && code != HttpURLConnection.HTTP_PARTIAL) {
                conn.disconnect()
                DownloadFileHelper.cleanupPart(part)
                return@withContext Result.failure(workDataOf(KEY_ERROR to "HTTP $code"))
            }

            val append = code == HttpURLConnection.HTTP_PARTIAL && existingBytes > 0L
            val contentLength = conn.contentLengthLong.coerceAtLeast(0L)
            val totalExpected = if (append) existingBytes + contentLength else contentLength
            var downloaded = if (append) existingBytes else 0L

            conn.inputStream.use { input ->
                FileOutputStream(part, append).use { output ->
                    val buffer = ByteArray(16 * 1024)
                    while (true) {
                        if (isStopped) {
                            conn.disconnect()
                            DownloadFileHelper.cleanupPart(part)
                            return@withContext Result.failure(workDataOf(KEY_ERROR to "Cancelled"))
                        }
                        val read = input.read(buffer)
                        if (read <= 0) break
                        output.write(buffer, 0, read)
                        downloaded += read
                        if (totalExpected > 0L) {
                            val pct = ((downloaded * 100L) / totalExpected).toInt().coerceIn(0, 100)
                            setProgress(workDataOf(KEY_PROGRESS to pct))
                        }
                    }
                    output.flush()
                }
            }
            conn.disconnect()

            if (!DownloadFileHelper.finalizeAtomic(part, target)) {
                return@withContext Result.failure(workDataOf(KEY_ERROR to "Empty downloaded file"))
            }

            val db = (applicationContext as SonoraApp).container.database
            db.trackDao().updateDownloadPath(
                trackId = trackId,
                path = target.absolutePath,
                mimeType = extracted.mimeType
            )

            Result.success(workDataOf(KEY_OUTPUT_PATH to target.absolutePath))
        } catch (t: Throwable) {
            DownloadFileHelper.cleanupPart(part)
            Result.failure(workDataOf(KEY_ERROR to (t.message ?: "Download failed")))
        }
    }

    companion object {
        const val KEY_TRACK_ID = "track_id"
        const val KEY_PROGRESS = "progress"
        const val KEY_OUTPUT_PATH = "output_path"
        const val KEY_ERROR = "error"
    }
}
