package com.muaraai.sonora.data.remote

import android.util.Log
import com.muaraai.sonora.data.native.ExtractedAudio
import com.muaraai.sonora.data.native.MedioraBridge
import com.muaraai.sonora.data.native.YouTubeSearchItem
import com.muaraai.sonora.data.prefs.AudioQuality
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.coroutineContext

/**
 * Pure Android-native YouTube search and audio-stream client using Android's
 * built-in BoringSSL TLS stack (avoids Mora C99's libssl.so.1.1 / exit(1) trap).
 */
object YouTubeClient {
    private const val TAG = "SonoraYT"
    private val json = Json { ignoreUnknownKeys = true }
    private const val MAX_SEARCH_HTML_BYTES = 4 * 1024 * 1024
    private const val MAX_INNERTUBE_JSON_BYTES = 2 * 1024 * 1024
    private val _artistAvatars = MutableStateFlow<Map<String, String>>(emptyMap())
    val artistAvatars: StateFlow<Map<String, String>> = _artistAvatars.asStateFlow()
    private var avatarCacheFile: File? = null
    private const val VISITOR_DATA_TTL_MS = 10 * 60 * 1000L

    fun loadAvatarCache(filesDir: File) {
        val file = File(filesDir, "artist_avatars.json")
        avatarCacheFile = file
        if (!file.exists()) return
        runCatching {
            val raw = file.readText()
            if (raw.length > 64 * 1024) return
            val obj = json.parseToJsonElement(raw).jsonObject
            val loaded = LinkedHashMap<String, String>()
            obj.forEach { (k, v) ->
                val url = v.jsonPrimitive.content
                if (isAllowedAvatarUrl(url) && loaded.size < 100) {
                    loaded[k] = url
                }
            }
            if (loaded.isNotEmpty()) {
                _artistAvatars.update { current -> loaded + current }
            }
        }
    }

    private fun isAllowedAvatarUrl(url: String): Boolean =
        url.startsWith("https://yt3.ggpht.com/") || url.startsWith("https://yt3.googleusercontent.com/")

    private fun saveAvatarCache(map: Map<String, String>) {
        val file = avatarCacheFile ?: return
        runCatching {
            val obj = buildJsonObject {
                map.forEach { (k, v) -> put(k, v) }
            }
            val tmp = File(file.parentFile, "${file.name}.tmp")
            tmp.writeText(obj.toString())
            if (!tmp.renameTo(file)) {
                tmp.copyTo(file, overwrite = true)
                tmp.delete()
            }
        }
    }

    private const val WEB_USER_AGENT =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"

    private data class InnerTubeClientSpec(
        val name: String,
        val clientNumber: String,
        val version: String,
        val userAgent: String,
        val androidSdkVersion: Int? = null,
        val deviceMake: String? = null,
        val deviceModel: String? = null,
        val osName: String? = null,
        val osVersion: String? = null
    )

    private val PLAYER_CLIENTS = listOf(
        InnerTubeClientSpec(
            name = "VISIONOS",
            clientNumber = "101",
            version = "1.02",
            userAgent = "Mozilla/5.0 (Macintosh; Intel Mac OS X 15_7_3) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/26.0 Safari/605.1.15",
            deviceMake = "Apple",
            deviceModel = "RealityDevice17,1",
            osName = "visionOS",
            osVersion = "26.5.23O471"
        ),
        InnerTubeClientSpec(
            name = "IOS",
            clientNumber = "5",
            version = "20.10.4",
            userAgent = "com.google.ios.youtube/20.10.4 (iPhone16,2; U; CPU iOS 18_3_2 like Mac OS X)",
            deviceMake = "Apple",
            deviceModel = "iPhone16,2",
            osName = "iPhone",
            osVersion = "18.3.2.22D82"
        ),
        InnerTubeClientSpec(
            name = "ANDROID",
            clientNumber = "3",
            version = "20.10.38",
            userAgent = "com.google.android.youtube/20.10.38 (Linux; U; Android 14) gzip",
            androidSdkVersion = 34,
            osName = "Android",
            osVersion = "14"
        ),
        InnerTubeClientSpec(
            name = "ANDROID_VR",
            clientNumber = "28",
            version = "1.65.10",
            userAgent = "com.google.android.apps.youtube.vr.oculus/1.65.10 (Linux; U; Android 12L; eureka-user) gzip",
            androidSdkVersion = 32,
            deviceMake = "Oculus",
            deviceModel = "Quest 3",
            osName = "Android",
            osVersion = "12L"
        )
    )

    @Volatile
    private var cachedVisitorData: String = ""

    @Volatile
    private var cachedVisitorDataAtMs: Long = 0L

    @Volatile
    private var lastVisitorFetchFailAtMs: Long = 0L

    @Volatile
    private var extractionCooldownUntilMs: Long = 0L

    @Volatile
    private var extractionCooldownCount: Int = 0

    @Volatile
    private var serverClockOffsetMs: Long = 0L

    private data class HlsFallback(
        val url: String,
        val userAgent: String
    )

