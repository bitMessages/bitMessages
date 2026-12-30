package com.yet1other.bit.feature.chat.emoji

import com.yet1other.bit.domain.chat.ReactionEmoji

/**
 * Emoji in a message's text, counted the way a person sees them: one skin-toned hand, one family joined with ZWJ, one
 * flag or one keycap is one emoji (one grapheme cluster), whatever its length in UTF-16.
 *
 * The rules follow UTS #51 closely enough for chat text, without the full Unicode tables:
 * - a pictograph from the supplementary planes is an emoji;
 * - a pictograph from the basic plane is an emoji only when it shows as one by default (the Emoji_Presentation set) or
 *   when VS16 (U+FE0F) follows it, so "©" or "☺" typed as text stay text;
 * - a pictograph may take VS16, a skin tone (U+1F3FB..U+1F3FF) and tag characters (the England flag), and may be joined
 *   to the next one with ZWJ (U+200D);
 * - two regional indicators make a flag; a digit, # or * with U+20E3 makes a keycap.
 */
internal object EmojiText {

    /** At most this many emoji show large (Big-emoji.dc.html: 1 at 64 sp, 2 at 48 sp, 3 at 40 sp). */
    const val MAX_BIG = 3

    /**
     * The emoji of [text], one string each, when it is one to [MAX_BIG] emoji alone; empty for any other text. Spaces
     * between them are dropped. A line break means no big emoji: a peer could otherwise make one row of any height.
     *
     * A peer chose this text, so each emoji must also pass [ReactionEmoji], as a reaction does: a sequence Unicode
     * recommends, at most 35 bytes, with no hidden tag characters.
     */
    fun bigEmoji(text: String): List<String> {
        val points = codePoints(text)
        val emoji = ArrayList<String>(MAX_BIG)
        var i = 0
        var chars = 0
        while (i < points.size) {
            if (isSpace(points[i])) {
                i++
                chars++
                continue
            }
            val end = emojiEnd(points, i)
            if (end == i || emoji.size == MAX_BIG) return emptyList()
            val from = chars
            while (i < end) chars += charCount(points[i++])
            val cluster = text.substring(from, chars)
            if (!ReactionEmoji.isValid(cluster)) return emptyList()
            emoji += cluster
        }
        return emoji
    }

    /**
     * [text] without its last character as a person sees it: a whole emoji (a family, a flag, a skin-toned hand), a
     * letter with its combining marks, or one code point. The emoji panel's backspace.
     */
    fun dropLast(text: String): String {
        if (text.isEmpty()) return text
        val points = codePoints(text)
        var i = 0
        var lastStart = 0
        while (i < points.size) {
            lastStart = i
            val end = emojiEnd(points, i)
            i = if (end > i) end else plainEnd(points, i)
        }
        var chars = 0
        for (k in 0 until lastStart) chars += charCount(points[k])
        return text.substring(0, chars)
    }

    /**
     * A text field's [text] with its [cursor]: both ends are the same offset, or the range is a selection; null is the
     * end. Offsets past the text (it was cleared meanwhile) count as its end.
     */
    data class Edit(val text: String, val cursor: IntRange?) {
        private val start = (cursor?.first ?: text.length).coerceIn(0, text.length)
        private val end = (cursor?.last ?: text.length).coerceIn(start, text.length)

        /** [emoji] in place of the selection or at the cursor, which moves after it. */
        fun insert(emoji: String): Edit = at(text.substring(0, start) + emoji)

        /** Without the selection, or without the whole emoji or letter before the cursor ([dropLast]). */
        fun deleteBackwards(): Edit {
            val head = text.substring(0, start)
            return at(if (start < end) head else dropLast(head))
        }

        private fun at(head: String) = Edit(head + text.substring(end), head.length..head.length)
    }

    /** Where the emoji that starts at [start] ends, or [start] when none starts there. */
    private fun emojiEnd(points: IntArray, start: Int): Int {
        val first = points[start]
        // A flag: two regional indicators.
        if (isRegional(first)) {
            return if (start + 1 < points.size && isRegional(points[start + 1])) start + 2 else start
        }
        // A keycap: 0-9, # or *, an optional VS16, then U+20E3.
        if (isKeycapBase(first)) {
            var i = start + 1
            if (i < points.size && points[i] == VS16) i++
            return if (i < points.size && points[i] == KEYCAP) i + 1 else start
        }
        var i = elementEnd(points, start)
        if (i == start) return start
        // ZWJ sequences: each joined part is a pictograph with its own modifiers.
        while (i + 1 < points.size && points[i] == ZWJ) {
            val next = elementEnd(points, i + 1, joined = true)
            if (next == i + 1) break
            i = next
        }
        return i
    }

    /** One pictograph with its VS16, skin tone and tags; [joined] after a ZWJ, where any pictograph counts. */
    private fun elementEnd(points: IntArray, start: Int, joined: Boolean = false): Int {
        val first = points[start]
        if (!isPictographic(first)) return start
        var i = start + 1
        var presented = joined || first >= 0x10000 || isBmpPresentation(first)
        if (i < points.size && points[i] == VS16) {
            presented = true
            i++
        } else if (i < points.size && points[i] == VS15) {
            // Text presentation was asked for: not an emoji.
            return start
        }
        if (i < points.size && isSkinTone(points[i])) {
            presented = true
            i++
        }
        while (i < points.size && isTag(points[i])) i++
        return if (presented) i else start
    }

