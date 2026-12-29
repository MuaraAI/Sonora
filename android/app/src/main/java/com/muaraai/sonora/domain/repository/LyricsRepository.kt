package com.muaraai.sonora.domain.repository

import com.muaraai.sonora.data.db.CachedLyricsEntity
import com.muaraai.sonora.data.db.LyricsDao
import com.muaraai.sonora.data.db.TrackSource
import com.muaraai.sonora.data.remote.YouTubeClient
import com.muaraai.sonora.domain.LrcParser
import com.muaraai.sonora.domain.LyricLine
import com.muaraai.sonora.domain.model.Track
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlin.coroutines.coroutineContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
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

@Serializable
private data class CachedLyricLineDto(
    val t: Long? = null,
    val x: String
)

class LyricsRepository(
    private val lyricsDao: LyricsDao? = null
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val cache = ConcurrentHashMap<String, LyricsResult>()
    private val noiseRegex = Regex(
        "\\((?:official|lyric|lyrics|music video|audio|mv|visualizer|hd|4k)[^)]*\\)|" +
            "\\[(?:official|lyric|lyrics|music video|audio|mv|visualizer|hd|4k)[^]]*\\]",
        RegexOption.IGNORE_CASE
    )

    suspend fun fetchLyrics(track: Track): Result<LyricsResult?> = withContext(Dispatchers.IO) {
        cache[track.id]?.let { return@withContext Result.success(it) }

        lyricsDao?.let { dao ->
            runCatching { dao.getByTrackId(track.id) }.getOrNull()?.let { entity ->
                val restored = if (entity.linesJson.length <= MAX_LYRICS_CACHE_CHARS) {
                    runCatching {
                        json.decodeFromString<List<CachedLyricLineDto>>(entity.linesJson)
                            .map { LyricLine(timestampMs = it.t, text = it.x) }
                    }.getOrNull()
                } else {
                    null
                }
                if (!restored.isNullOrEmpty()) {
                    val cached = LyricsResult(
                        source = entity.source,
                        lines = restored,
                        isSynced = entity.isSynced
                    )
                    cache[track.id] = cached
                    return@withContext Result.success(cached)
                } else {
                    runCatching { dao.deleteByTrackId(track.id) }
                }
            }
        }

        try {
            val cleanTitle = track.title.replace(noiseRegex, "").trim().ifBlank { track.title.trim() }
            val cleanArtist = track.artist.replace(" - Topic", "", ignoreCase = true).trim()

            coroutineContext.ensureActive()
            val exact = fetchExact(cleanTitle, cleanArtist, track.durationMs)
            coroutineContext.ensureActive()
            val fromLrclib = exact ?: fetchSearchFallback("$cleanTitle $cleanArtist".trim())
            coroutineContext.ensureActive()
            val result = fromLrclib ?: if (track.source == TrackSource.YOUTUBE) {
                YouTubeClient.fetchOfficialLyrics(track.id.removePrefix("yt:"))
                    ?.let { LrcParser.parse(it) }
                    ?.takeIf { it.isNotEmpty() }
                    ?.let {
                        LyricsResult(
                            source = "YouTube Music · Plain",
                            lines = it,
                            isSynced = false
                        )
                    }
            } else {
                null
            }
            if (result != null) {
                cache[track.id] = result
                lyricsDao?.let { dao ->
                    runCatching {
                        val payload = json.encodeToString(
                            result.lines.map { CachedLyricLineDto(t = it.timestampMs, x = it.text) }
                        )
                        if (payload.length <= MAX_LYRICS_CACHE_CHARS) {
                            dao.upsert(
                                CachedLyricsEntity(
                                    trackId = track.id,
                                    source = result.source,
                                    isSynced = result.isSynced,
                                    linesJson = payload
                                )
                            )
                        }
                    }
                }
            }
            Result.success(result)
        } catch (ce: CancellationException) {
            throw ce
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    private fun fetchExact(title: String, artist: String, durationMs: Long): LyricsResult? {
        val encodedTitle = URLEncoder.encode(title, "UTF-8")
        val encodedArtist = URLEncoder.encode(artist, "UTF-8")
        val durationParam = if (durationMs > 0L) "&duration=${durationMs / 1000L}" else ""
        val url = "https://lrclib.net/api/get?track_name=$encodedTitle&artist_name=$encodedArtist$durationParam"
        val body = httpGetBounded(url) ?: return null
        val payload = runCatching { json.decodeFromString<LrcLibResponse>(body) }.getOrNull() ?: return null
        return toLyricsResult(payload)
    }

    private fun fetchSearchFallback(query: String): LyricsResult? {
        if (query.isBlank()) return null
        val encoded = URLEncoder.encode(query, "UTF-8")
        val url = "https://lrclib.net/api/search?q=$encoded"
        val body = httpGetBounded(url) ?: return null
        val candidates = runCatching { json.decodeFromString<List<LrcLibResponse>>(body) }.getOrNull() ?: return null
        val best = candidates.firstOrNull { !it.syncedLyrics.isNullOrBlank() }
            ?: candidates.firstOrNull { !it.plainLyrics.isNullOrBlank() }
            ?: return null
        return toLyricsResult(best)
    }

    private fun toLyricsResult(payload: LrcLibResponse): LyricsResult? {
        val syncedLines = payload.syncedLyrics
            ?.takeIf { it.isNotBlank() }
            ?.let { LrcParser.parse(it) }
            ?.takeIf { it.isNotEmpty() }
        val plainLines = payload.plainLyrics
            ?.takeIf { it.isNotBlank() }
            ?.let { LrcParser.parse(it) }
            ?.takeIf { it.isNotEmpty() }
        return when {
            syncedLines != null -> LyricsResult(
                source = "LRCLIB · Synced",
                lines = syncedLines,
                isSynced = true
            )
            plainLines != null -> LyricsResult(
                source = "LRCLIB · Plain",
                lines = plainLines,
                isSynced = false
            )
            else -> null
        }
    }

    private fun httpGetBounded(url: String): String? {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            instanceFollowRedirects = false
            connectTimeout = 8_000
            readTimeout = 8_000
            setRequestProperty("User-Agent", "Sonora-Android/${com.muaraai.sonora.BuildConfig.VERSION_NAME} (https://github.com/MuaraAI/Sonora)")
        }
        return try {
            conn.connect()
            val code = conn.responseCode
            if (code == HttpURLConnection.HTTP_NOT_FOUND) return null
            if (code != HttpURLConnection.HTTP_OK) return null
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
    }

    companion object {
        private const val MAX_LYRICS_CACHE_CHARS = 512 * 1024
    }
}
