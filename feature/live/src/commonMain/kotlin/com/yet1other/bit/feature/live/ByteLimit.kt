package com.yet1other.bit.feature.live

/**
 * The byte counter of the Limits board. It shows from 80 % of the limit and counts the characters that still fit,
 * measured by the last character typed (Latin 1 byte, Cyrillic 2, emoji 4). Negative once over the limit.
 */
internal object ByteLimit {
    /** Characters left, or null below 80 % of [limit]. */
    fun charsLeft(text: String, limit: Int): Int? {
        val used = text.encodeToByteArray().size
        if (used * 5 < limit * 4) return null
        val perChar = lastCharBytes(text)
        val left = limit - used
        return if (left >= 0) left / perChar else -((-left + perChar - 1) / perChar)
    }

    private fun lastCharBytes(text: String): Int {
        if (text.isEmpty()) return 1
        val last = text.length - 1
        val pair = text[last].isLowSurrogate() && last > 0 && text[last - 1].isHighSurrogate()
        return text.substring(if (pair) last - 1 else last).encodeToByteArray().size
    }
}
