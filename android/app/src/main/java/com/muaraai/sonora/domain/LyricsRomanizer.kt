package com.muaraai.sonora.domain

/**
 * Lightweight zero-dependency offline romanizer for Korean (Hangul -> Revised
 * Romanization) and Japanese (Hiragana / Katakana -> Hepburn Romaji).
 * Returns null for Latin-only lines so English/Indonesian lyrics stay untouched.
 */
object LyricsRomanizer {
    private val hangulInitials = arrayOf(
        "g", "kk", "n", "d", "tt", "r", "m", "b", "pp", "s", "ss", "",
        "j", "jj", "ch", "k", "t", "p", "h"
    )
    private val hangulMedials = arrayOf(
        "a", "ae", "ya", "yae", "eo", "e", "yeo", "ye", "o", "wa", "wae",
        "oe", "yo", "u", "wo", "we", "wi", "yu", "eu", "ui", "i"
    )
    private val hangulFinals = arrayOf(
        "", "k", "k", "k", "n", "n", "n", "t", "l", "k", "m", "l", "l", "l",
        "p", "l", "m", "p", "p", "t", "t", "ng", "t", "t", "k", "t", "p", "t"
    )

    private val digraphs = mapOf(
        "きゃ" to "kya", "きゅ" to "kyu", "きょ" to "kyo",
        "ぎゃ" to "gya", "ぎゅ" to "gyu", "ぎょ" to "gyo",
        "しゃ" to "sha", "しゅ" to "shu", "しょ" to "sho",
        "じゃ" to "ja", "じゅ" to "ju", "じょ" to "jo",
        "ぢゃ" to "ja", "ぢゅ" to "ju", "ぢょ" to "jo",
        "ちゃ" to "cha", "ちゅ" to "chu", "ちょ" to "cho",
        "にゃ" to "nya", "にゅ" to "nyu", "にょ" to "nyo",
        "ひゃ" to "hya", "ひゅ" to "hyu", "ひょ" to "hyo",
        "びゃ" to "bya", "びゅ" to "byu", "びょ" to "byo",
        "ぴゃ" to "pya", "ぴゅ" to "pyu", "ぴょ" to "pyo",
        "みゃ" to "mya", "みゅ" to "myu", "みょ" to "myo",
        "りゃ" to "rya", "りゅ" to "ryu", "りょ" to "ryo"
    )

    private val singles = mapOf(
        'あ' to "a", 'ぁ' to "a", 'い' to "i", 'ぃ' to "i", 'う' to "u", 'ぅ' to "u",
        'え' to "e", 'ぇ' to "e", 'お' to "o", 'ぉ' to "o",
        'か' to "ka", 'き' to "ki", 'く' to "ku", 'け' to "ke", 'こ' to "ko",
        'が' to "ga", 'ぎ' to "gi", 'ぐ' to "gu", 'げ' to "ge", 'ご' to "go",
        'さ' to "sa", 'し' to "shi", 'す' to "su", 'せ' to "se", 'そ' to "so",
        'ざ' to "za", 'じ' to "ji", 'ず' to "zu", 'ぜ' to "ze", 'ぞ' to "zo",
        'た' to "ta", 'ち' to "chi", 'つ' to "tsu", 'て' to "te", 'と' to "to",
        'だ' to "da", 'ぢ' to "ji", 'づ' to "zu", 'で' to "de", 'ど' to "do",
        'な' to "na", 'に' to "ni", 'ぬ' to "nu", 'ね' to "ne", 'の' to "no",
        'は' to "ha", 'ひ' to "hi", 'ふ' to "fu", 'へ' to "he", 'ほ' to "ho",
        'ば' to "ba", 'び' to "bi", 'ぶ' to "bu", 'べ' to "be", 'ぼ' to "bo",
        'ぱ' to "pa", 'ぴ' to "pi", 'ぷ' to "pu", 'ぺ' to "pe", 'ぽ' to "po",
        'ま' to "ma", 'み' to "mi", 'む' to "mu", 'め' to "me", 'も' to "mo",
        'や' to "ya", 'ゃ' to "ya", 'ゆ' to "yu", 'ゅ' to "yu", 'よ' to "yo", 'ょ' to "yo",
        'ら' to "ra", 'り' to "ri", 'る' to "ru", 'れ' to "re", 'ろ' to "ro",
        'わ' to "wa", 'ゎ' to "wa", 'ゐ' to "i", 'ゑ' to "e", 'を' to "o", 'ん' to "n",
        'ゔ' to "vu"
    )

    fun hasRomanizableScript(text: String): Boolean {
        for (c in text) {
            val cp = c.code
            if (cp in 0xAC00..0xD7A3 || cp in 0x3041..0x3096 || cp in 0x30A1..0x30F6) {
                return true
            }
        }
        return false
    }

    fun romanizeLine(text: String): String? {
        if (!hasRomanizableScript(text)) return null
        val sb = StringBuilder(text.length * 2)
        var i = 0
        var lastVowel: Char? = null
        var geminate = false

        while (i < text.length) {
            val c = text[i]
            val cp = c.code
            if (cp in 0xAC00..0xD7A3) {
                val sIdx = cp - 0xAC00
                sb.append(hangulInitials[sIdx / (21 * 28)])
                sb.append(hangulMedials[(sIdx % (21 * 28)) / 28])
                sb.append(hangulFinals[sIdx % 28])
                val last = sb.lastOrNull()
                lastVowel = if (last != null && last in "aeiou") last else null
                geminate = false
                i++
                continue
            }

            val hira = if (cp in 0x30A1..0x30F6) (cp - 0x60).toChar() else c
            if (hira == 'っ') {
                geminate = true
                i++
                continue
            }
            if (c == 'ー') {
                if (lastVowel != null) sb.append(lastVowel)
                geminate = false
                i++
                continue
            }

            if (i + 1 < text.length) {
                val nextCp = text[i + 1].code
                val nextHira = if (nextCp in 0x30A1..0x30F6) (nextCp - 0x60).toChar() else text[i + 1]
                val di = digraphs["$hira$nextHira"]
                if (di != null) {
                    appendWithGeminate(sb, di, geminate)
                    geminate = false
                    lastVowel = di.lastOrNull()?.takeIf { it in "aeiou" }
                    i += 2
                    continue
                }
            }

            val rom = singles[hira]
            if (rom != null) {
                appendWithGeminate(sb, rom, geminate)
                geminate = false
                lastVowel = rom.lastOrNull()?.takeIf { it in "aeiou" }
                i++
                continue
            }

            geminate = false
            lastVowel = null
            sb.append(c)
            i++
        }

        val out = sb.toString().trim()
        return if (out.isEmpty() || out == text.trim()) null else out
    }

    private fun appendWithGeminate(sb: StringBuilder, rom: String, geminate: Boolean) {
        if (geminate && rom.isNotEmpty()) {
            val first = rom[0]
            if (rom.startsWith("ch")) sb.append('t')
            else if (first !in "aeiou") sb.append(first)
        }
        sb.append(rom)
    }
}
