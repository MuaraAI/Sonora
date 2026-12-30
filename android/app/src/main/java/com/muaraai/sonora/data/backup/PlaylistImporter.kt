package com.muaraai.sonora.data.backup

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import androidx.room.withTransaction
import com.muaraai.sonora.data.db.PlaylistEntity
import com.muaraai.sonora.data.db.PlaylistTrackCrossRef
import com.muaraai.sonora.data.db.SonoraDatabase
import com.muaraai.sonora.data.db.TrackEntity
import com.muaraai.sonora.data.db.TrackSource
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.zip.ZipInputStream

sealed interface ImportItem {
    data class Resolved(val track: TrackEntity, val liked: Boolean = false) : ImportItem
    data class NeedsSearch(
        val title: String,
        val artist: String,
        val album: String? = null,
        val durationMs: Long = 0L
    ) : ImportItem
}

data class ImportedPlaylist(
    val name: String,
    val items: List<ImportItem>,
    val liked: Boolean = false
)

data class ImportSummary(
    val playlistsCreated: Int = 0,
    val tracksAdded: Int = 0,
    val unresolvedSkipped: Int = 0
)

/**
 * Zero-OAuth importer for YouTube / YouTube Music public playlist URLs,
 * Metrolist/InnerTune `.backup`/`.zip`/`.db` archives, Spotify/Exportify `.csv`,
 * and `.m3u`/`.m3u8` playlists.
 */
object PlaylistImporter {
    private const val MAX_ARCHIVE_BYTES = 64L * 1024 * 1024
    private const val MAX_ENTRY_BYTES = 64L * 1024 * 1024
    private const val MAX_PLAYLIST_TRACKS = 500
    private const val MAX_CSV_ROWS = MAX_PLAYLIST_TRACKS + 1
    private const val YTM_CLIENT_VERSION = "1.20250101.01.00"
    private const val WEB_UA =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"

    private val json = Json { ignoreUnknownKeys = true }
    private val playlistIdRegex = Regex("^[A-Za-z0-9_-]{8,128}$")
    private val videoIdRegex = Regex("^[A-Za-z0-9_-]{11}$")

