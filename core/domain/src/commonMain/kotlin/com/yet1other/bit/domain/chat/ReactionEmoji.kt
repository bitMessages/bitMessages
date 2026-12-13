package com.yet1other.bit.domain.chat

/**
 * What may be a reaction (ADR-035): one emoji, 1..[MAX_BYTES] bytes of UTF-8, built only from Unicode emoji code
 * points. Any emoji fits, including skin tones, flags (regional indicator pairs and tag sequences), ZWJ sequences and
 * keycaps (a digit, # or * with U+20E3). A word in any script, ASCII punctuation, and invisible or direction
 * characters (U+200B, U+202E, a lone U+FE0F) do not, so a reaction chip never shows text a peer typed.
 *
 * The emoji code points are Extended_Pictographic and the regional indicators (Unicode 15.1 emoji-data.txt); the
 * only other code points allowed are the parts that build a sequence: ZWJ U+200D, U+FE0F, the skin tones
 * U+1F3FB-1F3FF, the tags U+E0020-E007F and U+20E3. A sequence starts with an emoji or a keycap base.
 */
object ReactionEmoji {
    const val MAX_BYTES = 32

    fun isValid(emoji: String): Boolean {
        if (emoji.encodeToByteArray().size !in 1..MAX_BYTES) return false
        val points = codePoints(emoji) ?: return false
        val first = points.first()
        if (first in KEYCAP_BASES) {
            // "1⃣" or "1️⃣": nothing else around it.
            return points == listOf(first, KEYCAP) || points == listOf(first, VS16, KEYCAP)
        }
        if (!isPictographic(first) && first !in REGIONAL) return false
        var hasEmoji = false
        for (point in points) {
            when {
                isPictographic(point) || point in REGIONAL -> hasEmoji = true
                point == ZWJ || point == VS16 || point in SKIN_TONES || point in TAGS -> Unit
                else -> return false
            }
        }
        return hasEmoji
    }

    /** Null when the string has an unpaired surrogate. */
    private fun codePoints(text: String): List<Int>? {
        val points = ArrayList<Int>(text.length)
        var i = 0
        while (i < text.length) {
            val c = text[i]
            if (c.isHighSurrogate()) {
                if (i + 1 >= text.length || !text[i + 1].isLowSurrogate()) return null
                points += 0x10000 + ((c.code - 0xD800) shl 10) + (text[i + 1].code - 0xDC00)
                i += 2
            } else {
                if (c.isLowSurrogate()) return null
                points += c.code
                i += 1
            }
        }
        return points.takeIf { it.isNotEmpty() }
    }

    private fun isPictographic(point: Int): Boolean {
        var low = 0
        var high = PICTOGRAPHIC.size / 2 - 1
        while (low <= high) {
            val mid = (low + high) ushr 1
            when {
                point < PICTOGRAPHIC[2 * mid] -> high = mid - 1
                point > PICTOGRAPHIC[2 * mid + 1] -> low = mid + 1
                else -> return true
            }
        }
        return false
    }

    private const val ZWJ = 0x200D
    private const val VS16 = 0xFE0F
    private const val KEYCAP = 0x20E3
    private val KEYCAP_BASES = setOf('#'.code, '*'.code) + ('0'.code..'9'.code)
    private val REGIONAL = 0x1F1E6..0x1F1FF
    private val SKIN_TONES = 0x1F3FB..0x1F3FF
    private val TAGS = 0xE0020..0xE007F

    /** Extended_Pictographic, as sorted inclusive ranges (start, end, start, end, ...). */
    private val PICTOGRAPHIC = intArrayOf(
        0x00A9, 0x00A9, 0x00AE, 0x00AE, 0x203C, 0x203C, 0x2049, 0x2049, 0x2122, 0x2122, 0x2139, 0x2139,
        0x2194, 0x2199, 0x21A9, 0x21AA, 0x231A, 0x231B, 0x2328, 0x2328, 0x2388, 0x2388, 0x23CF, 0x23CF,
        0x23E9, 0x23F3, 0x23F8, 0x23FA, 0x24C2, 0x24C2, 0x25AA, 0x25AB, 0x25B6, 0x25B6, 0x25C0, 0x25C0,
        0x25FB, 0x25FE, 0x2600, 0x2605, 0x2607, 0x2612, 0x2614, 0x2685, 0x2690, 0x2705, 0x2708, 0x2712,
        0x2714, 0x2714, 0x2716, 0x2716, 0x271D, 0x271D, 0x2721, 0x2721, 0x2728, 0x2728, 0x2733, 0x2734,
        0x2744, 0x2744, 0x2747, 0x2747, 0x274C, 0x274C, 0x274E, 0x274E, 0x2753, 0x2755, 0x2757, 0x2757,
        0x2763, 0x2767, 0x2795, 0x2797, 0x27A1, 0x27A1, 0x27B0, 0x27B0, 0x27BF, 0x27BF, 0x2934, 0x2935,
        0x2B05, 0x2B07, 0x2B1B, 0x2B1C, 0x2B50, 0x2B50, 0x2B55, 0x2B55, 0x3030, 0x3030, 0x303D, 0x303D,
        0x3297, 0x3297, 0x3299, 0x3299,
        0x1F000, 0x1F0FF, 0x1F10D, 0x1F10F, 0x1F12F, 0x1F12F, 0x1F16C, 0x1F171, 0x1F17E, 0x1F17F,
        0x1F18E, 0x1F18E, 0x1F191, 0x1F19A, 0x1F1AD, 0x1F1E5, 0x1F201, 0x1F20F, 0x1F21A, 0x1F21A,
        0x1F22F, 0x1F22F, 0x1F232, 0x1F23A, 0x1F23C, 0x1F23F, 0x1F249, 0x1F3FA, 0x1F400, 0x1F53D,
        0x1F546, 0x1F64F, 0x1F680, 0x1F6FF, 0x1F774, 0x1F77F, 0x1F7D5, 0x1F7FF, 0x1F80C, 0x1F80F,
        0x1F848, 0x1F84F, 0x1F85A, 0x1F85F, 0x1F888, 0x1F88F, 0x1F8AE, 0x1F8FF, 0x1F90C, 0x1F93A,
        0x1F93C, 0x1F945, 0x1F947, 0x1FAFF, 0x1FC00, 0x1FFFD,
    )
}
