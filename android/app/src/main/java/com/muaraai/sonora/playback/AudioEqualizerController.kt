package com.muaraai.sonora.playback

import android.media.audiofx.Equalizer
import android.util.Log
import kotlin.math.roundToInt

enum class EqPreset(val label: String, val bandsDb: List<Int>) {
    FLAT("Flat", listOf(0, 0, 0, 0, 0)),
    BASS_BOOST("Bass", listOf(6, 4, 0, -1, 1)),
    VOCAL("Vocal", listOf(-2, 0, 4, 3, 1)),
    POP("Pop", listOf(-1, 2, 4, 2, -1)),
    ROCK("Rock", listOf(5, 3, -1, 3, 5)),
    CUSTOM("Custom", listOf(0, 0, 0, 0, 0))
}

data class EqSettings(
    val enabled: Boolean = false,
    val preset: EqPreset = EqPreset.FLAT,
    val bandsDb: List<Int> = EqPreset.FLAT.bandsDb
)

object EqMath {
    const val BAND_COUNT = 5
    const val MIN_DB = -12
    const val MAX_DB = 12
    val BAND_LABELS = listOf("60 Hz", "230 Hz", "910 Hz", "3.6 kHz", "14 kHz")

    fun normalizeBands(raw: List<Int>): List<Int> {
        return List(BAND_COUNT) { idx ->
            (raw.getOrNull(idx) ?: 0).coerceIn(MIN_DB, MAX_DB)
        }
    }

    fun parseBandsCsv(csv: String): List<Int> {
        if (csv.isBlank()) return EqPreset.FLAT.bandsDb
        val parsed = csv.split(",").mapNotNull { it.trim().toIntOrNull() }
        return if (parsed.size == BAND_COUNT) normalizeBands(parsed) else EqPreset.FLAT.bandsDb
    }

    fun toBandsCsv(bands: List<Int>): String = normalizeBands(bands).joinToString(",")

    fun dbToDeviceMillibel(db: Int, minMb: Short, maxMb: Short): Short {
        val clampedDb = db.coerceIn(MIN_DB, MAX_DB)
        val fraction = (clampedDb - MIN_DB).toFloat() / (MAX_DB - MIN_DB).toFloat()
        val mapped = minMb + (maxMb - minMb) * fraction
        return mapped.roundToInt().coerceIn(minMb.toInt(), maxMb.toInt()).toShort()
    }
}

/**
 * Process-local holder attaching Android's built-in [Equalizer] to ExoPlayer's audio session.
 * Never throws on OEM devices that disallow audio effects or expose fewer than 5 bands.
 */
object AudioEqualizerHolder {
    private const val TAG = "SonoraEQ"
    private var equalizer: Equalizer? = null
    private var attachedSessionId: Int = 0
    private var currentSettings: EqSettings = EqSettings()

    @Synchronized
    fun attachToSession(audioSessionId: Int) {
        if (audioSessionId <= 0) return
        if (attachedSessionId == audioSessionId && equalizer != null) {
            applyLocked()
            return
        }
        releaseLocked()
        runCatching {
            val eq = Equalizer(0, audioSessionId)
            equalizer = eq
            attachedSessionId = audioSessionId
            applyLocked()
        }.onFailure { err ->
            Log.w(TAG, "Equalizer unavailable for session $audioSessionId: ${err.message}")
            releaseLocked()
        }
    }

    @Synchronized
    fun updateSettings(settings: EqSettings) {
        currentSettings = settings.copy(bandsDb = EqMath.normalizeBands(settings.bandsDb))
        applyLocked()
    }

    @Synchronized
    fun release() {
        releaseLocked()
    }

    private fun applyLocked() {
        val eq = equalizer ?: return
        runCatching {
            eq.enabled = currentSettings.enabled
            if (!currentSettings.enabled) return
            val range = eq.bandLevelRange
            val minMb = range.getOrNull(0) ?: (-1500).toShort()
            val maxMb = range.getOrNull(1) ?: 1500.toShort()
            val bands = EqMath.normalizeBands(currentSettings.bandsDb)
            val deviceBands = eq.numberOfBands.toInt()
            val count = minOf(deviceBands, bands.size)
            for (i in 0 until count) {
                val level = EqMath.dbToDeviceMillibel(bands[i], minMb, maxMb)
                eq.setBandLevel(i.toShort(), level)
            }
        }.onFailure { err ->
            Log.w(TAG, "Failed applying EQ settings: ${err.message}")
        }
    }

    private fun releaseLocked() {
        runCatching { equalizer?.release() }
        equalizer = null
        attachedSessionId = 0
    }
}
