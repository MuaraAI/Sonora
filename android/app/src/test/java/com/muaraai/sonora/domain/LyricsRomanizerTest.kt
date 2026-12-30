package com.muaraai.sonora.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LyricsRomanizerTest {
    @Test
    fun romanizesKoreanHangul() {
        assertEquals("saranghae", LyricsRomanizer.romanizeLine("사랑해"))
        assertEquals("Hey da itneun geoya", LyricsRomanizer.romanizeLine("Hey 다 있는 거야"))
    }

    @Test
    fun romanizesJapaneseKana() {
        assertEquals("sakura", LyricsRomanizer.romanizeLine("さくら"))
        assertEquals("koohii", LyricsRomanizer.romanizeLine("コーヒー"))
        assertEquals("matte", LyricsRomanizer.romanizeLine("まって"))
        assertEquals("shashin", LyricsRomanizer.romanizeLine("しゃしん"))
    }

    @Test
    fun skipsLatinLyrics() {
        assertNull(LyricsRomanizer.romanizeLine("Segala hal ku upayakan untuk melindungi"))
    }
}
