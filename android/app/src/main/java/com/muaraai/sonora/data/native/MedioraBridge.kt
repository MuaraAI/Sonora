package com.muaraai.sonora.data.native

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.net.URI

@Serializable
data class MedioraVersionPayload(
    val ok: Boolean,
    val bridge: String = "",
    @SerialName("mediora_version") val medioraVersion: String = "",
    val error: String = ""
)

@Serializable
data class YouTubeSearchItem(
    val id: String,
    val title: String,
    val author: String = "",
    @SerialName("duration_sec") val durationSec: Long = 0,
    @SerialName("thumbnail_url") val thumbnailUrl: String = ""
)

@Serializable
data class YouTubeSearchPayload(
    val ok: Boolean,
    val items: List<YouTubeSearchItem> = emptyList(),
    val error: String = ""
)

@Serializable
data class ExtractedAudio(
    val ok: Boolean,
    val id: String = "",
    val title: String = "",
    val author: String = "",
    @SerialName("duration_sec") val durationSec: Long = 0,
    @SerialName("thumbnail_url") val thumbnailUrl: String = "",
    @SerialName("stream_url") val streamUrl: String = "",
    @SerialName("format_id") val formatId: String = "",
    @SerialName("mime_type") val mimeType: String = "audio/mp4",
    val ext: String = "m4a",
    val bitrate: Long = 0,
    val headers: Map<String, String> = emptyMap(),
    val error: String = ""
)

object MedioraBridge {
    private val ALLOWED_STREAM_HOST_SUFFIXES = listOf(".googlevideo.com", "googlevideo.com", ".youtube.com", "youtube.com")
    private val ALLOWED_HEADER_KEYS = setOf("user-agent", "referer", "accept-language")

    private val json = Json {
        ignoreUnknownKeys = true
    }

    fun isAllowedStreamUrl(rawUrl: String): Boolean {
        val uri = runCatching { URI(rawUrl.trim()) }.getOrNull() ?: return false
        if (!uri.scheme.equals("https", ignoreCase = true)) return false
        if (!uri.rawUserInfo.isNullOrEmpty()) return false
        if (uri.port != -1 && uri.port != 443) return false
        val host = uri.host?.lowercase() ?: return false
        return ALLOWED_STREAM_HOST_SUFFIXES.any { suffix ->
            if (suffix.startsWith(".")) host.endsWith(suffix) else host == suffix
        }
    }

    fun sanitizeHeaders(headers: Map<String, String>): Map<String, String> {
        val clean = mutableMapOf<String, String>()
        headers.forEach { (key, value) ->
            val safeKey = key.trim().replace("\r", "").replace("\n", "")
            val safeVal = value.replace("\r", "").replace("\n", "")
            if (safeKey.lowercase() in ALLOWED_HEADER_KEYS && safeVal.isNotEmpty()) {
                clean[safeKey] = safeVal
            }
        }
        return clean
    }

    private val loaded: Boolean = runCatching {
        System.loadLibrary("mediora")
        System.loadLibrary("sonora_jni")
        true
    }.getOrDefault(false)

    private external fun nativeVersionJson(): String
    private external fun nativeSearchYouTubeJson(query: String, limit: Long): String
    private external fun nativeExtractAudioJson(urlOrId: String): String

    suspend fun getVersion(): Result<String> = withContext(Dispatchers.IO) {
        if (!loaded) {
            return@withContext Result.failure(IllegalStateException("Native library sonora_jni not loaded"))
        }
        runCatching {
            val payload = json.decodeFromString<MedioraVersionPayload>(nativeVersionJson())
            if (!payload.ok) {
                error(payload.error.ifBlank { "Mediora bridge unavailable" })
            }
            payload.medioraVersion
        }
    }

    suspend fun searchYouTube(
        query: String,
        limit: Int = 15
    ): Result<List<YouTubeSearchItem>> = withContext(Dispatchers.IO) {
        val clean = query.trim()
        if (clean.isEmpty()) {
            return@withContext Result.success(emptyList())
        }
        if (!loaded) {
            return@withContext Result.failure(IllegalStateException("Native library sonora_jni not loaded"))
        }
        runCatching {
            val payload = json.decodeFromString<YouTubeSearchPayload>(
                nativeSearchYouTubeJson(clean, limit.toLong())
            )
            if (!payload.ok) {
                error(payload.error.ifBlank { "YouTube search failed" })
            }
            payload.items
        }
    }

    suspend fun extractAudio(urlOrId: String): Result<ExtractedAudio> = withContext(Dispatchers.IO) {
        val clean = urlOrId.trim()
        if (clean.isEmpty()) {
            return@withContext Result.failure(IllegalArgumentException("Empty YouTube URL or video ID"))
        }
        if (!loaded) {
            return@withContext Result.failure(IllegalStateException("Native library sonora_jni not loaded"))
        }
        runCatching {
            val payload = json.decodeFromString<ExtractedAudio>(nativeExtractAudioJson(clean))
            if (!payload.ok || payload.streamUrl.isBlank()) {
                error(payload.error.ifBlank { "No audio stream found" })
            }
            if (!isAllowedStreamUrl(payload.streamUrl)) {
                error("Rejected unexpected stream URL host or scheme")
            }
            payload.copy(headers = sanitizeHeaders(payload.headers))
        }
    }
}
