package com.muaraai.sonora.domain.model

import com.muaraai.sonora.data.remote.YouTubeClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ArtworkAndErrorTest {

    @Test
    fun normalizeArtworkUri_upgradesYtimgToSddefault() {
        assertEquals(
            "https://i.ytimg.com/vi/M0gHZvLTJyI/sddefault.jpg",
            normalizeArtworkUri("https://i.ytimg.com/vi/M0gHZvLTJyI/mqdefault.jpg")
        )
        assertEquals(
            "https://i.ytimg.com/vi/M0gHZvLTJyI/sddefault.jpg",
            normalizeArtworkUri("https://i.ytimg.com/vi/M0gHZvLTJyI/hqdefault.jpg")
        )
    }

    @Test
    fun normalizeArtworkUri_upgradesGoogleUserContentSquareCover() {
        val raw = "https://lh3.googleusercontent.com/abc123=w120-h120-l90-rj"
        assertEquals(
            "https://lh3.googleusercontent.com/abc123=w800-h800-l90-rj",
            normalizeArtworkUri(raw)
        )
    }

    @Test
    fun normalizeArtworkUri_leavesLocalFilesUntouched() {
        val local = "file:///data/user/0/com.muaraai.sonora/cache/artworks/cover.jpg"
        assertEquals(local, normalizeArtworkUri(local))
    }

    @Test
    fun hdArtworkCandidates_triesMaxresThenSdThenHqForYtimg() {
        val candidates = hdArtworkCandidates("https://i.ytimg.com/vi/M0gHZvLTJyI/mqdefault.jpg")
        assertEquals(
            listOf(
                "https://i.ytimg.com/vi/M0gHZvLTJyI/maxresdefault.jpg",
                "https://i.ytimg.com/vi/M0gHZvLTJyI/sddefault.jpg",
                "https://i.ytimg.com/vi/M0gHZvLTJyI/hqdefault.jpg"
            ),
            candidates
        )
    }

    @Test
    fun friendlyPlaybackError_hidesRawJsonAndBotChecks() {
        val raw400 = "InnerTube HTTP 400: {\n  \"error\": { \"code\": 400, \"message\": \"Precondition check failed.\" }\n}"
        val clean400 = YouTubeClient.friendlyPlaybackError(raw400)
        assertFalse(clean400.contains("{"))
        assertEquals("This track is temporarily restricted by YouTube.", clean400)

        val rawLogin = "Playability LOGIN_REQUIRED: Login untuk mengonfirmasi bahwa Anda bukan bot"
        assertEquals(
            "This track is temporarily restricted by YouTube.",
            YouTubeClient.friendlyPlaybackError(rawLogin)
        )
        assertEquals(
            "YouTube rate limit reached. Please wait a moment.",
            YouTubeClient.friendlyPlaybackError("InnerTube HTTP 429")
        )
    }

    @Test
    fun letterboxCropHelpers_detect4x3YtimgThumbnailsOnly() {
        assertTrue(isLetterboxCandidateYtimgUrl("https://i.ytimg.com/vi/M0gHZvLTJyI/sddefault.jpg"))
        assertTrue(isLetterboxCandidateYtimgUrl("https://i.ytimg.com/vi/M0gHZvLTJyI/hqdefault.jpg"))
        assertFalse(isLetterboxCandidateYtimgUrl("https://i.ytimg.com/vi/M0gHZvLTJyI/maxresdefault.jpg"))
        assertFalse(isLetterboxCandidateYtimgUrl("https://lh3.googleusercontent.com/abc=w800-h800-l90-rj"))

        assertEquals(360, letterboxCropHeight4x3(640, 480))
        assertEquals(270, letterboxCropHeight4x3(480, 360))
        assertEquals(54, letterboxCropHeight4x3(96, 72))
        assertNull(letterboxCropHeight4x3(1280, 720))
        assertNull(letterboxCropHeight4x3(800, 800))
    }
}
