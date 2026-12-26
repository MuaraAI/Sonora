package com.muaraai.sonora.data.local

data class LocalScanFilter(
    val minDurationSec: Int = 60,
    val minSizeKb: Int = 100,
    val excludedFolderTokens: Set<String> = emptySet()
) {
    val minDurationMs: Long get() = minDurationSec.coerceAtLeast(0) * 1000L
    val minSizeBytes: Long get() = minSizeKb.coerceAtLeast(0) * 1024L

    fun shouldInclude(
        durationMs: Long,
        sizeBytes: Long,
        pathOrUri: String
    ): Boolean {
        if (minDurationMs > 0L && durationMs in 1 until minDurationMs) return false
        if (minSizeBytes > 0L && sizeBytes in 1 until minSizeBytes) return false
        val normalized = pathOrUri.lowercase()
        if (DEFAULT_NON_MUSIC_SEGMENTS.any { normalized.contains(it) }) return false
        if (excludedFolderTokens.any { token ->
                token.isNotBlank() && normalized.contains(token.lowercase())
            }
        ) {
            return false
        }
        return true
    }

    companion object {
        val DEFAULT_NON_MUSIC_SEGMENTS = listOf(
            "whatsapp voice notes",
            "whatsapp audio",
            "/notifications/",
            "/ringtones/",
            "/alarms/",
            "/call recordings/",
            "/voice recorder/",
            "/.thumbnails/"
        )

        fun tokenFromTreeUri(treeUriString: String): String {
            return runCatching {
                val decoded = java.net.URLDecoder.decode(treeUriString, "UTF-8")
                decoded.substringAfterLast(':').trim('/').lowercase()
            }.getOrDefault("")
        }
    }
}
