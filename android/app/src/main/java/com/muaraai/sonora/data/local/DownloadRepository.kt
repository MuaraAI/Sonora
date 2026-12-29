package com.muaraai.sonora.data.local

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.workDataOf
import com.muaraai.sonora.data.db.TrackDao
import com.muaraai.sonora.domain.model.Track
import com.muaraai.sonora.domain.model.toEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import java.io.File

data class DownloadTaskProgress(
    val trackId: String,
    val state: WorkInfo.State,
    val percent: Int = -1,
    val error: String? = null
) {
    val isActive: Boolean
        get() = state == WorkInfo.State.ENQUEUED || state == WorkInfo.State.RUNNING
}

class DownloadRepository(
    private val context: Context,
    private val trackDao: TrackDao
) {
    private val downloadsDir: File
        get() = File(context.filesDir, "downloads").apply { mkdirs() }

    fun observeAllDownloads(): Flow<Map<String, DownloadTaskProgress>> {
        return WorkManager.getInstance(context)
            .getWorkInfosByTagFlow(TAG_ALL_DOWNLOADS)
            .map { infos ->
                val result = LinkedHashMap<String, DownloadTaskProgress>()
                for (info in infos) {
                    val trackId = info.tags
                        .firstOrNull { it.startsWith(TAG_TRACK_PREFIX) }
                        ?.removePrefix(TAG_TRACK_PREFIX)
                        ?: continue
                    val percent = info.progress.getInt(DownloadWorker.KEY_PROGRESS, -1)
                    val error = info.outputData.getString(DownloadWorker.KEY_ERROR)
                    val next = DownloadTaskProgress(
                        trackId = trackId,
                        state = info.state,
                        percent = if (percent in 0..100) percent else -1,
                        error = error
                    )
                    // Keep active work over older finished entries for the same trackId.
                    val existing = result[trackId]
                    if (existing == null || next.isActive || !existing.isActive) {
                        result[trackId] = next
                    }
                }
                result
            }
    }

    suspend fun enqueue(track: Track, wifiOnly: Boolean = false) = withContext(Dispatchers.IO) {
        val existing = trackDao.getById(track.id)
        val merged = if (existing != null) {
            track.toEntity(addedAt = existing.addedAt).copy(
                title = if (existing.hasCustomMetadata) existing.title else track.title,
                artist = if (existing.hasCustomMetadata) existing.artist else track.artist,
                album = if (existing.hasCustomMetadata) existing.album else (track.album ?: existing.album),
                artworkUri = if (existing.hasCustomMetadata) existing.artworkUri else (
                    track.artworkUri?.takeIf { it.isNotBlank() } ?: existing.artworkUri
                ),
                localUri = track.localUri?.takeIf { it.isNotBlank() } ?: existing.localUri,
                downloadedPath = existing.downloadedPath ?: track.downloadedPath,
                mimeType = existing.mimeType ?: track.mimeType,
                isLiked = existing.isLiked || track.isLiked,
                likedAt = existing.likedAt ?: track.likedAt,
                hasCustomMetadata = existing.hasCustomMetadata
            )
        } else {
            track.toEntity()
        }
        trackDao.upsert(merged)
        val request = OneTimeWorkRequestBuilder<DownloadWorker>()
            .setInputData(workDataOf(DownloadWorker.KEY_TRACK_ID to track.id))
            .setConstraints(
                Constraints.Builder()
                    .setRequiredNetworkType(
                        if (wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED
                    )
                    .build()
            )
            .addTag(TAG_ALL_DOWNLOADS)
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

    fun cancelAll() {
        WorkManager.getInstance(context).cancelAllWorkByTag(TAG_ALL_DOWNLOADS)
    }

    suspend fun deleteDownload(trackId: String) = withContext(Dispatchers.IO) {
        cancel(trackId)
        val existing = trackDao.getById(trackId)
        val path = existing?.downloadedPath
        if (!path.isNullOrBlank()) {
            val file = File(path)
            if (DownloadFileHelper.isInsideDirectory(file, downloadsDir)) {
                if (file.exists()) file.delete()
                val part = DownloadFileHelper.partFile(file)
                DownloadFileHelper.cleanupPart(part)
                File(part.parentFile, "${part.name}.meta").delete()
            }
        }
        trackDao.updateDownloadPath(trackId, null, null)
    }

    suspend fun totalDownloadedBytes(): Long = withContext(Dispatchers.IO) {
        DownloadFileHelper.directorySizeBytes(downloadsDir)
    }

    suspend fun clearAllDownloads() = withContext(Dispatchers.IO) {
        cancelAll()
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
    private fun workTagFor(trackId: String): String = "$TAG_TRACK_PREFIX$trackId"

    companion object {
        const val TAG_ALL_DOWNLOADS = "sonora_download"
        private const val TAG_TRACK_PREFIX = "dl:"
    }
}
