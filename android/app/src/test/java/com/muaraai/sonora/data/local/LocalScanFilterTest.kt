package com.muaraai.sonora.data.local

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalScanFilterTest {

    @Test
    fun shouldInclude_filtersShortDurationAndTinySize() {
        val filter = LocalScanFilter(minDurationSec = 60, minSizeKb = 100)
        assertFalse(filter.shouldInclude(durationMs = 45_000L, sizeBytes = 500_000L, pathOrUri = "/Music/clip.mp3"))
        assertFalse(filter.shouldInclude(durationMs = 180_000L, sizeBytes = 50_000L, pathOrUri = "/Music/tiny.mp3"))
        assertTrue(filter.shouldInclude(durationMs = 180_000L, sizeBytes = 3_500_000L, pathOrUri = "/Music/song.mp3"))
    }

    @Test
    fun shouldInclude_autoSkipsNonMusicFolders() {
        val filter = LocalScanFilter(minDurationSec = 0, minSizeKb = 0)
        assertFalse(filter.shouldInclude(120_000L, 2_000_000L, "/Android/media/com.whatsapp/WhatsApp Voice Notes/note.opus"))
        assertFalse(filter.shouldInclude(120_000L, 2_000_000L, "/Ringtones/bell.mp3"))
        assertTrue(filter.shouldInclude(120_000L, 2_000_000L, "/Music/Favorites/track.mp3"))
    }

    @Test
    fun shouldInclude_respectsUserExcludedFolders() {
        val filter = LocalScanFilter(
            minDurationSec = 0,
            minSizeKb = 0,
            excludedFolderTokens = setOf("podcasts/temp")
        )
        assertFalse(filter.shouldInclude(120_000L, 2_000_000L, "/Podcasts/Temp/ep1.mp3"))
        assertTrue(filter.shouldInclude(120_000L, 2_000_000L, "/Music/album/track.mp3"))
    }
}
