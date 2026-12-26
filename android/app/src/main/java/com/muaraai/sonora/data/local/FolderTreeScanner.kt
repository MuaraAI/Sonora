package com.muaraai.sonora.data.local

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.DocumentsContract
import com.muaraai.sonora.data.db.TrackEntity
import com.muaraai.sonora.data.db.TrackSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest

/**
 * Recursively scans user-picked Storage Access Framework (SAF) folder trees
 * for offline audio files without needing broad storage permissions.
 */
class FolderTreeScanner(private val context: Context) {

    private val audioExtensions = setOf("mp3", "m4a", "opus", "flac", "wav", "ogg", "aac")

    suspend fun scanFolders(
        treeUriStrings: Set<String>,
        filter: LocalScanFilter = LocalScanFilter()
    ): List<TrackEntity> = withContext(Dispatchers.IO) {
        val results = mutableListOf<TrackEntity>()
        treeUriStrings.forEach { rawUri ->
            val treeUri = runCatching { Uri.parse(rawUri) }.getOrNull() ?: return@forEach
            val rootDocId = runCatching {
                DocumentsContract.getTreeDocumentId(treeUri)
            }.getOrNull() ?: return@forEach
            scanDirectory(treeUri, rootDocId, filter, results)
        }
        results.distinctBy { it.id }
    }

    private fun scanDirectory(
        treeUri: Uri,
        parentDocId: String,
        filter: LocalScanFilter,
        out: MutableList<TrackEntity>,
        depth: Int = 0
    ) {
        if (depth > MAX_DEPTH || out.size >= MAX_FILES) return
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocId)
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_SIZE
        )

        runCatching {
            context.contentResolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                val nameCol = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                val mimeCol = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_MIME_TYPE)
                val sizeCol = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_SIZE)

                while (cursor.moveToNext() && out.size < MAX_FILES) {
                    val docId = cursor.getString(idCol) ?: continue
                    val displayName = cursor.getString(nameCol).orEmpty()
                    val mime = cursor.getString(mimeCol).orEmpty()
                    val sizeBytes = if (sizeCol >= 0) cursor.getLong(sizeCol).coerceAtLeast(0L) else 0L

                    if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                        val decodedPath = Uri.decode(docId)
                        if (filter.shouldInclude(0L, 0L, "/$decodedPath/")) {
                            scanDirectory(treeUri, docId, filter, out, depth + 1)
                        }
                    } else if (isAudioFile(displayName, mime)) {
                        val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
                        val entity = buildTrackEntity(docUri, displayName, mime)
                        if (filter.shouldInclude(entity.durationMs, sizeBytes, Uri.decode(docId))) {
                            out += entity
                        }
                    }
                }
            }
        }
    }

    private fun isAudioFile(displayName: String, mime: String): Boolean {
        if (mime.startsWith("audio/", ignoreCase = true)) return true
        val ext = displayName.substringAfterLast('.', "").lowercase()
        return ext in audioExtensions
    }

    private fun buildTrackEntity(docUri: Uri, displayName: String, mime: String): TrackEntity {
        val fallbackTitle = displayName.substringBeforeLast('.').ifBlank { "Untitled" }
        var title = fallbackTitle
        var artist = "Local Folder"
        var album: String? = null
        var durationMs = 0L
        var artworkUri: String? = null
        val trackIdHash = stableHash(docUri.toString())

        val retriever = MediaMetadataRetriever()
        runCatching {
            retriever.setDataSource(context, docUri)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)
                ?.takeIf { it.isNotBlank() }?.let { title = it }
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)
                ?.takeIf { it.isNotBlank() && it != "<unknown>" }?.let { artist = it }
            album = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM)
                ?.takeIf { it.isNotBlank() }
            durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull()?.coerceAtLeast(0L) ?: 0L
            val artBytes = retriever.embeddedPicture
            if (artBytes != null && artBytes.isNotEmpty() && artBytes.size <= 2 * 1024 * 1024) {
                runCatching {
                    val artDir = File(context.cacheDir, "artworks")
                    if (!artDir.exists()) artDir.mkdirs()
                    val artFile = File(artDir, "$trackIdHash.jpg")
                    if (!artFile.exists()) {
                        val tmpFile = File(artDir, "$trackIdHash.jpg.tmp")
                        try {
                            tmpFile.writeBytes(artBytes)
                            if (!tmpFile.renameTo(artFile)) {
                                tmpFile.copyTo(artFile, overwrite = true)
                                tmpFile.delete()
                            }
                        } catch (t: Throwable) {
                            tmpFile.delete()
                            throw t
                        }
                    }
                    if (artFile.exists() && artFile.length() > 0L) {
                        artworkUri = Uri.fromFile(artFile).toString()
                    }
                }
            }
        }
        runCatching { retriever.release() }

        return TrackEntity(
            id = "saf:$trackIdHash",
            source = TrackSource.LOCAL,
            title = title,
            artist = artist,
            album = album,
            durationMs = durationMs,
            artworkUri = artworkUri,
            localUri = docUri.toString(),
            mimeType = mime.ifBlank { "audio/*" }
        )
    }

    private fun stableHash(value: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(value.toByteArray(Charsets.UTF_8))
        return digest.take(12).joinToString("") { "%02x".format(it) }
    }

    companion object {
        private const val MAX_DEPTH = 6
        private const val MAX_FILES = 5000
    }
}