    private val clientFailUntilMs = ConcurrentHashMap<String, Long>()
    private val clientFailCounts = ConcurrentHashMap<String, Int>()
    private val lastClientByVideoId = ConcurrentHashMap<String, String>()
    private val lastHlsByVideoId = ConcurrentHashMap<String, HlsFallback>()
    private const val CLIENT_COOLDOWN_MS = 5 * 60 * 1000L

    fun getHlsFallback(videoIdOrUrl: String): Pair<String, String>? {
        val videoId = extractVideoId(videoIdOrUrl) ?: return null
        val fallback = lastHlsByVideoId[videoId] ?: return null
        return fallback.url to fallback.userAgent
    }

    internal fun parseHlsManifestUrl(responseText: String): String? {
        if (responseText.isBlank()) return null
        return runCatching {
            val root = json.parseToJsonElement(responseText).jsonObject
            val raw = root["streamingData"]?.jsonObject?.get("hlsManifestUrl")?.jsonPrimitive?.content
                ?.trim().orEmpty()
            raw.takeIf { it.isNotEmpty() && MedioraBridge.isAllowedStreamUrl(it) }
        }.getOrNull()
    }

    fun reportStreamUrlFailed(videoIdOrUrl: String): String? {
        val videoId = extractVideoId(videoIdOrUrl) ?: return null
        val clientName = lastClientByVideoId.remove(videoId) ?: return null
        clientFailUntilMs[clientName] = System.currentTimeMillis() + CLIENT_COOLDOWN_MS
        runCatching { Log.w(TAG, "Stream URL rejected for $videoId; cooling down $clientName") }
        return clientName
    }

    private val visitorLock = Any()
    private val visitorRegex = Regex("\"visitorData\":\"([^\"]+)\"")

    private fun currentLocaleHl(): String {
        val lang = Locale.getDefault().language
        return lang.takeIf { it.length in 2..3 && it.all(Char::isLetter) }?.lowercase() ?: "en"
    }

    private fun currentLocaleGl(): String {
        val country = Locale.getDefault().country
        return country.takeIf { it.length == 2 && it.all(Char::isLetter) }?.uppercase() ?: "US"
    }

    private val expireRegex = Regex("[?&]expire=(\\d+)")

    fun parseStreamExpiryMs(streamUrl: String): Long? {
        val match = expireRegex.find(streamUrl) ?: return null
        val epochSec = match.groupValues[1].toLongOrNull() ?: return null
        if (epochSec !in 1_000_000_000L..4_000_000_000L) return null
        return epochSec * 1000L - serverClockOffsetMs
    }

