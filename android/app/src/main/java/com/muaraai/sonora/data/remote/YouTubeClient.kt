package com.muaraai.sonora.data.remote

import com.muaraai.sonora.data.native.ExtractedAudio
import com.muaraai.sonora.data.native.MedioraBridge
import com.muaraai.sonora.data.native.YouTubeSearchItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * Pure Android-native YouTube search and audio-stream client using Android's
 * built-in BoringSSL TLS stack (avoids Mora C99's libssl.so.1.1 / exit(1) trap).
 */
object YouTubeClient {
    private val json = Json { ignoreUnknownKeys = true }
    private const val WEB_USER_AGENT =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36"
    private const val ANDROID_VR_USER_AGENT =
        "com.google.android.apps.youtube.vr.oculus/1.56.21 (Linux; U; Android 12; en_US) gzip"

    suspend fun search(query: String, limit: Int = 15): Result<List<YouTubeSearchItem>> =
        withContext(Dispatchers.IO) {
            val clean = query.trim()
            if (clean.isEmpty()) return@withContext Result.success(emptyList())
            runCatching {
                val encoded = URLEncoder.encode(clean, "UTF-8")
                val url = "https://www.youtube.com/results?search_query=$encoded"
                val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 12_000
                    readTimeout = 12_000
                    setRequestProperty("User-Agent", WEB_USER_AGENT)
                    setRequestProperty("Accept-Language", "en-US,en;q=0.9,id;q=0.8")
                }
                conn.connect()
                val code = conn.responseCode
                if (code != HttpURLConnection.HTTP_OK) {
                    conn.disconnect()
                    error("YouTube search failed (HTTP $code)")
                }
                val html = conn.inputStream.bufferedReader().use { it.readText() }
                conn.disconnect()
                parseSearchResultsFromHtml(html, limit.coerceIn(1, 30))
            }
        }

    suspend fun extractAudio(videoIdOrUrl: String): Result<ExtractedAudio> =
        withContext(Dispatchers.IO) {
            val videoId = extractVideoId(videoIdOrUrl)
                ?: return@withContext Result.failure(IllegalArgumentException("Invalid YouTube ID or URL"))

            val clients = listOf(
                Triple("ANDROID_VR", "1.56.21", ANDROID_VR_USER_AGENT),
                Triple("IOS", "19.45.4", "com.google.ios.youtube/19.45.4 (iPhone16,2; U; CPU iOS 18_1_0 like Mac OS X)"),
                Triple("TVHTML5_SIMPLY_EMBEDDED_PLAYER", "2.0", WEB_USER_AGENT)
            )

            var lastError: Throwable? = null
            for ((clientName, clientVersion, userAgent) in clients) {
                val attempt = runCatching {
                    fetchInnerTubeAudio(videoId, clientName, clientVersion, userAgent)
                }
                attempt.onSuccess { audio ->
                    return@withContext Result.success(audio)
                }.onFailure { err ->
                    lastError = err
                }
            }
            Result.failure(lastError ?: IllegalStateException("No audio stream available"))
        }

    private fun fetchInnerTubeAudio(
        videoId: String,
        clientName: String,
        clientVersion: String,
        userAgent: String
    ): ExtractedAudio {
        val body = """
            {"videoId":"$videoId","context":{"client":{"clientName":"$clientName","clientVersion":"$clientVersion","hl":"en","gl":"US"}}}
        """.trimIndent()

        val conn = (URL("https://www.youtube.com/youtubei/v1/player?prettyPrint=false").openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            connectTimeout = 12_000
            readTimeout = 15_000
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("User-Agent", userAgent)
        }
        OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { writer ->
            writer.write(body)
            writer.flush()
        }

        val code = conn.responseCode
        if (code != HttpURLConnection.HTTP_OK) {
            conn.disconnect()
            error("InnerTube HTTP $code")
        }
        val responseText = conn.inputStream.bufferedReader().use { it.readText() }
        conn.disconnect()

        val root = json.parseToJsonElement(responseText).jsonObject
        val details = root["videoDetails"]?.jsonObject
        val title = details?.get("title")?.jsonPrimitive?.content ?: videoId
        val author = details?.get("author")?.jsonPrimitive?.content ?: "YouTube"
        val durationSec = details?.get("lengthSeconds")?.jsonPrimitive?.content?.toLongOrNull() ?: 0L
        val thumb = "https://i.ytimg.com/vi/$videoId/hqdefault.jpg"

        val adaptive = root["streamingData"]?.jsonObject?.get("adaptiveFormats")?.jsonArray
            ?: error("No adaptive formats")

        var bestM4a: JsonObject? = null
        var bestM4aScore = -1L
        var bestOther: JsonObject? = null
        var bestOtherScore = -1L

        for (item in adaptive) {
            val fmt = item.jsonObject
            val url = fmt["url"]?.jsonPrimitive?.content ?: continue
            if (!MedioraBridge.isAllowedStreamUrl(url)) continue
            val mime = fmt["mimeType"]?.jsonPrimitive?.content.orEmpty()
            if (!mime.startsWith("audio/")) continue

            val itag = fmt["itag"]?.jsonPrimitive?.longOrNull ?: 0L
            val bitrate = fmt["averageBitrate"]?.jsonPrimitive?.longOrNull
                ?: fmt["bitrate"]?.jsonPrimitive?.longOrNull ?: 0L
            val score = bitrate + if (itag == 140L) 1_000_000L else 0L

            if (mime.contains("mp4")) {
                if (score > bestM4aScore) {
                    bestM4a = fmt
                    bestM4aScore = score
                }
            } else if (score > bestOtherScore) {
                bestOther = fmt
                bestOtherScore = score
            }
        }

        val chosen = bestM4a ?: bestOther ?: error("No audio-only format found")
        val streamUrl = chosen["url"]?.jsonPrimitive?.content ?: error("Missing stream URL")
        val mimeRaw = chosen["mimeType"]?.jsonPrimitive?.content.orEmpty()
        val isWebm = mimeRaw.contains("webm") || mimeRaw.contains("opus")
        val ext = if (isWebm) "webm" else "m4a"
        val cleanMime = if (isWebm) "audio/webm" else "audio/mp4"
        val bitrate = chosen["averageBitrate"]?.jsonPrimitive?.longOrNull
            ?: chosen["bitrate"]?.jsonPrimitive?.longOrNull ?: 0L
        val formatId = chosen["itag"]?.jsonPrimitive?.content.orEmpty()

        return ExtractedAudio(
            ok = true,
            id = videoId,
            title = title,
            author = author,
            durationSec = durationSec,
            thumbnailUrl = thumb,
            streamUrl = streamUrl,
            formatId = formatId,
            mimeType = cleanMime,
            ext = ext,
            bitrate = bitrate,
            headers = mapOf("User-Agent" to userAgent)
        )
    }

    internal fun parseSearchResultsFromHtml(html: String, limit: Int): List<YouTubeSearchItem> {
        val seen = mutableSetOf<String>()
        val results = mutableListOf<YouTubeSearchItem>()
        val blocks = html.split("\"videoRenderer\":{\"videoId\":\"")
        val titleRegex = Regex("\"title\":\\{\"runs\":\\[\\{\"text\":\"([^\"]+)\"")
        val authorRegex = Regex("\"ownerText\":\\{\"runs\":\\[\\{\"text\":\"([^\"]+)\"")
        val durRegex = Regex("\"lengthText\":\\{[^}]*\"simpleText\":\"([0-9:]+)\"")
        val idRegex = Regex("^[A-Za-z0-9_-]{11}$")

        for (i in 1 until blocks.size) {
            if (results.size >= limit) break
            val block = blocks[i]
            if (block.length < 11) continue
            val vid = block.substring(0, 11)
            if (!idRegex.matches(vid) || !seen.add(vid)) continue

            val title = titleRegex.find(block)?.groupValues?.getOrNull(1)
                ?.let(::unescapeJsonBasic) ?: vid
            val author = authorRegex.find(block)?.groupValues?.getOrNull(1)
                ?.let(::unescapeJsonBasic) ?: "YouTube"
            val durText = durRegex.find(block)?.groupValues?.getOrNull(1).orEmpty()
            val durationSec = parseDurationToSec(durText)

            results += YouTubeSearchItem(
                id = vid,
                title = title,
                author = author,
                durationSec = durationSec,
                thumbnailUrl = "https://i.ytimg.com/vi/$vid/hqdefault.jpg"
            )
        }
        return results
    }

    private fun extractVideoId(input: String): String? {
        val trimmed = input.trim()
        val idRegex = Regex("^[A-Za-z0-9_-]{11}$")
        if (idRegex.matches(trimmed)) return trimmed
        val urlRegex = Regex("(?:youtube\\.com/watch\\?(?:[^#]*&)?v=|youtu\\.be/|youtube\\.com/(?:shorts|embed|live)/)([A-Za-z0-9_-]{11})")
        return urlRegex.find(trimmed)?.groupValues?.getOrNull(1)
    }

    private fun parseDurationToSec(text: String): Long {
        val parts = text.trim().split(":").mapNotNull { it.toLongOrNull() }
        return when (parts.size) {
            2 -> parts[0] * 60L + parts[1]
            3 -> parts[0] * 3600L + parts[1] * 60L + parts[2]
            else -> 0L
        }
    }

    private fun unescapeJsonBasic(raw: String): String {
        return raw
            .replace("\\u0026", "&")
            .replace("\\\"", "\"")
            .replace("\\\\", "\\")
    }
}