    fun extractPlaylistId(raw: String): String? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null
        extractQueryParam(trimmed, "list")?.let { id ->
            return id.takeIf { playlistIdRegex.matches(it) }
        }
        return trimmed.takeIf {
            playlistIdRegex.matches(it) && (
                it.startsWith("PL") ||
                    it.startsWith("OLAK5uy_") ||
                    it.startsWith("RDCLAK5uy_") ||
                    it.startsWith("UU") ||
                    it.startsWith("FL") ||
                    it.startsWith("LL")
                )
        }
    }

    internal fun extractVideoId(raw: String): String? {
        val s = raw.trim()
        extractQueryParam(s, "v")?.takeIf { videoIdRegex.matches(it) }?.let { return it }
        val short = s.removePrefix("https://youtu.be/").removePrefix("http://youtu.be/")
        if (short != s) {
            val id = short.substringBefore('?').substringBefore('&').substringBefore('#').substringBefore('/')
            if (videoIdRegex.matches(id)) return id
        }
        return s.takeIf { videoIdRegex.matches(it) }
    }

    private fun extractQueryParam(raw: String, key: String): String? {
        val qIdx = raw.indexOf('?')
        if (qIdx < 0) return null
        val query = raw.substring(qIdx + 1).substringBefore('#')
        for (pair in query.split('&')) {
            val eq = pair.indexOf('=')
            if (eq > 0 && pair.substring(0, eq) == key) {
                return pair.substring(eq + 1)
            }
        }
        return null
    }

    suspend fun fetchYouTubePlaylist(playlistId: String): Result<ImportedPlaylist> =
        withContext(Dispatchers.IO) {
            runCatching {
                require(playlistIdRegex.matches(playlistId)) { "Invalid playlist ID" }
                val browseId = if (playlistId.startsWith("VL")) playlistId else "VL$playlistId"
                val body =
                    """{"browseId":"$browseId","context":{"client":{"clientName":"WEB_REMIX","clientVersion":"$YTM_CLIENT_VERSION","hl":"en","gl":"US"}}}"""
                val apiText = postJson(
                    "https://music.youtube.com/youtubei/v1/browse?prettyPrint=false",
                    body
                )
                val parsed = parseYouTubePlaylistJson(apiText, "YouTube Music Playlist")
                require(parsed.items.isNotEmpty()) {
                    "No playable tracks found (make sure playlist is Public or Unlisted)"
                }
                parsed
            }
        }

    private fun postJson(urlStr: String, body: String): String {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            instanceFollowRedirects = false
            connectTimeout = 10_000
            readTimeout = 15_000
            doOutput = true
            setRequestProperty("User-Agent", WEB_UA)
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("X-YouTube-Client-Name", "67")
            setRequestProperty("X-YouTube-Client-Version", YTM_CLIENT_VERSION)
            setRequestProperty("Origin", "https://music.youtube.com")
        }
        try {
            conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            if (code !in 200..299) {
                error("HTTP $code")
            }
            return conn.inputStream.bufferedReader(Charsets.UTF_8).use { reader ->
                val sb = StringBuilder()
                val buf = CharArray(8192)
                var total = 0
                while (total < 4 * 1024 * 1024) {
                    val n = reader.read(buf)
                    if (n <= 0) break
                    sb.appendRange(buf, 0, n)
                    total += n
                }
                sb.toString()
            }
        } finally {
            conn.disconnect()
        }
    }

    fun parseYouTubePlaylistJson(raw: String, fallbackName: String): ImportedPlaylist {
        val root = runCatching { json.parseToJsonElement(raw) }.getOrNull()
            ?: return ImportedPlaylist(fallbackName, emptyList())
        val name = findPlaylistTitle(root) ?: fallbackName
        val tracks = mutableListOf<TrackEntity>()
        val seen = mutableSetOf<String>()
        collectTracks(root, tracks, seen)
        return ImportedPlaylist(name, tracks.map { ImportItem.Resolved(it) })
    }

    private fun findPlaylistTitle(root: JsonElement): String? {
        val obj = root as? JsonObject ?: return null
        val meta = (obj["metadata"] as? JsonObject)
            ?.get("playlistMetadataRenderer")?.let { it as? JsonObject }
            ?.get("title")?.jsonPrimitive?.content?.trim()
        if (!meta.isNullOrEmpty()) return meta
        val header = obj["header"] as? JsonObject ?: return null
        val detail = (header["musicDetailHeaderRenderer"] as? JsonObject)
            ?: ((header["musicEditablePlaylistDetailHeaderRenderer"] as? JsonObject)
                ?.get("header") as? JsonObject)
                ?.get("musicDetailHeaderRenderer") as? JsonObject
        return detail?.get("title")?.let { it as? JsonObject }
            ?.get("runs")?.jsonArray?.firstOrNull()
            ?.jsonObject?.get("text")?.jsonPrimitive?.content?.trim()
            ?.takeIf { it.isNotEmpty() }
    }

    private fun collectTracks(
        el: JsonElement,
        out: MutableList<TrackEntity>,
        seen: MutableSet<String>
    ) {
        if (out.size >= MAX_PLAYLIST_TRACKS) return
        when (el) {
            is JsonObject -> {
                (el["musicResponsiveListItemRenderer"] as? JsonObject)?.let { item ->
                    parseResponsiveItem(item)?.let { t ->
                        if (seen.add(t.id)) out.add(t)
                    }
                }
                for (v in el.values) {
                    if (out.size >= MAX_PLAYLIST_TRACKS) return
                    collectTracks(v, out, seen)
                }
            }
            is JsonArray -> {
                for (v in el) {
                    if (out.size >= MAX_PLAYLIST_TRACKS) return
                    collectTracks(v, out, seen)
                }
            }
            else -> Unit
        }
    }

    private fun parseResponsiveItem(item: JsonObject): TrackEntity? {
        val vid = (item["playlistItemData"] as? JsonObject)
            ?.get("videoId")?.jsonPrimitive?.content
            ?: return null
        if (!videoIdRegex.matches(vid)) return null
        val flex = item["flexColumns"] as? JsonArray ?: return null
        val title = flex.getOrNull(0)?.jsonObject
            ?.get("musicResponsiveListItemFlexColumnRenderer")?.jsonObject
            ?.get("text")?.jsonObject
            ?.get("runs")?.jsonArray?.firstOrNull()?.jsonObject
            ?.get("text")?.jsonPrimitive?.content?.trim()
            ?.takeIf { it.isNotEmpty() } ?: return null
        val rawArtist = flex.getOrNull(1)?.jsonObject
            ?.get("musicResponsiveListItemFlexColumnRenderer")?.jsonObject
            ?.get("text")?.jsonObject
            ?.get("runs")?.jsonArray?.firstOrNull()?.jsonObject
            ?.get("text")?.jsonPrimitive?.content?.trim().orEmpty()
        val artist = cleanArtist(rawArtist).ifEmpty { "YouTube" }
        val durationMs = (item["fixedColumns"] as? JsonArray)?.getOrNull(0)?.jsonObject
            ?.get("musicResponsiveListItemFixedColumnRenderer")?.jsonObject
            ?.get("text")?.jsonObject
            ?.get("runs")?.jsonArray?.firstOrNull()?.jsonObject
            ?.get("text")?.jsonPrimitive?.content
            ?.let(::parseClockMs) ?: 0L
        return TrackEntity(
            id = "yt:$vid",
            source = TrackSource.YOUTUBE,
            title = title,
            artist = artist,
            durationMs = durationMs,
            artworkUri = "https://i.ytimg.com/vi/$vid/sddefault.jpg"
        )
    }

    private fun cleanArtist(raw: String): String {
        var s = raw.trim().removeSuffix(" - Topic")
        val idx = s.indexOf(" and ")
        if (idx >= 0 && s.substring(idx + 5).endsWith(" more")) {
            s = s.substring(0, idx).trim()
        }
        return s
    }

    private fun parseClockMs(s: String): Long {
        val parts = s.trim().split(':').mapNotNull { it.toLongOrNull() }
        return when (parts.size) {
            2 -> (parts[0] * 60 + parts[1]) * 1000L
            3 -> (parts[0] * 3600 + parts[1] * 60 + parts[2]) * 1000L
            else -> 0L
        }
    }

    fun parseM3u(content: String, defaultName: String): ImportedPlaylist {
        var name = defaultName.trim().ifEmpty { "Imported M3U" }
        val items = mutableListOf<ImportItem>()
        var pending: Triple<String, String, Long>? = null
        for (rawLine in content.lineSequence()) {
            val line = rawLine.trim().removePrefix("\uFEFF")
            if (line.isEmpty()) continue
            if (line.startsWith("#PLAYLIST:")) {
                val p = line.removePrefix("#PLAYLIST:").trim()
                if (p.isNotEmpty()) name = p
                continue
            }
            if (line.startsWith("#EXTINF:")) {
                val info = line.removePrefix("#EXTINF:")
                val comma = info.indexOf(',')
                val durSec = (if (comma >= 0) info.substring(0, comma) else "0")
                    .trim().toLongOrNull()?.coerceAtLeast(0L) ?: 0L
                val rest = if (comma >= 0) info.substring(comma + 1).trim() else info.trim()
                val (artist, title) = splitArtistTitle(rest)
                pending = Triple(artist, title, durSec * 1000L)
                continue
            }
            if (line.startsWith("#")) continue
            val (artist, title, durMs) = pending ?: splitArtistTitle(
                line.substringAfterLast('/').substringBeforeLast('.')
            ).let { Triple(it.first, it.second, 0L) }
            pending = null
            val vid = extractVideoId(line)
            if (vid != null) {
                items.add(
                    ImportItem.Resolved(
                        TrackEntity(
                            id = "yt:$vid",
                            source = TrackSource.YOUTUBE,
                            title = title,
                            artist = artist,
                            durationMs = durMs,
                            artworkUri = "https://i.ytimg.com/vi/$vid/sddefault.jpg"
                        )
                    )
                )
            } else if (title.isNotEmpty()) {
                items.add(ImportItem.NeedsSearch(title, artist, null, durMs))
            }
            if (items.size >= MAX_PLAYLIST_TRACKS) break
        }
        return ImportedPlaylist(name, items)
    }

    private fun splitArtistTitle(s: String): Pair<String, String> {
        val idx = s.indexOf(" - ")
        if (idx > 0) {
            val a = s.substring(0, idx).trim()
            val t = s.substring(idx + 3).trim()
            if (a.isNotEmpty() && t.isNotEmpty()) return a to t
        }
        return "Unknown Artist" to s.trim()
    }

    fun parseCsv(content: String, defaultName: String): ImportedPlaylist {
        val rows = parseCsvRows(content)
        if (rows.isEmpty()) return ImportedPlaylist(defaultName.ifBlank { "Imported CSV" }, emptyList())
        val header = rows.first()
        val headersNorm = header.map { it.trim().removePrefix("\uFEFF").lowercase() }
        fun findCol(vararg candidates: String): Int {
            for (cand in candidates) {
                val exact = headersNorm.indexOfFirst { it == cand }
                if (exact >= 0) return exact
            }
            for (cand in candidates) {
                val sub = headersNorm.indexOfFirst { it.contains(cand) }
                if (sub >= 0) return sub
            }
            return -1
        }
        val titleCol = findCol("track name", "song title", "song name", "title", "track")
        if (titleCol < 0) return ImportedPlaylist(defaultName.ifBlank { "Imported CSV" }, emptyList())
        val artistCol = findCol("artist name(s)", "artist name", "artists", "artist")
        val albumCol = findCol("album name", "album")
        val durMsCol = findCol("duration (ms)", "duration_ms")
        val urlCol = findCol("youtube url", "youtube", "video id", "url", "uri")

        val items = mutableListOf<ImportItem>()
        for (row in rows.drop(1)) {
            val title = row.getOrNull(titleCol)?.trim().orEmpty()
            if (title.isEmpty()) continue
            val artist = row.getOrNull(artistCol)
                ?.split(';')
                ?.map { it.trim() }
                ?.filter { it.isNotEmpty() }
                ?.joinToString(", ")
                ?.takeIf { it.isNotEmpty() } ?: "Unknown Artist"
            val album = row.getOrNull(albumCol)?.trim()?.takeIf { it.isNotEmpty() }
            val durMs = row.getOrNull(durMsCol)?.trim()?.toLongOrNull() ?: 0L
            val vid = row.getOrNull(urlCol)?.let(::extractVideoId)
            if (vid != null) {
                items.add(
                    ImportItem.Resolved(
                        TrackEntity(
                            id = "yt:$vid",
                            source = TrackSource.YOUTUBE,
                            title = title,
                            artist = artist,
                            album = album,
                            durationMs = durMs,
                            artworkUri = "https://i.ytimg.com/vi/$vid/sddefault.jpg"
                        )
                    )
                )
            } else {
                items.add(ImportItem.NeedsSearch(title, artist, album, durMs))
            }
            if (items.size >= MAX_PLAYLIST_TRACKS) break
        }
        return ImportedPlaylist(defaultName.ifBlank { "Imported CSV" }, items)
    }

    private fun parseCsvRows(content: String): List<List<String>> {
        val rows = mutableListOf<List<String>>()
        val row = mutableListOf<String>()
        val field = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < content.length) {
            val c = content[i]
            if (inQuotes) {
                if (c == '"') {
                    if (i + 1 < content.length && content[i + 1] == '"') {
                        field.append('"')
                        i++
                    } else {
                        inQuotes = false
                    }
                } else {
                    field.append(c)
                }
            } else {
                when (c) {
                    '"' -> inQuotes = true
                    ',' -> {
                        row.add(field.toString())
                        field.setLength(0)
                    }
                    '\r', '\n' -> {
                        if (c == '\r' && i + 1 < content.length && content[i + 1] == '\n') i++
                        row.add(field.toString())
                        field.setLength(0)
                        if (row.any { it.isNotBlank() }) {
                            rows.add(row.toList())
                            if (rows.size >= MAX_CSV_ROWS) return rows
                        }
                        row.clear()
                    }
                    else -> field.append(c)
                }
            }
            i++
        }
        if (field.isNotEmpty() || row.isNotEmpty()) {
            row.add(field.toString())
            if (row.any { it.isNotBlank() }) rows.add(row.toList())
        }
        return rows
    }

    suspend fun importFromUri(
        context: Context,
        uri: Uri,
        displayName: String,
        db: SonoraDatabase
    ): Result<ImportSummary> = withContext(Dispatchers.IO) {
        runCatching {
            val lower = displayName.lowercase()
            val ext = lower.substringAfterLast('.', "")
            val stem = displayName.substringBeforeLast('.').ifBlank { "Imported Playlist" }
            val playlists = when (ext) {
                "m3u", "m3u8" -> {
                    val text = readTextCapped(context, uri)
                    listOf(parseM3u(text, stem))
                }
                "csv" -> {
                    val text = readTextCapped(context, uri)
                    listOf(parseCsv(text, stem))
                }
                "backup", "zip", "db" -> importMetrolistFromUri(context, uri, ext)
                else -> error("Unsupported file format: .$ext")
            }
            applyImport(db, playlists)
        }
    }

    private fun readTextCapped(context: Context, uri: Uri): String {
        val maxBytes = 16 * 1024 * 1024
        context.contentResolver.openInputStream(uri)?.use { stream ->
            val out = java.io.ByteArrayOutputStream()
            val buf = ByteArray(16 * 1024)
            var total = 0
            while (true) {
                val n = stream.read(buf)
                if (n <= 0) break
                total += n
                require(total <= maxBytes) { "Playlist file exceeds 16 MB limit" }
                out.write(buf, 0, n)
            }
            return out.toString(Charsets.UTF_8.name())
        } ?: error("Cannot open selected file")
    }

    private fun importMetrolistFromUri(
        context: Context,
        uri: Uri,
        ext: String
    ): List<ImportedPlaylist> {
        val tmpDb = File(context.cacheDir, "metrolist_import_${System.nanoTime()}.db")
        try {
            if (ext == "db") {
                context.contentResolver.openInputStream(uri)?.use { input ->
                    copyBounded(input, tmpDb, MAX_ARCHIVE_BYTES)
                } ?: error("Cannot open database file")
            } else {
                var found = false
                context.contentResolver.openInputStream(uri)?.use { raw ->
                    ZipInputStream(raw).use { zis ->
                        while (true) {
                            val entry = zis.nextEntry ?: break
                            val safe = !entry.isDirectory &&
                                !entry.name.contains("..") &&
                                !entry.name.startsWith('/')
                            val base = entry.name.substringAfterLast('/').substringAfterLast('\\').lowercase()
                            if (safe && (base == "song.db" || base == "music.db")) {
                                copyBounded(zis, tmpDb, MAX_ENTRY_BYTES)
                                found = true
                                break
                            }
                            zis.closeEntry()
                        }
                    }
                } ?: error("Cannot open backup archive")
                require(found) { "No song.db found inside Metrolist backup" }
            }
            return parseMetrolistSqlite(tmpDb)
        } finally {
            tmpDb.delete()
        }
    }

    private fun copyBounded(input: java.io.InputStream, dest: File, maxBytes: Long) {
        FileOutputStream(dest).use { out ->
            val buf = ByteArray(16 * 1024)
            var total = 0L
            while (true) {
                val n = input.read(buf)
                if (n <= 0) break
                total += n
                require(total <= maxBytes) { "Backup exceeds 64 MB safety limit" }
                out.write(buf, 0, n)
            }
        }
    }

    private fun tableColumns(db: SQLiteDatabase, table: String): Set<String> {
        val cols = mutableSetOf<String>()
        db.rawQuery("PRAGMA table_info(\"$table\")", null).use { c ->
            while (c.moveToNext()) {
                cols.add(c.getString(1))
            }
        }
        return cols
    }

    private fun parseMetrolistSqlite(file: File): List<ImportedPlaylist> {
        val ml = SQLiteDatabase.openDatabase(
            file.absolutePath,
            null,
            SQLiteDatabase.OPEN_READONLY
        )
        return ml.use { db ->
            val songCols = tableColumns(db, "song")
            require(songCols.contains("id") && songCols.contains("title")) {
                "Database does not look like a Metrolist backup"
            }
            val artistsBySong = mutableMapOf<String, MutableList<String>>()
            val artistCols = tableColumns(db, "artist")
            val samCols = tableColumns(db, "song_artist_map")
            if (artistCols.contains("id") && artistCols.contains("name") &&
                samCols.contains("songId") && samCols.contains("artistId")
            ) {
                val order = if (samCols.contains("position")) "ORDER BY sam.position ASC" else ""
                db.rawQuery(
                    "SELECT sam.songId, a.name FROM song_artist_map sam " +
                        "INNER JOIN artist a ON a.id = sam.artistId $order",
                    null
                ).use { c ->
                    while (c.moveToNext()) {
                        val sid = c.getString(0) ?: continue
                        val name = c.getString(1)?.takeIf { it.isNotBlank() } ?: continue
                        artistsBySong.getOrPut(sid) { mutableListOf() }.add(name)
                    }
                }
            }

            val durExpr = if (songCols.contains("duration")) "COALESCE(duration, 0)" else "0"
            val thumbExpr = if (songCols.contains("thumbnailUrl")) "thumbnailUrl" else "NULL"
            val likedExpr = if (songCols.contains("liked")) "COALESCE(liked, 0)" else "0"

            val songs = mutableMapOf<String, TrackEntity>()
            val likedIds = mutableListOf<String>()
            db.rawQuery("SELECT id, title, $durExpr, $thumbExpr, $likedExpr FROM song", null).use { c ->
                while (c.moveToNext()) {
                    val id = c.getString(0) ?: continue
                    val title = c.getString(1)?.trim().orEmpty()
                    if (!videoIdRegex.matches(id) || title.isEmpty()) continue
                    val durMs = c.getLong(2).coerceAtLeast(0L) * 1000L
                    val liked = c.getInt(4) != 0
                    val artist = artistsBySong[id]?.joinToString(", ")
                        ?.takeIf { it.isNotBlank() } ?: "YouTube"
                    val thumb = c.getString(3)
                        ?.takeIf { isAllowedArtworkUrl(it) }
                        ?: "https://i.ytimg.com/vi/$id/sddefault.jpg"
                    if (liked) likedIds.add(id)
                    songs[id] = TrackEntity(
                        id = "yt:$id",
                        source = TrackSource.YOUTUBE,
                        title = title,
                        artist = artist,
                        durationMs = durMs,
                        artworkUri = thumb,
                        isLiked = liked
                    )
                }
            }

            val out = mutableListOf<ImportedPlaylist>()
            val plCols = tableColumns(db, "playlist")
            val mapCols = tableColumns(db, "playlist_song_map")
            if (plCols.contains("id") && plCols.contains("name") &&
                mapCols.contains("playlistId") && mapCols.contains("songId")
            ) {
                val order = if (mapCols.contains("position")) "ORDER BY p.name ASC, m.position ASC" else "ORDER BY p.name ASC"
                val byPl = linkedMapOf<String, Pair<String, MutableList<ImportItem>>>()
                db.rawQuery(
                    "SELECT p.id, p.name, m.songId FROM playlist p " +
                        "INNER JOIN playlist_song_map m ON m.playlistId = p.id $order",
                    null
                ).use { c ->
                    while (c.moveToNext()) {
                        val pid = c.getString(0) ?: continue
                        val pname = c.getString(1)?.trim().orEmpty()
                        val sid = c.getString(2) ?: continue
                        val track = songs[sid] ?: continue
                        val bucket = byPl.getOrPut(pid) { pname to mutableListOf() }
                        if (bucket.second.size < MAX_PLAYLIST_TRACKS) {
                            bucket.second.add(ImportItem.Resolved(track, track.isLiked))
                        }
                    }
                }
                for ((pname, items) in byPl.values) {
                    if (pname.isNotEmpty() && items.isNotEmpty()) {
                        out.add(ImportedPlaylist(pname, items))
                    }
                }
            }

            if (likedIds.isNotEmpty()) {
                val likedItems = likedIds.take(MAX_PLAYLIST_TRACKS).mapNotNull { sid ->
                    songs[sid]?.let { ImportItem.Resolved(it, liked = true) }
                }
                if (likedItems.isNotEmpty()) {
                    out.add(ImportedPlaylist("Liked (Metrolist)", likedItems, liked = true))
                }
            }

            require(out.isNotEmpty()) { "No playlists or liked songs found in backup" }
            out
        }
    }

    suspend fun applyImport(db: SonoraDatabase, playlists: List<ImportedPlaylist>): ImportSummary =
        withContext(Dispatchers.IO) {
            var created = 0
            var added = 0
            var skipped = 0
            val now = System.currentTimeMillis()
            val trackDao = db.trackDao()
            val plDao = db.playlistDao()

            db.withTransaction {
                for (pl in playlists) {
                    val resolved = mutableListOf<ImportItem.Resolved>()
                    for (item in pl.items) {
                        when (item) {
                            is ImportItem.Resolved -> resolved.add(item)
                            is ImportItem.NeedsSearch -> skipped++
                        }
                    }
                    if (resolved.isEmpty()) continue
                    val plId = plDao.insert(PlaylistEntity(name = pl.name, createdAt = now, updatedAt = now))
                    created++
                    var pos = 0
                    for (entry in resolved) {
                        val existing = trackDao.getById(entry.track.id)
                        if (existing == null) {
                            trackDao.upsert(entry.track)
                        }
                        if (pl.liked || entry.liked) {
                            trackDao.setLiked(entry.track.id, true, existing?.likedAt ?: now)
                        }
                        val rowId = plDao.addTrackRef(
                            PlaylistTrackCrossRef(
                                playlistId = plId,
                                trackId = entry.track.id,
                                position = pos
                            )
                        )
                        if (rowId != -1L) {
                            added++
                            pos++
                        }
                    }
                }
            }
            ImportSummary(created, added, skipped)
        }

    private fun isAllowedArtworkUrl(raw: String): Boolean {
        val uri = runCatching { URL(raw) }.getOrNull() ?: return false
        if (uri.protocol != "https") return false
        if (!uri.userInfo.isNullOrEmpty()) return false
        if (uri.port != -1 && uri.port != 443) return false
        val host = uri.host.lowercase()
        return host == "i.ytimg.com" ||
            host == "lh3.googleusercontent.com" ||
            host == "yt3.ggpht.com" ||
            host == "yt3.googleusercontent.com"
    }
}