    suspend fun search(query: String, limit: Int = 15): Result<List<YouTubeSearchItem>> =
        withContext(Dispatchers.IO) {
            val clean = query.trim()
            if (clean.isEmpty()) return@withContext Result.success(emptyList())
            val safeLimit = limit.coerceIn(1, 30)
            coroutineContext.ensureActive()

            // Try YouTube Music WEB_REMIX first (clean songs, HD square covers, no HTML scraping).
            try {
                val ytmResults = searchMusicWebRemix(clean, safeLimit)
                if (ytmResults.isNotEmpty()) {
                    return@withContext Result.success(ytmResults)
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (err: Throwable) {
                runCatching { Log.w(TAG, "WEB_REMIX search fallback: ${err.message}") }
            }

            coroutineContext.ensureActive()
            try {
                val encoded = URLEncoder.encode(clean, "UTF-8")
                val url = "https://www.youtube.com/results?search_query=$encoded"
                val html = fetchSearchHtml(url)
                captureVisitorData(html)
                coroutineContext.ensureActive()
                Result.success(parseSearchResultsFromHtml(html, safeLimit))
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                Result.failure(t)
            }
        }

    suspend fun fetchRelatedTracks(videoId: String, limit: Int = 12): Result<List<YouTubeSearchItem>> =
        withContext(Dispatchers.IO) {
            val cleanId = extractVideoId(videoId)
                ?: return@withContext Result.failure(IllegalArgumentException("Invalid YouTube ID"))
            coroutineContext.ensureActive()
            try {
                val body = buildJsonObject {
                    put("videoId", cleanId)
                    put("playlistId", "RDAMVM$cleanId")
                    put("isAudioOnly", true)
                    putJsonObject("context") {
                        putJsonObject("client") {
                            put("clientName", "WEB_REMIX")
                            put("clientVersion", YTM_CLIENT_VERSION)
                            put("hl", currentLocaleHl())
                            put("gl", currentLocaleGl())
                        }
                    }
                }.toString()
                val responseText = postWebRemix("https://music.youtube.com/youtubei/v1/next?prettyPrint=false", body)
                Result.success(parseRelatedFromWebRemix(responseText, cleanId, limit.coerceIn(1, 25)))
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                Result.failure(t)
            }
        }

    suspend fun fetchSearchSuggestions(query: String, limit: Int = 8): List<String> =
        withContext(Dispatchers.IO) {
            val clean = query.trim()
            if (clean.length < 2) return@withContext emptyList()
            coroutineContext.ensureActive()
            try {
                val body = buildJsonObject {
                    put("input", clean)
                    putJsonObject("context") {
                        putJsonObject("client") {
                            put("clientName", "WEB_REMIX")
                            put("clientVersion", YTM_CLIENT_VERSION)
                            put("hl", currentLocaleHl())
                            put("gl", currentLocaleGl())
                        }
                    }
                }.toString()
                val responseText = postWebRemix(
                    "https://music.youtube.com/youtubei/v1/music/get_search_suggestions?prettyPrint=false",
                    body
                )
                parseSearchSuggestionsJson(responseText, limit.coerceIn(1, 12))
            } catch (ce: CancellationException) {
                throw ce
            } catch (_: Throwable) {
                emptyList()
            }
        }

    internal fun parseSearchSuggestionsJson(responseText: String, limit: Int = 8): List<String> {
        if (responseText.isBlank()) return emptyList()
        return runCatching {
            val root = json.parseToJsonElement(responseText).jsonObject
            val contents = root["contents"]?.jsonArray ?: return@runCatching emptyList()
            val out = LinkedHashSet<String>()
            for (section in contents) {
                val sectionContents = section.jsonObject["searchSuggestionsSectionRenderer"]
                    ?.jsonObject?.get("contents")?.jsonArray ?: continue
                for (item in sectionContents) {
                    if (out.size >= limit) break
                    val renderer = item.jsonObject["searchSuggestionRenderer"]?.jsonObject ?: continue
                    val text = renderer["navigationEndpoint"]
                        ?.jsonObject?.get("searchEndpoint")
                        ?.jsonObject?.get("query")?.jsonPrimitive?.content
                        ?: renderer["suggestion"]?.jsonObject?.get("runs")?.jsonArray
                            ?.joinToString("") { it.jsonObject["text"]?.jsonPrimitive?.content.orEmpty() }
                    val trimmed = text?.trim().orEmpty()
                    if (trimmed.isNotEmpty()) out.add(trimmed)
                }
                if (out.size >= limit) break
            }
            out.toList()
        }.getOrDefault(emptyList())
    }

    suspend fun fetchOfficialLyrics(videoIdOrUrl: String): String? = withContext(Dispatchers.IO) {
        val videoId = extractVideoId(videoIdOrUrl) ?: return@withContext null
        coroutineContext.ensureActive()
        runCatching {
            val nextBody = buildJsonObject {
                put("videoId", videoId)
                putJsonObject("context") {
                    putJsonObject("client") {
                        put("clientName", "WEB_REMIX")
                        put("clientVersion", YTM_CLIENT_VERSION)
                        put("hl", currentLocaleHl())
                        put("gl", currentLocaleGl())
                    }
                }
            }.toString()
            val nextResp = postWebRemix("https://music.youtube.com/youtubei/v1/next?prettyPrint=false", nextBody)
            val browseId = parseOfficialLyricsBrowseId(nextResp) ?: return@runCatching null
            coroutineContext.ensureActive()
            val browseBody = buildJsonObject {
                put("browseId", browseId)
                putJsonObject("context") {
                    putJsonObject("client") {
                        put("clientName", "WEB_REMIX")
                        put("clientVersion", YTM_CLIENT_VERSION)
                        put("hl", currentLocaleHl())
                        put("gl", currentLocaleGl())
                    }
                }
            }.toString()
            val browseResp = postWebRemix("https://music.youtube.com/youtubei/v1/browse?prettyPrint=false", browseBody)
            parseOfficialLyricsJson(browseResp)
        }.getOrNull()
    }

    internal fun parseOfficialLyricsBrowseId(nextBody: String): String? {
        val match = Regex("\"browseId\"\\s*:\\s*\"(MPLYt_[A-Za-z0-9_-]+)\"").find(nextBody)
        return match?.groupValues?.getOrNull(1)?.takeIf { it.isNotBlank() }
    }

    internal fun parseOfficialLyricsJson(browseBody: String): String? {
        if (!browseBody.contains("\"musicDescriptionShelfRenderer\":")) return null
        return runCatching {
            val shelf = browseBody.substringAfter("\"musicDescriptionShelfRenderer\":")
            val match = Regex("\"description\"\\s*:\\s*\\{\"runs\"\\s*:\\s*\\[\\{\"text\"\\s*:\\s*\"((?:\\\\.|[^\"\\\\])+)\"")
                .find(shelf.take(64_000))
                ?: return@runCatching null
            val raw = match.groupValues[1]
            val decoded = runCatching {
                json.parseToJsonElement("\"$raw\"").jsonPrimitive.content
            }.getOrElse {
                unescapeJsonBasic(raw.replace("\\r", "").replace("\\n", "\n"))
            }
            decoded.replace("\r", "").trim().takeIf { it.isNotEmpty() }
        }.getOrNull()
    }

    internal fun extractWatchPlayerResponseJson(html: String): String? {
        val regex = Regex("ytInitialPlayerResponse\\s*=\\s*(\\{.+?\\});\\s*(?:var|let|const|</script>)", RegexOption.DOT_MATCHES_ALL)
        return regex.find(html)?.groupValues?.getOrNull(1)?.takeIf { it.startsWith("{") }
    }

    private fun searchMusicWebRemix(query: String, limit: Int): List<YouTubeSearchItem> {
        val body = buildJsonObject {
            put("query", query)
            put("params", YTM_SONGS_PARAMS)
            putJsonObject("context") {
                putJsonObject("client") {
                    put("clientName", "WEB_REMIX")
                    put("clientVersion", YTM_CLIENT_VERSION)
                    put("hl", currentLocaleHl())
                    put("gl", currentLocaleGl())
                }
            }
        }.toString()
        val responseText = postWebRemix("https://music.youtube.com/youtubei/v1/search?prettyPrint=false", body)
        return parseSearchFromWebRemix(responseText, limit)
    }

    private fun postWebRemix(url: String, body: String): String {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            instanceFollowRedirects = false
            doOutput = true
            connectTimeout = 10_000
            readTimeout = 12_000
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("User-Agent", WEB_USER_AGENT)
            setRequestProperty("Origin", "https://music.youtube.com")
            setRequestProperty("Referer", "https://music.youtube.com/")
            setRequestProperty("X-YouTube-Client-Name", "67")
            setRequestProperty("X-YouTube-Client-Version", YTM_CLIENT_VERSION)
        }
        return try {
            OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { writer ->
                writer.write(body)
                writer.flush()
            }
            val code = conn.responseCode
            if (code != HttpURLConnection.HTTP_OK) {
                error("WEB_REMIX HTTP $code")
            }
            readTextBounded(conn, MAX_INNERTUBE_JSON_BYTES)
        } finally {
            conn.disconnect()
        }
    }

    private fun parseSearchFromWebRemix(responseText: String, limit: Int): List<YouTubeSearchItem> {
        val seen = mutableSetOf<String>()
        val results = mutableListOf<YouTubeSearchItem>()
        val idRegex = Regex("^[A-Za-z0-9_-]{11}$")
        val blocks = responseText.split("\"musicResponsiveListItemRenderer\":")
        for (i in 1 until blocks.size) {
            if (results.size >= limit) break
            val block = blocks[i]
            val vid = Regex("\"videoId\":\"([A-Za-z0-9_-]{11})\"").find(block)?.groupValues?.getOrNull(1) ?: continue
            if (!idRegex.matches(vid) || !seen.add(vid)) continue
            if (block.contains("\"text\":\"LIVE\"", ignoreCase = true) && !Regex("\"\\d+:\\d+\"").containsMatchIn(block)) {
                continue
            }
            val runs = Regex("\"text\":\"((?:\\\\.|[^\"\\\\])+)\"").findAll(block.take(4000))
                .map { unescapeJsonBasic(it.groupValues[1]).trim() }
                .filter { it.isNotEmpty() && it != "•" && it != "·" && it != "," && it != "&" }
                .toList()
            val title = runs.firstOrNull() ?: continue
            val author = runs.getOrNull(1)
                ?.removeSuffix(" - Topic")
                ?.replace(Regex("\\s+and\\s+\\d+\\s+more$", RegexOption.IGNORE_CASE), "")
                ?.trim().orEmpty().ifBlank { "YouTube Music" }
            val durText = runs.firstOrNull { Regex("^\\d{1,2}:\\d{2}(?::\\d{2})?$").matches(it) }.orEmpty()
            val rawThumb = Regex("\"(https://(?:lh3\\.googleusercontent|yt3\\.ggpht|i\\.ytimg)\\.com/[^\"\\\\]+)\"")
                .find(block)?.groupValues?.getOrNull(1)?.let(::unescapeJsonBasic)
            val thumb = upgradeYtmThumb(rawThumb, vid)
            results += YouTubeSearchItem(
                id = vid,
                title = title,
                author = author,
                durationSec = parseDurationToSec(durText),
                thumbnailUrl = thumb
            )
        }
        return results
    }

    private fun parseRelatedFromWebRemix(responseText: String, seedId: String, limit: Int): List<YouTubeSearchItem> {
        val seen = mutableSetOf(seedId)
        val results = mutableListOf<YouTubeSearchItem>()
        val idRegex = Regex("^[A-Za-z0-9_-]{11}$")
        val blocks = responseText.split("\"playlistPanelVideoRenderer\":")
        for (i in 1 until blocks.size) {
            if (results.size >= limit) break
            val block = blocks[i]
            val vid = Regex("\"videoId\":\"([A-Za-z0-9_-]{11})\"").find(block)?.groupValues?.getOrNull(1) ?: continue
            if (!idRegex.matches(vid) || !seen.add(vid)) continue
            val title = Regex("\"title\":\\{\"runs\":\\[\\{\"text\":\"((?:\\\\.|[^\"\\\\])+)\"")
                .find(block)?.groupValues?.getOrNull(1)?.let(::unescapeJsonBasic)?.trim() ?: continue
            val author = Regex("\"shortBylineText\":\\{\"runs\":\\[\\{\"text\":\"((?:\\\\.|[^\"\\\\])+)\"")
                .find(block)?.groupValues?.getOrNull(1)?.let(::unescapeJsonBasic)
                ?.removeSuffix(" - Topic")
                ?.replace(Regex("\\s+and\\s+\\d+\\s+more$", RegexOption.IGNORE_CASE), "")
                ?.trim().orEmpty().ifBlank { "YouTube Music" }
            val durText = Regex("\"lengthText\":\\{\"runs\":\\[\\{\"text\":\"([0-9:]+)\"")
                .find(block)?.groupValues?.getOrNull(1).orEmpty()
            val rawThumb = Regex("\"(https://(?:lh3\\.googleusercontent|yt3\\.ggpht|i\\.ytimg)\\.com/[^\"\\\\]+)\"")
                .find(block)?.groupValues?.getOrNull(1)?.let(::unescapeJsonBasic)
            val thumb = upgradeYtmThumb(rawThumb, vid)
            results += YouTubeSearchItem(
                id = vid,
                title = title,
                author = author,
                durationSec = parseDurationToSec(durText),
                thumbnailUrl = thumb
            )
        }
        return results
    }

    internal fun upgradeYtmThumb(rawUrl: String?, videoId: String): String {
        if (!rawUrl.isNullOrBlank()) {
            val clean = rawUrl.trim()
            if (clean.startsWith("https://i.ytimg.com/vi/")) {
                return com.muaraai.sonora.domain.model.normalizeArtworkUri(clean)
                    ?: "https://i.ytimg.com/vi/$videoId/sddefault.jpg"
            }
            val upgraded = clean.replace(Regex("=w\\d+-h\\d+[^\"&]*"), "=w800-h800-l90-rj")
            if (upgraded.startsWith("https://")) return upgraded
        }
        return "https://i.ytimg.com/vi/$videoId/sddefault.jpg"
    }

    internal fun pickBestThumbnail(
        thumbnails: kotlinx.serialization.json.JsonArray?,
        videoId: String
    ): String {
        if (thumbnails != null) {
            var bestUrl: String? = null
            var bestArea = -1L
            for (el in thumbnails) {
                val obj = el as? JsonObject ?: continue
                val url = obj["url"]?.jsonPrimitive?.content ?: continue
                if (!url.startsWith("https://")) continue
                val w = obj["width"]?.jsonPrimitive?.longOrNull ?: 0L
                val h = obj["height"]?.jsonPrimitive?.longOrNull ?: 0L
                val area = w * h
                if (area >= bestArea) {
                    bestArea = area
                    bestUrl = url
                }
            }
            if (!bestUrl.isNullOrBlank()) {
                return upgradeYtmThumb(bestUrl, videoId)
            }
        }
        return "https://i.ytimg.com/vi/$videoId/sddefault.jpg"
    }

    internal fun friendlyPlaybackError(raw: String?): String {
        val msg = raw.orEmpty().trim()
        if (msg.isEmpty()) return "Could not load audio stream"
        val lower = msg.lowercase(Locale.ROOT)
        return when {
            lower.contains("cooldown active") -> msg
            lower.contains("http 429") -> "YouTube rate limit reached. Please wait a moment."
            lower.contains("login_required") || lower.contains("not a bot") || lower.contains("bukan bot") ->
                "This track is temporarily restricted by YouTube."
            lower.contains("playability unplayable") || lower.contains("tidak tersedia") ->
                "This track is unavailable on YouTube."
            lower.contains("http 400") || lower.contains("precondition check") ->
                "This track is temporarily restricted by YouTube."
            lower.contains("http 403") ->
                "YouTube blocked this stream request. Try another track or play offline."
            lower.contains("timeout") || lower.contains("unable to resolve host") || lower.contains("network") ->
                "Network error. Check your connection and try again."
            msg.contains('{') || msg.contains('\n') ->
                "Could not load audio stream"
            else -> msg.take(72)
        }
    }

    private const val YTM_CLIENT_VERSION = "1.20250101.01.00"
    private const val YTM_SONGS_PARAMS = "EgWKAQIIAWoKEAkQBRAKEAMQBA%3D%3D"

    suspend fun extractAudio(
        videoIdOrUrl: String,
        quality: AudioQuality = AudioQuality.MEDIUM,
        excludeClients: Set<String> = emptySet()
    ): Result<ExtractedAudio> =
        withContext(Dispatchers.IO) {
            val videoId = extractVideoId(videoIdOrUrl)
                ?: return@withContext Result.failure(IllegalArgumentException("Invalid YouTube ID or URL"))

            val now = System.currentTimeMillis()
            val cooldownRemaining = extractionCooldownUntilMs - now
            if (cooldownRemaining > 0L) {
                val sec = ((cooldownRemaining + 999L) / 1000L).coerceAtLeast(1L)
                return@withContext Result.failure(
                    IllegalStateException("YouTube cooldown active (${sec}s remaining)")
                )
            }

            val visitorData = ensureVisitorData()
            val candidates = PLAYER_CLIENTS.filterNot { it.name in excludeClients }
                .ifEmpty { PLAYER_CLIENTS }
            val orderedClients = candidates.sortedBy { spec ->
                val failUntil = clientFailUntilMs[spec.name] ?: 0L
                if (failUntil > now) 1 else 0
            }
            var lastError: Throwable? = null
            var hitRateLimitOrBlock = false
            for (spec in orderedClients) {
                coroutineContext.ensureActive()
                try {
                    val audio = fetchInnerTubeAudio(videoId, spec, visitorData, quality)
                    clientFailCounts.remove(spec.name)
                    clientFailUntilMs.remove(spec.name)
                    if (lastClientByVideoId.size > 64) lastClientByVideoId.clear()
                    lastClientByVideoId[videoId] = spec.name
                    extractionCooldownCount = 0
                    extractionCooldownUntilMs = 0L
                    return@withContext Result.success(audio)
                } catch (ce: CancellationException) {
                    throw ce
                } catch (err: Throwable) {
                    val msg = err.message.orEmpty()
                    val isRateOrBlock = msg.contains("HTTP 429") ||
                        (msg.contains("HTTP 403") && msg.contains("automated", ignoreCase = true))
                    if (isRateOrBlock) {
                        hitRateLimitOrBlock = true
                    }
                    val shouldCooldown = msg.contains("HTTP 400") ||
                        msg.contains("HTTP 403") ||
                        msg.contains("HTTP 5") ||
                        msg.contains("Playability UNPLAYABLE") ||
                        msg.contains("Playability LOGIN_REQUIRED")
                    if (shouldCooldown) {
                        val count = clientFailCounts.compute(spec.name) { _, v -> (v ?: 0) + 1 } ?: 1
                        if (count >= 2 || msg.contains("HTTP 400")) {
                            clientFailUntilMs[spec.name] = System.currentTimeMillis() + CLIENT_COOLDOWN_MS
                        }
                    }
                    runCatching { Log.w(TAG, "${spec.name} failed for $videoId: $msg") }
                    lastError = err
                }
            }
            // Tier 5 fallback: parse ytInitialPlayerResponse from the watch HTML page.
            if (!hitRateLimitOrBlock) {
                coroutineContext.ensureActive()
                runCatching {
                    val html = fetchSearchHtml("https://www.youtube.com/watch?v=$videoId")
                    captureVisitorData(html)
                    val playerJson = extractWatchPlayerResponseJson(html)
                        ?: error("Missing ytInitialPlayerResponse")
                    val audio = parsePlayerResponseToAudio(
                        responseText = playerJson,
                        videoId = videoId,
                        quality = quality,
                        userAgent = WEB_USER_AGENT,
                        clientLabel = "WATCH_HTML"
                    )
                    if (lastClientByVideoId.size > 64) lastClientByVideoId.clear()
                    lastClientByVideoId[videoId] = "WATCH_HTML"
                    return@withContext Result.success(audio)
                }.onFailure { err ->
                    if (err is CancellationException) throw err
                    runCatching { Log.w(TAG, "WATCH_HTML fallback failed for $videoId: ${err.message}") }
                    lastError = lastError ?: err
                }
            }
            if (hitRateLimitOrBlock) {
                val nextCount = (extractionCooldownCount + 1).coerceAtMost(2)
                extractionCooldownCount = nextCount
                val cooldownMs = if (nextCount == 1) 30_000L else 60_000L
                extractionCooldownUntilMs = System.currentTimeMillis() + cooldownMs
            }
            Result.failure(lastError ?: IllegalStateException("No audio stream available"))
        }

    private fun ensureVisitorData(): String = synchronized(visitorLock) {
        val now = System.currentTimeMillis()
        val current = cachedVisitorData
        if (current.isNotEmpty() && now - cachedVisitorDataAtMs < VISITOR_DATA_TTL_MS) {
            return@synchronized current
        }
        if (lastVisitorFetchFailAtMs > 0L && now - lastVisitorFetchFailAtMs < 60_000L) {
            return@synchronized current
        }
        runCatching {
            val html = fetchSearchHtml("https://www.youtube.com/results?search_query=music")
            captureVisitorData(html)
        }.onFailure { err ->
            lastVisitorFetchFailAtMs = now
            runCatching { Log.w(TAG, "visitorData fetch failed: ${err.message}") }
        }
        cachedVisitorData
    }

    private fun captureVisitorData(html: String) {
        val raw = visitorRegex.find(html)?.groupValues?.getOrNull(1).orEmpty()
        val vd = unescapeJsonBasic(raw).trim()
        if (vd.isNotEmpty() && !vd.contains('\n') && !vd.contains('\r')) {
            cachedVisitorData = vd
            cachedVisitorDataAtMs = System.currentTimeMillis()
        }
    }

    private fun fetchSearchHtml(url: String): String {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            instanceFollowRedirects = false
            connectTimeout = 12_000
            readTimeout = 12_000
            setRequestProperty("User-Agent", WEB_USER_AGENT)
            setRequestProperty("Accept-Language", "en-US,en;q=0.9,id;q=0.8")
        }
        return try {
            conn.connect()
            val code = conn.responseCode
            val serverDateMs = conn.date
            if (serverDateMs > 0L) {
                serverClockOffsetMs = serverDateMs - System.currentTimeMillis()
            }
            if (code != HttpURLConnection.HTTP_OK) {
                error("YouTube search failed (HTTP $code)")
            }
            readTextBounded(conn, MAX_SEARCH_HTML_BYTES)
        } finally {
            conn.disconnect()
        }
    }

