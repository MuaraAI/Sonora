package com.muaraai.sonora.data.remote

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class YouTubeClientV063Test {

    @Test
    fun parseOfficialLyricsBrowseId_extractsMplytId() {
        val nextJson = """{"tabs":[{"endpoint":{"browseEndpoint":{"browseId":"MPLYt_abc123-XYZ"}}}]}"""
        assertEquals("MPLYt_abc123-XYZ", YouTubeClient.parseOfficialLyricsBrowseId(nextJson))
        assertNull(YouTubeClient.parseOfficialLyricsBrowseId("""{"tabs":[]}"""))
    }

    @Test
    fun parseOfficialLyricsJson_extractsAndUnescapesShelfText() {
        val browseJson = """{"musicDescriptionShelfRenderer":{"description":{"runs":[{"text":"Line one\nLine two & \"three\""}]}}}"""
        assertEquals("Line one\nLine two & \"three\"", YouTubeClient.parseOfficialLyricsJson(browseJson))
        assertNull(YouTubeClient.parseOfficialLyricsJson("{}"))
    }

    @Test
    fun extractWatchPlayerResponseJson_extractsEmbeddedPlayerObject() {
        val html = """<script>var ytInitialPlayerResponse = {"videoDetails":{"videoId":"dQw4w9WgXcQ"}};</script>"""
        assertEquals("""{"videoDetails":{"videoId":"dQw4w9WgXcQ"}}""", YouTubeClient.extractWatchPlayerResponseJson(html))
        assertNull(YouTubeClient.extractWatchPlayerResponseJson("<html></html>"))
    }

    @Test
    fun parseHlsManifestUrl_acceptsAllowedYouTubeManifestAndRejectsOtherHosts() {
        val valid = """{"streamingData":{"hlsManifestUrl":"https://manifest.googlevideo.com/api/manifest/hls_variant/expire/1/index.m3u8"}}"""
        assertEquals(
            "https://manifest.googlevideo.com/api/manifest/hls_variant/expire/1/index.m3u8",
            YouTubeClient.parseHlsManifestUrl(valid)
        )
        val evil = """{"streamingData":{"hlsManifestUrl":"https://example.com/index.m3u8"}}"""
        assertNull(YouTubeClient.parseHlsManifestUrl(evil))
        assertNull(YouTubeClient.parseHlsManifestUrl("""{"streamingData":{}}"""))
    }
}
