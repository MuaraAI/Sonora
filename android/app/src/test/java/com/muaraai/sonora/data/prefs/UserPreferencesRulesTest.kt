package com.muaraai.sonora.data.prefs

import org.junit.Assert.assertEquals
import org.junit.Test

class UserPreferencesRulesTest {

    @Test
    fun togglePin_capsAtFourMostRecent() {
        var pinned = emptyList<Long>()
        pinned = PinnedPlaylistRules.togglePin(pinned, 1L)
        pinned = PinnedPlaylistRules.togglePin(pinned, 2L)
        pinned = PinnedPlaylistRules.togglePin(pinned, 3L)
        pinned = PinnedPlaylistRules.togglePin(pinned, 4L)
        pinned = PinnedPlaylistRules.togglePin(pinned, 5L)

        assertEquals(listOf(5L, 4L, 3L, 2L), pinned)
    }

    @Test
    fun togglePin_removesAlreadyPinnedId() {
        val updated = PinnedPlaylistRules.togglePin(listOf(10L, 20L, 30L), 20L)
        assertEquals(listOf(10L, 30L), updated)
    }

    @Test
    fun normalizeZoneId_acceptsValidAndFallsBackOnInvalid() {
        assertEquals("Asia/Jakarta", PinnedPlaylistRules.normalizeZoneId("Asia/Jakarta", "UTC"))
        assertEquals("UTC", PinnedPlaylistRules.normalizeZoneId("Not/A_Zone", "UTC"))
        assertEquals("UTC", PinnedPlaylistRules.normalizeZoneId("", "UTC"))
    }
}
