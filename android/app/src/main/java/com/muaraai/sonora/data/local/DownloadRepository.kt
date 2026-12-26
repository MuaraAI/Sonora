package com.muaraai.sonora.data.local

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.muaraai.sonora.data.db.TrackDao
import com.muaraai.sonora.domain.model.Track
import com.muaraai.sonora.domain.model.toEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

class DownloadRepository(
    private val context: Context,
    private val trackDao: TrackDao
) {
    private val downloadsDir: File
        get() = File(context.filesDir, "downloads").apply { mkdirs() }

    suspend fun enqueue(track: Track) = withContext(Dispatchers.IO) {
        trackDao.upsert(track.toEntity())
        val request = OneTimeWorkRequestBuilder<DownloadWorker>()
            .setInputData(workDataOf(DownloadWorker.KEY_TRACK_ID to track.id))
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(NetworkType.CONNECTED)
                    .build()
            )
            .addTag(workTagFor(track.id))
            .build()

        WorkManager.getInstance(context).enqueueUniqueWork(
            uniqueNameFor(track.id),
            ExistingWorkPolicy.KEEP,
            request
        )
    }

    fun cancel(trackId: String) {
        WorkManager.getInstance(context).cancelUniqueWork(uniqueNameFor(trackId))
    }

    suspend fun deleteDownload(trackId: String) = withContext(Dispatchers.IO) {
        val existing = trackDao.getById(trackId)
        val path = existing?.downloadedPath
        if (!path.isNullOrBlank()) {
            val file = File(path)
            if (DownloadFileHelper.isInsideDirectory(file, downloadsDir)) {
                if (file.exists()) file.delete()
                DownloadFileHelper.cleanupPart(DownloadFileHelper.partFile(file))
            }
        }
        trackDao.updateDownloadPath(trackId, null, null)
    }

    suspend fun totalDownloadedBytes(): Long = withContext(Dispatchers.IO) {
        DownloadFileHelper.directorySizeBytes(downloadsDir)
    }

    suspend fun clearAllDownloads() = withContext(Dispatchers.IO) {
        if (downloadsDir.exists()) {
            downloadsDir.listFiles()?.forEach { file ->
                if (DownloadFileHelper.isInsideDirectory(file, downloadsDir)) {
                    file.delete()
                }
            }
        }
        trackDao.clearAllDownloadPaths()
    }

    private fun uniqueNameFor(trackId: String): String = "sonora_dl_$trackId"
    private fun workTagFor(trackId: String): String = "dl:$trackId"
}
