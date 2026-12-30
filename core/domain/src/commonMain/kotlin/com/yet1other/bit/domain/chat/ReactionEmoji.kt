package com.yet1other.bit.domain.chat

/**
 * What may be a reaction (ADR-035): exactly one emoji, 1..[MAX_BYTES] bytes of UTF-8. A word in any script, ASCII
 * punctuation, invisible or direction characters (U+200B, U+202E, a lone U+FE0F), and several emoji in a row do not
 * pass, so a reaction chip never shows text a peer typed and one reaction is never a row of emoji.
 *
 * The check is on the shape of the sequence (UTS #51), with the code point tables of Unicode 15.1. One emoji is one of:
 * - a keycap: a digit, # or *, an optional U+FE0F, then U+20E3;
 * - a flag: two regional indicators that spell one of Unicode's recommended region flags (no "🇦🇦");
 * - a subdivision flag: U+1F3F4, the tag letters of England, Scotland or Wales, then the cancel tag U+E007F (the only
 *   tag sequences Unicode recommends, so tags cannot carry hidden text);
 * - one element: an Extended_Pictographic code point with at most one U+FE0F after it, or one skin tone U+1F3FB-1F3FF
 *   when Unicode gives that emoji tones ([ReactionEmojiData.MODIFIER_BASES]);
 * - two to [MAX_ZWJ_ELEMENTS] such elements joined by ZWJ U+200D that are one of Unicode's recommended ZWJ sequences,
 *   with skin tones only where Unicode has them ([ReactionEmojiData.ZWJ_SEQUENCES]); U+FE0F may be there or not.
 *
 * A single new emoji in a range Unicode keeps for future emoji passes (Extended_Pictographic covers those ranges); a
 * new kind of sequence does not until this check changes, which is a change to the decoder.
 */
object ReactionEmoji {
    /** The longest recommended emoji of Unicode 15.1, a kiss with two skin tones, is 35 B. */
    const val MAX_BYTES = 35

    fun isValid(emoji: String): Boolean {
        if (emoji.encodeToByteArray().size !in 1..MAX_BYTES) return false
        val points = codePoints(emoji) ?: return false
        return isKeycap(points) || isFlag(points) || isSubdivisionFlag(points) || isZwjSequence(points)
    }

    /** "1⃣" or "1️⃣": nothing else around it. */
    private fun isKeycap(points: List<Int>): Boolean =
        points.first() in KEYCAP_BASES &&
            (points == listOf(points.first(), KEYCAP) || points == listOf(points.first(), VS16, KEYCAP))

    private fun isFlag(points: List<Int>): Boolean =
        points.size == 2 &&
            points[0] in REGIONAL &&
            points[1] in REGIONAL &&
            "${letter(points[0])}${letter(points[1])}" in FLAGS

    private fun letter(regional: Int): Char = 'A' + (regional - REGIONAL.first)

    private fun isSubdivisionFlag(points: List<Int>): Boolean =
        points.size > 2 &&
            points.first() == BLACK_FLAG &&
            points.last() == CANCEL_TAG &&
            points.subList(1, points.size - 1) in SUBDIVISIONS

    private fun isZwjSequence(points: List<Int>): Boolean {
        val bases = ArrayList<Int>(MAX_ZWJ_ELEMENTS)
        val tones = ArrayList<Int?>(MAX_ZWJ_ELEMENTS)
        var i = 0
        while (true) {
            if (i == points.size || !isPictographic(points[i])) return false
            bases += points[i]
            i++
            var tone: Int? = null
            if (i < points.size && (points[i] == VS16 || points[i] in SKIN_TONES)) {
                if (points[i] != VS16) tone = points[i]
                i++
            }
            tones += tone
            if (bases.size > MAX_ZWJ_ELEMENTS) return false
            if (i == points.size) break
            if (points[i] != ZWJ) return false
            i++
        }
        if (bases.size == 1) return tones[0] == null || inRanges(bases[0], ReactionEmojiData.MODIFIER_BASES)
        val sequence = ZWJ_SEQUENCES[bases] ?: return false
        val toned = tones.indices.filter { tones[it] != null }
        if (toned.isEmpty()) return !sequence.tonedOnly
        if (toned != sequence.toneSlots) return false
        return !sequence.tonedOnly || toned.map { tones[it] }.toSet().size == toned.size
    }

    /** A recommended ZWJ sequence: which elements take a tone, and whether it exists only toned (distinct tones). */
    private class ZwjSequence(val toneSlots: List<Int>, val tonedOnly: Boolean)

