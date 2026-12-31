package com.yet1other.bit.domain.group

import com.yet1other.bit.domain.peer.InvisibleText

object GroupLimits {
    /** You included (ADR-061). A list of up to [MAX_LIST] from a later version is taken as it is. */
    const val MAX_MEMBERS = 50
    const val MAX_LIST = 255
    const val MAX_NAME_BYTES = 48

    /** They reorder what stands around the name. */
    private val DIRECTION = ('\u200E'..'\u200F') + ('\u202A'..'\u202E') + ('\u2066'..'\u2069') + '\u061C'

    /**
     * The name to store, or null when nothing visible is left of it or it is over [MAX_NAME_BYTES]. Line breaks and
     * controls become spaces, direction characters go. A list is taken only when its name is what this makes of it, so
     * every phone must come to the same: fixed tables only, nothing that depends on the Unicode version of the system
     * (no NFKC as in [com.yet1other.bit.domain.identity.Nickname]).
     */
    fun normalizeName(raw: String): String? {
        val name =
            raw.filterNot { it in DIRECTION }
                .map { if (it.isISOControl() || it == '\u2028' || it == '\u2029') ' ' else it }
                .joinToString("")
                .trim()
        return name.takeIf { hasVisible(it) && it.encodeToByteArray().size <= MAX_NAME_BYTES }
    }

    private fun hasVisible(name: String): Boolean {
        var i = 0
        while (i < name.length) {
            val pair = name[i].isHighSurrogate() && i + 1 < name.length && name[i + 1].isLowSurrogate()
            val point =
                if (pair) 0x10000 + ((name[i].code - 0xD800) shl 10) + (name[i + 1].code - 0xDC00) else name[i].code
            if (!name[i].isWhitespace() && !InvisibleText.contains(point)) return true
            i += if (pair) 2 else 1
        }
        return false
    }
}
