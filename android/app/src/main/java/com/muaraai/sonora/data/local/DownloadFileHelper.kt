package com.muaraai.sonora.data.local

import java.io.File

object DownloadFileHelper {
    fun sanitizeId(rawId: String): String {
        return rawId
            .removePrefix("yt:")
            .replace(Regex("[^A-Za-z0-9_-]"), "_")
            .ifBlank { "track" }
    }

    fun targetFile(downloadsDir: File, videoId: String, ext: String): File {
        val safeId = sanitizeId(videoId)
        val safeExt = ext.lowercase().replace(Regex("[^a-z0-9]"), "").ifBlank { "m4a" }
        return File(downloadsDir, "$safeId.$safeExt")
    }

    fun partFile(target: File): File = File(target.parentFile, "${target.name}.part")

    fun finalizeAtomic(part: File, target: File): Boolean {
        if (!part.exists() || part.length() <= 0L) {
            part.delete()
            return false
        }
        if (target.exists()) {
            target.delete()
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
