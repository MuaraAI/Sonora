package com.muaraai.sonora.domain

data class LyricLine(
    val timestampMs: Long?,
    val text: String
)

object LrcParser {
    private val TIMESTAMP_REGEX = Regex("\\[(\\d{1,3}):(\\d{2})(?:[.,](\\d{1,3}))?]")
    private val METADATA_TAG_REGEX = Regex("^\\[(ar|ti|al|by|offset|length|re|ve):.*]$", RegexOption.IGNORE_CASE)

    fun parse(raw: String): List<LyricLine> {
        val lines = raw.lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .toList()
        if (lines.isEmpty()) return emptyList()

        val parsed = mutableListOf<LyricLine>()
        var foundTimestamp = false

        for (line in lines) {
            val matches = TIMESTAMP_REGEX.findAll(line).toList()
            if (matches.isEmpty()) {
                // Skip standard LRC metadata tags like [ar:Artist], [ti:Title]
                if (!METADATA_TAG_REGEX.matches(line)) {
                    parsed += LyricLine(timestampMs = null, text = line)
                }
                continue
            }
            foundTimestamp = true
            val text = line.replace(TIMESTAMP_REGEX, "").trim()
            if (text.isEmpty()) continue
            for (match in matches) {
                val min = match.groupValues[1].toLongOrNull() ?: 0L
                val sec = match.groupValues[2].toLongOrNull() ?: 0L
                val fracRaw = match.groupValues[3]
                val ms = when (fracRaw.length) {
                    1 -> (fracRaw.toLongOrNull() ?: 0L) * 100L
                    2 -> (fracRaw.toLongOrNull() ?: 0L) * 10L
                    3 -> fracRaw.toLongOrNull() ?: 0L
                    else -> 0L
                }
                parsed += LyricLine(
                    timestampMs = (min * 60L + sec) * 1000L + ms,
                    text = text
                )
            }
        }

        return if (foundTimestamp) {
            parsed.filter { it.timestampMs != null }.sortedBy { it.timestampMs }
        } else {
            parsed
        }
    }

    /**
     * Returns the active synced line index for [positionMs], or -1 if unsynced / before first line.
     */
    fun activeLineIndex(lines: List<LyricLine>, positionMs: Long): Int {
        if (lines.isEmpty()) return -1
        var active = -1
        for (i in lines.indices) {
            val ts = lines[i].timestampMs ?: return -1
            if (ts <= positionMs) {
                active = i
            } else {
                break
            }
        }
        return active
    }
}