    private fun fetchInnerTubeAudio(
        videoId: String,
        spec: InnerTubeClientSpec,
        visitorData: String,
        quality: AudioQuality
    ): ExtractedAudio {
        val body = buildJsonObject {
            put("videoId", videoId)
            putJsonObject("context") {
                putJsonObject("client") {
                    put("clientName", spec.name)
                    put("clientVersion", spec.version)
                    put("hl", currentLocaleHl())
                    put("gl", currentLocaleGl())
                    if (visitorData.isNotEmpty()) {
                        put("visitorData", visitorData)
                    }
                    spec.androidSdkVersion?.let { put("androidSdkVersion", it) }
                    spec.deviceMake?.let { put("deviceMake", it) }
                    spec.deviceModel?.let { put("deviceModel", it) }
                    spec.osName?.let { put("osName", it) }
                    spec.osVersion?.let { put("osVersion", it) }
                }
            }
            putJsonObject("playbackContext") {
                putJsonObject("contentPlaybackContext") {
                    put("html5Preference", "HTML5_PREF_WANTS")
                }
            }
            put("contentCheckOk", true)
            put("racyCheckOk", true)
        }.toString()

        val conn = (URL("https://www.youtube.com/youtubei/v1/player?prettyPrint=false").openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            instanceFollowRedirects = false
            doOutput = true
            connectTimeout = 12_000
            readTimeout = 15_000
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("User-Agent", spec.userAgent)
            setRequestProperty("X-YouTube-Client-Name", spec.clientNumber)
            setRequestProperty("X-YouTube-Client-Version", spec.version)
            if (visitorData.isNotEmpty()) {
                setRequestProperty("X-Goog-Visitor-Id", visitorData)
            }
        }
        val responseText = try {
            OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { writer ->
                writer.write(body)
                writer.flush()
            }
            val code = conn.responseCode
            val serverDateMs = conn.date
            if (serverDateMs > 0L) {
                serverClockOffsetMs = serverDateMs - System.currentTimeMillis()
            }
            if (code != HttpURLConnection.HTTP_OK) {
                val errBody = runCatching {
                    conn.errorStream?.use { stream ->
                        val buf = ByteArray(1024)
                        val n = stream.read(buf)
                        if (n > 0) String(buf, 0, n, Charsets.UTF_8).take(200) else ""
                    }
                }.getOrNull().orEmpty()
                error("InnerTube HTTP $code: $errBody")
            }
            readTextBounded(conn, MAX_INNERTUBE_JSON_BYTES)
        } finally {
            conn.disconnect()
        }

        return parsePlayerResponseToAudio(
            responseText = responseText,
            videoId = videoId,
            quality = quality,
            userAgent = spec.userAgent,
            clientLabel = spec.name
        )
    }

