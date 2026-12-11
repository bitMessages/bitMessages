package com.yet1other.bit.data.live

/**
 * Received Live text and nicknames made safe to show (review 2026-12-11 M3 1.2, finding 9). The wire accepts any
 * strict UTF-8, so a peer can send control characters, whitespace-only text, or bidi controls that reorder what a
 * reader sees ("Alex" followed by U+202E). Before a row is written:
 * - C0 and C1 controls and DEL go, except a line break in a message; a tab becomes a space;
 * - the bidi controls (U+061C, U+200E, U+200F, U+202A-U+202E, U+2066-U+2069) go;
 * - the result is trimmed; nothing left means no text.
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
        return text.ifEmpty { null }
    }

    private fun Char.isBidiControl(): Boolean =
        this == '؜' || this == '‎' || this == '‏' || this in '‪'..'‮' || this in '⁦'..'⁩'
}
