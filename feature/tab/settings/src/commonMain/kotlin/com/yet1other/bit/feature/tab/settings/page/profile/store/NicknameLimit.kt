package com.yet1other.bit.feature.tab.settings.page.profile.store

import com.yet1other.bit.domain.identity.Nickname

/**
 * The nickname field's hard stop and counter (Limits board): the limit is [Nickname.MAX_BYTES] of UTF-8, people count
 * characters. Characters are code points here, so a cut never splits a surrogate pair (an emoji).
 */
internal object NicknameLimit {
    private const val MAX_BYTES = Nickname.MAX_BYTES

    /** The counter shows from 80% of the limit. */
    private const val COUNTER_FROM_PERCENT = 80

    /** [text] cut at the last whole character that fits (a paste is cut, typing stops). */
    fun cut(text: String): String {
        var bytes = 0
        var index = 0
        while (index < text.length) {
            val pair = isPair(text, index)
            val size = if (pair) 4 else charSize(text[index])
            if (bytes + size > MAX_BYTES) return text.substring(0, index)
            bytes += size
            index += if (pair) 2 else 1
        }
        return text
    }

    /**
     * Characters you can still type: bytes left ÷ bytes of the last character typed (Latin 1, Cyrillic 2, emoji 4).
     * Null below 80% of the limit, where the field shows no counter.
     */
    fun left(text: String): Int? {
        val bytes = utf8Size(text)
        if (bytes * 100 < MAX_BYTES * COUNTER_FROM_PERCENT) return null
        val last =
            when {
                text.length >= 2 && isPair(text, text.length - 2) -> 4
                text.isNotEmpty() -> charSize(text.last())
                else -> 1
            }
        return (MAX_BYTES - bytes).coerceAtLeast(0) / last
    }

    private fun utf8Size(text: String): Int {
        var bytes = 0
        var index = 0
        while (index < text.length) {
            if (isPair(text, index)) {
                bytes += 4
                index += 2
            } else {
                bytes += charSize(text[index])
                index++
            }
        }
        return bytes
    }

    private fun isPair(text: String, index: Int): Boolean =
        text[index].isHighSurrogate() && index + 1 < text.length && text[index + 1].isLowSurrogate()

    /** A lone surrogate is encoded as U+FFFD, 3 bytes. */
    private fun charSize(char: Char): Int =
        when {
            char.code < 0x80 -> 1
            char.code < 0x800 -> 2
            else -> 3
        }
}