    /** A code point with the combining marks that follow it. */
    private fun plainEnd(points: IntArray, start: Int): Int {
        var i = start + 1
        while (i < points.size && isCombining(points[i])) i++
        return i
    }

    private fun codePoints(text: String): IntArray {
        val out = IntArray(text.length)
        var n = 0
        var i = 0
        while (i < text.length) {
            val c = text[i]
            if (c.isHighSurrogate() && i + 1 < text.length && text[i + 1].isLowSurrogate()) {
                out[n++] = 0x10000 + ((c.code - 0xD800) shl 10) + (text[i + 1].code - 0xDC00)
                i += 2
            } else {
                out[n++] = c.code
                i++
            }
        }
        return out.copyOf(n)
    }

    private fun charCount(point: Int): Int = if (point >= 0x10000) 2 else 1

    private const val ZWJ = 0x200D
    private const val VS15 = 0xFE0E
    private const val VS16 = 0xFE0F
    private const val KEYCAP = 0x20E3

    private fun isSpace(p: Int) = p == 0x20 || p == 0x09 || p == 0xA0

    private fun isRegional(p: Int) = p in 0x1F1E6..0x1F1FF

    private fun isKeycapBase(p: Int) = p in 0x30..0x39 || p == 0x23 || p == 0x2A

    private fun isSkinTone(p: Int) = p in 0x1F3FB..0x1F3FF

    private fun isTag(p: Int) = p in 0xE0020..0xE007F

    private fun isCombining(p: Int) =
        p in 0x0300..0x036F ||
            p in 0x1AB0..0x1AFF ||
            p in 0x1DC0..0x1DFF ||
            p in 0x20D0..0x20FF ||
            p in 0xFE00..0xFE0F ||
            p in 0xFE20..0xFE2F ||
            p == ZWJ ||
            p == 0x200C

    /** Extended_Pictographic, as ranges; skin tones and regional indicators are handled on their own. */
    private fun isPictographic(p: Int): Boolean =
        when {
            p >= 0x10000 -> p in 0x1F300..0x1FAFF && !isSkinTone(p) || isEnclosedEmoji(p)
            else ->
                p == 0x00A9 ||
                    p == 0x00AE ||
                    p == 0x203C ||
                    p == 0x2049 ||
                    p == 0x2122 ||
                    p == 0x2139 ||
                    p in 0x2194..0x2199 ||
                    p in 0x21A9..0x21AA ||
                    p in 0x231A..0x231B ||
                    p == 0x2328 ||
                    p == 0x23CF ||
                    p in 0x23E9..0x23F3 ||
                    p in 0x23F8..0x23FA ||
                    p == 0x24C2 ||
                    p in 0x25AA..0x25AB ||
                    p == 0x25B6 ||
                    p == 0x25C0 ||
                    p in 0x25FB..0x25FE ||
                    p in 0x2600..0x27BF ||
                    p in 0x2934..0x2935 ||
                    p in 0x2B05..0x2B07 ||
                    p in 0x2B1B..0x2B1C ||
                    p == 0x2B50 ||
                    p == 0x2B55 ||
                    p == 0x3030 ||
                    p == 0x303D ||
                    p == 0x3297 ||
                    p == 0x3299
        }

    /**
     * The only emoji between U+1F000 and U+1F2FF. The rest of those blocks (mahjong and domino tiles, squared letters)
     * is text, though [ReactionEmoji] lets some of it through.
     */
    private fun isEnclosedEmoji(p: Int): Boolean =
        p == 0x1F004 ||
            p == 0x1F0CF ||
            p in 0x1F170..0x1F171 ||
            p in 0x1F17E..0x1F17F ||
            p == 0x1F18E ||
            p in 0x1F191..0x1F19A ||
            p in 0x1F201..0x1F202 ||
            p == 0x1F21A ||
            p == 0x1F22F ||
            p in 0x1F232..0x1F23A ||
            p in 0x1F250..0x1F251

    /** Basic-plane pictographs that show as emoji without VS16 (Emoji_Presentation=Yes). */
    private fun isBmpPresentation(p: Int): Boolean =
        p in 0x231A..0x231B ||
            p in 0x23E9..0x23EC ||
            p == 0x23F0 ||
            p == 0x23F3 ||
            p in 0x25FD..0x25FE ||
            p in 0x2614..0x2615 ||
            p in 0x2648..0x2653 ||
            p == 0x267F ||
            p == 0x2693 ||
            p == 0x26A1 ||
            p in 0x26AA..0x26AB ||
            p in 0x26BD..0x26BE ||
            p in 0x26C4..0x26C5 ||
            p == 0x26CE ||
            p == 0x26D4 ||
            p == 0x26EA ||
            p in 0x26F2..0x26F3 ||
            p == 0x26F5 ||
            p == 0x26FA ||
            p == 0x26FD ||
            p == 0x2705 ||
            p in 0x270A..0x270B ||
            p == 0x2728 ||
            p == 0x274C ||
            p == 0x274E ||
            p in 0x2753..0x2755 ||
            p == 0x2757 ||
            p in 0x2795..0x2797 ||
            p == 0x27B0 ||
            p == 0x27BF ||
            p in 0x2B1B..0x2B1C ||
            p == 0x2B50 ||
            p == 0x2B55
}
