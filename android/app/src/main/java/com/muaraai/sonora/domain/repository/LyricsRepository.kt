package com.muaraai.sonora.domain.repository

import com.muaraai.sonora.domain.LrcParser
import com.muaraai.sonora.domain.LyricLine
import com.muaraai.sonora.domain.model.Track
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.concurrent.ConcurrentHashMap

@Serializable
private data class LrcLibResponse(
    @SerialName("syncedLyrics") val syncedLyrics: String? = null,
    @SerialName("plainLyrics") val plainLyrics: String? = null
)

data class LyricsResult(
    val source: String,
    val lines: List<LyricLine>,
    val isSynced: Boolean
)

class LyricsRepository {
    private val json = Json { ignoreUnknownKeys = true }
    private val cache = ConcurrentHashMap<String, LyricsResult>()

    suspend fun fetchLyrics(track: Track): Result<LyricsResult?> = withContext(Dispatchers.IO) {
        cache[track.id]?.let { return@withContext Result.success(it) }

        runCatching {
            val encodedTitle = URLEncoder.encode(track.title.trim(), "UTF-8")
            val encodedArtist = URLEncoder.encode(track.artist.trim(), "UTF-8")
            val durationParam = if (track.durationMs > 0L) {
                "&duration=${track.durationMs / 1000L}"
            } else {
                ""
            }
            val url = "https://lrclib.net/api/get?track_name=$encodedTitle&artist_name=$encodedArtist$durationParam"

            val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                instanceFollowRedirects = false
                connectTimeout = 8_000
                readTimeout = 8_000
                setRequestProperty("User-Agent", "Sonora-Android/0.0.7 (https://github.com/MuaraAI/Sonora)")
            }
            val body = try {
                conn.connect()
                val code = conn.responseCode
                if (code == HttpURLConnection.HTTP_NOT_FOUND) {
                    return@runCatching null
                }
                if (code != HttpURLConnection.HTTP_OK) {
                    error("HTTP $code")
                }
                val out = ByteArrayOutputStream()
                conn.inputStream.use { input ->
                    val buf = ByteArray(8 * 1024)
                    var total = 0
                    while (true) {
                        val n = input.read(buf)
                        if (n <= 0) break
                        total += n
                        if (total > 512 * 1024) error("Lyrics response exceeds size limit")
                        out.write(buf, 0, n)
                    }
                }
                out.toString(Charsets.UTF_8.name())
            } finally {
                conn.disconnect()
            }

            val payload = json.decodeFromString<LrcLibResponse>(body)
            val syncedRaw = payload.syncedLyrics?.takeIf { it.isNotBlank() }
            val plainRaw = payload.plainLyrics?.takeIf { it.isNotBlank() }

            val result = when {
                syncedRaw != null -> LyricsResult(
                    source = "LRCLIB · Synced",
                    lines = LrcParser.parse(syncedRaw),
                    isSynced = true
                )
                plainRaw != null -> LyricsResult(
                    source = "LRCLIB · Plain",
                    lines = LrcParser.parse(plainRaw),
                    isSynced = false
                )
                else -> null
            }
            if (result != null) {
                cache[track.id] = result
            }
            result
        }
    }
}
