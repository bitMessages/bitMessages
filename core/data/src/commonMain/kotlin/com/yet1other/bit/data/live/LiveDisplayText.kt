package com.yet1other.bit.data.live

/**
 * Received Live text and nicknames made safe to show (review 2026-12-11 M3 1.2, finding 9). The wire accepts any
 * strict UTF-8, so a peer can send control characters, whitespace-only text, or bidi controls that reorder what a
 * reader sees ("Alex" followed by U+202E). Before a row is written:
 * - C0 and C1 controls and DEL go, except a line break in a message; a tab becomes a space;
 * - the bidi embedding and override controls (U+202A-U+202E) and the isolates (U+2066-U+2069) go: they can reorder
 *   what follows them, which is how "Alex" + U+202E spoofs a name;
 * - the bidi marks U+200E (LRM), U+200F (RLM) and U+061C (ALM) stay: they only set the direction of the neutral
 *   characters next to them (punctuation, digits, spaces), and right-to-left writers use them so that "!" or "123"
 *   lands on the right side of Arabic or Hebrew text. Removing them would misplace that punctuation;
 * - right-to-left letters are never touched;
 * - the result is trimmed; a result with nothing but marks and spaces means no text.
 */
internal object LiveDisplayText {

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
        return text.takeUnless { it.all { c -> c.isWhitespace() || c.isBidiMark() } }
    }

    private fun Char.isBidiControl(): Boolean = this in '\u202A'..'\u202E' || this in '\u2066'..'\u2069'

    private fun Char.isBidiMark(): Boolean = this == '\u200E' || this == '\u200F' || this == '\u061C'
}
