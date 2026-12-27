package com.yet1other.bit.feature.groups

/** A field with a limit in bytes of UTF-8 (Limits board): it takes no more than fits, and says how much that is from 80 % on. */
internal object ByteLimit {
    /** Characters that still fit, measured by the last one typed (Latin 1 byte, Cyrillic 2, emoji 4); null below 80 % of [limit]. */
    fun charsLeft(text: String, limit: Int): Int? {
        val used = text.encodeToByteArray().size
        return if (used * 5 < limit * 4) null else (limit - used) / lastCharBytes(text)
    }

    /** [text] cut at the last whole code point that fits [limit] bytes, so a paste never splits a surrogate pair. */
    fun fit(text: String, limit: Int): String {
        var end = 0
        var bytes = 0
        while (end < text.length) {
            val pair = text[end].isHighSurrogate() && end + 1 < text.length && text[end + 1].isLowSurrogate()
            val next = if (pair) end + 2 else end + 1
            bytes += text.substring(end, next).encodeToByteArray().size
            if (bytes > limit) break
            end = next
        }
        return text.substring(0, end)
    }

    private fun lastCharBytes(text: String): Int {
        if (text.isEmpty()) return 1
        val last = text.lastIndex
        val pair = text[last].isLowSurrogate() && last > 0 && text[last - 1].isHighSurrogate()
        return text.substring(if (pair) last - 1 else last).encodeToByteArray().size
    }
}
