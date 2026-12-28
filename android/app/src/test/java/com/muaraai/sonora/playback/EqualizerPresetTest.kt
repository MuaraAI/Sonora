package com.muaraai.sonora.playback

import org.junit.Assert.assertEquals
import org.junit.Test

class EqualizerPresetTest {
    @Test
    fun normalizeBandsClampsAndPadsToFiveBands() {
        val result = EqMath.normalizeBands(listOf(-20, 3, 18))
        assertEquals(listOf(-12, 3, 12, 0, 0), result)
    }

    @Test
    fun csvRoundTripPreservesBandValues() {
        val original = listOf(6, 4, 0, -1, 1)
        val csv = EqMath.toBandsCsv(original)
        assertEquals("6,4,0,-1,1", csv)
        assertEquals(original, EqMath.parseBandsCsv(csv))
    }

    @Test
    fun malformedCsvFallsBackToFlat() {
        assertEquals(EqPreset.FLAT.bandsDb, EqMath.parseBandsCsv("1,2,bad"))
        assertEquals(EqPreset.FLAT.bandsDb, EqMath.parseBandsCsv(""))
    }

    @Test
    fun dbToDeviceMillibelMapsEndpointsAndCenter() {
        assertEquals((-1500).toShort(), EqMath.dbToDeviceMillibel(-12, -1500, 1500))
        assertEquals(0.toShort(), EqMath.dbToDeviceMillibel(0, -1500, 1500))
        assertEquals(1500.toShort(), EqMath.dbToDeviceMillibel(12, -1500, 1500))
    }
}
