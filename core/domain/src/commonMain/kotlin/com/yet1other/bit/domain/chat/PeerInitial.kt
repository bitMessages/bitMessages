package com.yet1other.bit.domain.chat

/**
 * The avatar letter of a peer's [ChatSummary.name] or [ChatHeader.name]: its first visible code point, whole (an emoji
 * above U+FFFF is two chars), upper-cased when it has a one-character upper case. Spaces and format characters (the
 * bidi marks a nickname may start with, zero-width spaces) are skipped. "?" when nothing is left.
 */
object PeerInitial {
    fun of(name: String): String {
        var i = 0
        while (i < name.length) {
            val c = name[i]
            val wide = c.isHighSurrogate() && i + 1 < name.length && name[i + 1].isLowSurrogate()
            if (wide) {
                // The tag characters (U+E0000..U+E0FFF) are invisible format characters too.
                if (name[i] != '\uDB40') return name.substring(i, i + 2)
                i += 2
                continue
            }
            if (!c.isWhitespace() && c.category != CharCategory.FORMAT) {
                val upper = c.uppercase()
                return if (upper.length == 1) upper else c.toString()
            }
            i++
        }
        return "?"
    }
}
