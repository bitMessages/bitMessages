package com.yet1other.bit.data.text

/**
 * Received text and nicknames made safe to show (review 2026-12-11 M3 1.2, finding 9). The wire accepts any
 * strict UTF-8, so a peer can send control characters, whitespace-only text, or bidi controls that reorder what a
 * reader sees ("Alex" followed by U+202E). The Live area cleans before it writes a row, a peer's nickname is cleaned when
 * it is read:
 * - C0 and C1 controls and DEL go, except a line break in a message; a tab becomes a space;
 * - the bidi embedding and override controls (U+202A-U+202E) and the isolates (U+2066-U+2069) go: they can reorder
 *   what follows them, which is how "Alex" + U+202E spoofs a name;
 * - the bidi marks U+200E (LRM), U+200F (RLM) and U+061C (ALM) stay: they only set the direction of the neutral
 *   characters next to them (punctuation, digits, spaces), and right-to-left writers use them so that "!" or "123"
 *   lands on the right side of Arabic or Hebrew text. Removing them would misplace that punctuation;
 * - right-to-left letters are never touched;
 * - the result is trimmed; a result with nothing visible means no text: only spaces and the default-ignorable code
 *   points of [invisible] (zero-width space, word joiner, the bidi marks, variation selectors, the Hangul fillers,
 *   the braille blank and the like, review 2026-12-11 M3 1.4 finding 3). They are kept inside visible text, as
 *   typed; the Live mapper drops them only to compare nicknames.
 */
internal object DisplayText {

    /** The message text to keep, or null when nothing visible is left. */
    fun message(raw: String): String? = clean(raw, keepLineBreaks = true)

    /** The nickname to show, or null when nothing visible is left. A nickname is one line. */
    fun nickname(raw: String): String? = clean(raw, keepLineBreaks = false)

    private fun clean(raw: String, keepLineBreaks: Boolean): String? {
        val text = buildString(raw.length) {
            for (c in raw) {
                when {
                    c == '\n' -> append(if (keepLineBreaks) '\n' else ' ')
                    c == '\t' -> append(' ')
                    c.isISOControl() || c.isBidiControl() -> Unit
                    else -> append(c)
                }
            }
        }.trim()
        return text.takeIf { it.hasVisible() }
    }

    private fun Char.isBidiControl(): Boolean = this in '\u202A'..'\u202E' || this in '\u2066'..'\u2069'

    private fun String.hasVisible(): Boolean {
        var i = 0
        while (i < length) {
            val high = this[i]
            val cp = if (high.isHighSurrogate() && i + 1 < length && this[i + 1].isLowSurrogate()) {
                0x10000 + ((high.code - 0xD800) shl 10) + (this[i + 1].code - 0xDC00)
            } else {
                high.code
            }
            i += if (cp >= 0x10000) 2 else 1
            if (!high.isWhitespace() && !invisible(cp)) return true
        }
        return false
    }

    /**
     * Unicode's Default_Ignorable_Code_Point (ICU 79, Unicode 18), plus U+2800 BRAILLE PATTERN BLANK, which renders
     * as nothing but is a symbol. They render as nothing, so a name made of them looks empty.
     */
    fun invisible(cp: Int): Boolean = INVISIBLE.any { cp in it }

    private val INVISIBLE = listOf(
        0x00AD..0x00AD, 0x034F..0x034F, 0x061C..0x061C, 0x115F..0x1160, 0x17B4..0x17B5, 0x180B..0x180F,
        0x200B..0x200F, 0x202A..0x202E, 0x2060..0x206F, 0x2800..0x2800, 0x3164..0x3164, 0xFE00..0xFE0F,
        0xFEFF..0xFEFF, 0xFFA0..0xFFA0, 0xFFF0..0xFFF8, 0x1BCA0..0x1BCA3, 0x1D173..0x1D17A, 0xE0000..0xE0FFF,
    )
}