    private val ZWJ_SEQUENCES: Map<List<Int>, ZwjSequence> by lazy {
        ReactionEmojiData.ZWJ_SEQUENCES.associate { line ->
            val parts = line.split(' ')
            val tonedOnly = parts.last() == "!"
            val elements = if (tonedOnly) parts.dropLast(1) else parts
            val bases = elements.map { it.removeSuffix("*").toInt(16) }
            bases to ZwjSequence(elements.indices.filter { elements[it].endsWith('*') }, tonedOnly)
        }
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

    private fun isPictographic(point: Int): Boolean = inRanges(point, PICTOGRAPHIC)

    /** [ranges] is sorted inclusive ranges (start, end, start, end, ...). */
    private fun inRanges(point: Int, ranges: IntArray): Boolean {
        var low = 0
        var high = ranges.size / 2 - 1
        while (low <= high) {
            val mid = (low + high) ushr 1
            when {
                point < ranges[2 * mid] -> high = mid - 1
                point > ranges[2 * mid + 1] -> low = mid + 1
                else -> return true
            }
        }
        return false
    }

    /** The longest recommended ZWJ sequences (a family of four, a kiss) have four elements. */
    private const val MAX_ZWJ_ELEMENTS = 4

    private const val ZWJ = 0x200D
    private const val VS16 = 0xFE0F
    private const val KEYCAP = 0x20E3
    private const val BLACK_FLAG = 0x1F3F4
    private const val CANCEL_TAG = 0xE007F
    private val KEYCAP_BASES = setOf('#'.code, '*'.code) + ('0'.code..'9'.code)
    private val REGIONAL = 0x1F1E6..0x1F1FF
    private val FLAGS: Set<String> = ReactionEmojiData.FLAGS.chunked(2).toHashSet()
    private val SKIN_TONES = 0x1F3FB..0x1F3FF

    /** England, Scotland and Wales as tag characters: each ASCII letter moved to U+E0000 + its code. */
    private val SUBDIVISIONS = listOf("gbeng", "gbsct", "gbwls").map { name -> name.map { 0xE0000 + it.code } }

    /** Extended_Pictographic, as sorted inclusive ranges (start, end, start, end, ...). */
    private val PICTOGRAPHIC =
        intArrayOf(
            0x00A9,
            0x00A9,
            0x00AE,
            0x00AE,
            0x203C,
            0x203C,
            0x2049,
            0x2049,
            0x2122,
            0x2122,
            0x2139,
            0x2139,
            0x2194,
            0x2199,
            0x21A9,
            0x21AA,
            0x231A,
            0x231B,
            0x2328,
            0x2328,
            0x2388,
            0x2388,
            0x23CF,
            0x23CF,
            0x23E9,
            0x23F3,
            0x23F8,
            0x23FA,
            0x24C2,
            0x24C2,
            0x25AA,
            0x25AB,
            0x25B6,
            0x25B6,
            0x25C0,
            0x25C0,
            0x25FB,
            0x25FE,
            0x2600,
            0x2605,
            0x2607,
            0x2612,
            0x2614,
            0x2685,
            0x2690,
            0x2705,
            0x2708,
            0x2712,
            0x2714,
            0x2714,
            0x2716,
            0x2716,
            0x271D,
            0x271D,
            0x2721,
            0x2721,
            0x2728,
            0x2728,
            0x2733,
            0x2734,
            0x2744,
            0x2744,
            0x2747,
            0x2747,
            0x274C,
            0x274C,
            0x274E,
            0x274E,
            0x2753,
            0x2755,
            0x2757,
            0x2757,
            0x2763,
            0x2767,
            0x2795,
            0x2797,
            0x27A1,
            0x27A1,
            0x27B0,
            0x27B0,
            0x27BF,
            0x27BF,
            0x2934,
            0x2935,
            0x2B05,
            0x2B07,
            0x2B1B,
            0x2B1C,
            0x2B50,
            0x2B50,
            0x2B55,
            0x2B55,
            0x3030,
            0x3030,
            0x303D,
            0x303D,
            0x3297,
            0x3297,
            0x3299,
            0x3299,
            0x1F000,
            0x1F0FF,
            0x1F10D,
            0x1F10F,
            0x1F12F,
            0x1F12F,
            0x1F16C,
            0x1F171,
            0x1F17E,
            0x1F17F,
            0x1F18E,
            0x1F18E,
            0x1F191,
            0x1F19A,
            0x1F1AD,
            0x1F1E5,
            0x1F201,
            0x1F20F,
            0x1F21A,
            0x1F21A,
            0x1F22F,
            0x1F22F,
            0x1F232,
            0x1F23A,
            0x1F23C,
            0x1F23F,
            0x1F249,
            0x1F3FA,
            0x1F400,
            0x1F53D,
            0x1F546,
            0x1F64F,
            0x1F680,
            0x1F6FF,
            0x1F774,
            0x1F77F,
            0x1F7D5,
            0x1F7FF,
            0x1F80C,
            0x1F80F,
            0x1F848,
            0x1F84F,
            0x1F85A,
            0x1F85F,
            0x1F888,
            0x1F88F,
            0x1F8AE,
            0x1F8FF,
            0x1F90C,
            0x1F93A,
            0x1F93C,
            0x1F945,
            0x1F947,
            0x1FAFF,
            0x1FC00,
            0x1FFFD,
        )
}
