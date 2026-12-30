package com.muaraai.sonora.data.backup

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaylistImporterTest {
    @Test
    fun extractsValidYouTubePlaylistIdsOnly() {
        assertEquals(
            "PL1234567890abcdef",
            PlaylistImporter.extractPlaylistId("https://music.youtube.com/playlist?list=PL1234567890abcdef")
        )
        assertEquals(
            "OLAK5uy_abc12345",
            PlaylistImporter.extractPlaylistId("https://www.youtube.com/watch?v=dQw4w9WgXcQ&list=OLAK5uy_abc12345")
        )
        assertEquals(
            "PLabcdefghijklmnop",
            PlaylistImporter.extractPlaylistId("PLabcdefghijklmnop")
        )
        assertNull(PlaylistImporter.extractPlaylistId("javascript:alert(1)"))
        assertNull(PlaylistImporter.extractPlaylistId("short"))
    }

    @Test
    fun parsesWebRemixPlaylistJson() {
        val sample = """
            {
              "header": { "musicDetailHeaderRenderer": { "title": { "runs": [{ "text": "Late Night" }] } } },
              "contents": {
                "items": [{
                  "musicResponsiveListItemRenderer": {
                    "playlistItemData": { "videoId": "dQw4w9WgXcQ" },
                    "flexColumns": [
                      { "musicResponsiveListItemFlexColumnRenderer": { "text": { "runs": [{ "text": "Song One" }] } } },
                      { "musicResponsiveListItemFlexColumnRenderer": { "text": { "runs": [{ "text": "Artist A - Topic" }] } } }
                    ],
                    "fixedColumns": [
                      { "musicResponsiveListItemFixedColumnRenderer": { "text": { "runs": [{ "text": "3:12" }] } } }
                    ]
                  }
                }]
              }
            }
        """.trimIndent()
        val parsed = PlaylistImporter.parseYouTubePlaylistJson(sample, "Fallback")
        assertEquals("Late Night", parsed.name)
        assertEquals(1, parsed.items.size)
        val item = parsed.items.first() as ImportItem.Resolved
        assertEquals("yt:dQw4w9WgXcQ", item.track.id)
        assertEquals("Song One", item.track.title)
        assertEquals("Artist A", item.track.artist)
        assertEquals(192_000L, item.track.durationMs)
    }

    @Test
    fun parsesM3uAndCsvWithQuotedCommas() {
        val m3u = "#EXTM3U\n#PLAYLIST:Chill Mix\n#EXTINF:215,Hindia - Nina\nhttps://www.youtube.com/watch?v=abcDEF12345\n#EXTINF:180,Bernadya - Satu Bulan\nmissing.mp3\n"
        val pl = PlaylistImporter.parseM3u(m3u, "Fallback")
        assertEquals("Chill Mix", pl.name)
        assertEquals(2, pl.items.size)
        assertTrue(pl.items[0] is ImportItem.Resolved)
        assertTrue(pl.items[1] is ImportItem.NeedsSearch)

        val csv = "Track Name,Artist Name(s),Album Name,Duration (ms),Track URI\n\"Hello, World\",\"Artist A;Artist B\",Album,195000,spotify:track:1\n\"Love Options\",BESTie,Single,192000,https://youtu.be/dQw4w9WgXcQ\n"
        val parsedCsv = PlaylistImporter.parseCsv(csv, "Spotify Export")
        assertEquals(2, parsedCsv.items.size)
        val first = parsedCsv.items[0] as ImportItem.NeedsSearch
        assertEquals("Hello, World", first.title)
        assertEquals("Artist A, Artist B", first.artist)
        val second = parsedCsv.items[1] as ImportItem.Resolved
        assertEquals("yt:dQw4w9WgXcQ", second.track.id)
    }
}
