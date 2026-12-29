package com.yet1other.bit.feature.groups

/** A field with a limit in bytes of UTF-8 (Limits board): it takes no more than fits. */
internal object ByteLimit {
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
}