    private fun parsePlayerResponseToAudio(
        responseText: String,
        videoId: String,
        quality: AudioQuality,
        userAgent: String,
        clientLabel: String
    ): ExtractedAudio {
        val root = json.parseToJsonElement(responseText).jsonObject
        val playability = root["playabilityStatus"]?.jsonObject
        val status = playability?.get("status")?.jsonPrimitive?.content.orEmpty()
        if (status.isNotEmpty() && status != "OK") {
            val reason = playability?.get("reason")?.jsonPrimitive?.content.orEmpty()
            error("Playability $status: $reason")
        }

        val details = root["videoDetails"]?.jsonObject
        val title = details?.get("title")?.jsonPrimitive?.content ?: videoId
        val author = details?.get("author")?.jsonPrimitive?.content ?: "YouTube"
        val durationSec = details?.get("lengthSeconds")?.jsonPrimitive?.content?.toLongOrNull() ?: 0L
        val thumbsArray = details?.get("thumbnail")?.jsonObject?.get("thumbnails")?.jsonArray
        val thumb = pickBestThumbnail(thumbsArray, videoId)

        val adaptive = root["streamingData"]?.jsonObject?.get("adaptiveFormats")?.jsonArray
            ?: error("No adaptive formats")

        var bestM4a: JsonObject? = null
        var bestM4aScore = Long.MIN_VALUE
        var bestOther: JsonObject? = null
        var bestOtherScore = Long.MIN_VALUE

        for (item in adaptive) {
            val fmt = item.jsonObject
            val url = fmt["url"]?.jsonPrimitive?.content ?: continue
            if (!MedioraBridge.isAllowedStreamUrl(url)) continue
            val mime = fmt["mimeType"]?.jsonPrimitive?.content.orEmpty()
            if (!mime.startsWith("audio/")) continue

            val itag = fmt["itag"]?.jsonPrimitive?.longOrNull ?: 0L
            val bitrate = fmt["averageBitrate"]?.jsonPrimitive?.longOrNull
                ?: fmt["bitrate"]?.jsonPrimitive?.longOrNull ?: 0L
            val score = when (quality) {
                AudioQuality.LOW -> -bitrate + if (itag == 139L || itag == 249L) 1_000_000L else 0L
                AudioQuality.MEDIUM -> {
                    val dist = kotlin.math.abs(bitrate - 128_000L)
                    -dist + if (itag == 140L) 1_000_000L else 0L
                }
                AudioQuality.HIGH -> bitrate + if (itag == 251L || itag == 140L) 500_000L else 0L
            }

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

        val chosen = if (quality == AudioQuality.HIGH) {
            when {
                bestOther != null && bestM4a != null -> if (bestOtherScore > bestM4aScore) bestOther else bestM4a
                else -> bestM4a ?: bestOther
            }
        } else {
            bestM4a ?: bestOther
        } ?: error("No audio-only format found")
        val streamUrl = chosen["url"]?.jsonPrimitive?.content ?: error("Missing stream URL")
        val mimeRaw = chosen["mimeType"]?.jsonPrimitive?.content.orEmpty()
        val isWebm = mimeRaw.contains("webm") || mimeRaw.contains("opus")
        val ext = if (isWebm) "webm" else "m4a"
        val cleanMime = if (isWebm) "audio/webm" else "audio/mp4"
        val bitrate = chosen["averageBitrate"]?.jsonPrimitive?.longOrNull
            ?: chosen["bitrate"]?.jsonPrimitive?.longOrNull ?: 0L
        val formatId = chosen["itag"]?.jsonPrimitive?.content.orEmpty()
        val hlsUrl = root["streamingData"]?.jsonObject?.get("hlsManifestUrl")?.jsonPrimitive?.content
            ?.trim()
            ?.takeIf { it.isNotEmpty() && MedioraBridge.isAllowedStreamUrl(it) }
        if (hlsUrl != null) {
            if (lastHlsByVideoId.size > 64) lastHlsByVideoId.clear()
            lastHlsByVideoId[videoId] = HlsFallback(url = hlsUrl, userAgent = userAgent)
        } else {
            lastHlsByVideoId.remove(videoId)
        }
        runCatching { Log.i(TAG, "Stream OK via $clientLabel for $videoId (itag=$formatId, hls=${hlsUrl != null})") }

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
        val titleRegex = Regex("\"title\":\\{\"runs\":\\[\\{\"text\":\"((?:\\\\.|[^\"\\\\])+)\"")
        val authorRegex = Regex("\"ownerText\":\\{\"runs\":\\[\\{\"text\":\"((?:\\\\.|[^\"\\\\])+)\"")
        val avatarRegex = Regex("\"channelThumbnailSupportedRenderers\":\\{.{0,600}?\"url\":\"(https://yt3\\.(?:ggpht|googleusercontent)\\.com/[^\"\\\\]+)\"")
        val durRegex = Regex("\"lengthText\":\\{[^}]*\"simpleText\":\"([0-9:]+)\"")
        val idRegex = Regex("^[A-Za-z0-9_-]{11}$")
        val newAvatars = LinkedHashMap<String, String>()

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
            val avatarUrl = avatarRegex.find(block)?.groupValues?.getOrNull(1)
                ?.let(::unescapeJsonBasic)
                ?.takeIf(::isAllowedAvatarUrl)
            if (avatarUrl != null && author.isNotBlank() && author != "YouTube") {
                newAvatars[author.trim().lowercase()] = avatarUrl
            }
            val durText = durRegex.find(block)?.groupValues?.getOrNull(1).orEmpty()
            val durationSec = parseDurationToSec(durText)

            results += YouTubeSearchItem(
                id = vid,
                title = title,
                author = author,
                durationSec = durationSec,
                thumbnailUrl = "https://i.ytimg.com/vi/$vid/sddefault.jpg"
            )
        }
        if (newAvatars.isNotEmpty()) {
            var snapshot: Map<String, String>? = null
            _artistAvatars.update { current ->
                val merged = LinkedHashMap<String, String>(current)
                merged.putAll(newAvatars)
                while (merged.size > 100) {
                    val firstKey = merged.keys.firstOrNull() ?: break
                    merged.remove(firstKey)
                }
                snapshot = merged
                merged
            }
            snapshot?.let(::saveAvatarCache)
        }
        return results
    }

    private fun readTextBounded(conn: HttpURLConnection, maxBytes: Int): String {
        val out = ByteArrayOutputStream()
        conn.inputStream.use { input ->
            val buf = ByteArray(16 * 1024)
            var total = 0
            while (true) {
                val n = input.read(buf)
                if (n <= 0) break
                total += n
                if (total > maxBytes) error("Response exceeds size limit")
                out.write(buf, 0, n)
            }
        }
        return out.toString(Charsets.UTF_8.name())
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
            .replace("\\u0027", "'")
            .replace("\\u003d", "=")
            .replace("\\u003c", "<")
            .replace("\\u003e", ">")
            .replace("\\/", "/")
            .replace("\\n", " ")
            .replace("\\\"", "\"")
            .replace("\\\\", "\\")
    }
}
