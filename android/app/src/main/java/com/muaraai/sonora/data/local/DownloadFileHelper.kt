package com.muaraai.sonora.data.local

import java.io.File

object DownloadFileHelper {
    private val ALLOWED_EXTENSIONS = setOf("m4a", "mp4", "webm", "opus", "ogg", "mp3")

    fun sanitizeId(rawId: String): String {
        return rawId
            .removePrefix("yt:")
            .replace(Regex("[^A-Za-z0-9_-]"), "_")
            .ifBlank { "track" }
    }

    fun targetFile(downloadsDir: File, videoId: String, ext: String): File {
        val safeId = sanitizeId(videoId)
        val normalizedExt = ext.lowercase().replace(Regex("[^a-z0-9]"), "")
        val safeExt = if (normalizedExt in ALLOWED_EXTENSIONS) normalizedExt else "m4a"
        return File(downloadsDir, "$safeId.$safeExt")
    }

    fun partFile(target: File): File = File(target.parentFile, "${target.name}.part")

    fun isInsideDirectory(file: File, baseDir: File): Boolean {
        return runCatching {
            file.canonicalFile.parentFile == baseDir.canonicalFile
        }.getOrDefault(false)
    }

    fun finalizeAtomic(part: File, target: File): Boolean {
        if (!part.exists() || part.length() <= 0L) {
            part.delete()
            return false
        }
        val renamed = part.renameTo(target)
        if (!renamed) {
            part.copyTo(target, overwrite = true)
            part.delete()
        }
        return target.exists() && target.length() > 0L
    }

    fun cleanupPart(part: File) {
        if (part.exists()) {
            part.delete()
        }
    }

    fun directorySizeBytes(dir: File): Long {
        if (!dir.exists() || !dir.isDirectory) return 0L
        return dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
    }
}
