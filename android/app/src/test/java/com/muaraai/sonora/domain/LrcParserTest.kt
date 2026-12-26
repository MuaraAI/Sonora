package com.muaraai.sonora.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LrcParserTest {

    @Test
    fun parse_readsSyncedTimestampsAndSorts() {
        val raw = """
            [ti:Test Song]
            [00:12.50] Second line
            [00:05.00] First line
            [01:02.300] Third line
        """.trimIndent()

        val lines = LrcParser.parse(raw)
        assertEquals(3, lines.size)
        assertEquals(5_000L, lines[0].timestampMs)
        assertEquals("First line", lines[0].text)
        assertEquals(12_500L, lines[1].timestampMs)
        assertEquals(62_300L, lines[2].timestampMs)
    }

    @Test
    fun parse_fallsBackToPlainLinesWhenNoTimestamps() {
        val raw = "Line one\nLine two"
        val lines = LrcParser.parse(raw)
        assertEquals(2, lines.size)
        assertNull(lines[0].timestampMs)
    }

    @Test
    fun activeLineIndex_tracksPlaybackPosition() {
        val lines = LrcParser.parse("[00:05.00] A\n[00:15.00] B\n[00:30.00] C")
        assertEquals(-1, LrcParser.activeLineIndex(lines, 1_000L))
        assertEquals(0, LrcParser.activeLineIndex(lines, 5_000L))
        assertEquals(1, LrcParser.activeLineIndex(lines, 20_000L))
        assertEquals(2, LrcParser.activeLineIndex(lines, 45_000L))
    }
}
