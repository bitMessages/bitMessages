package com.yet1other.bit.domain.identity

import com.yet1other.bit.domain.peer.InvisibleText
import com.yet1other.bit.domain.peer.NicknameTail

/**
 * Nickname rules (C1, §5.8, ADR-055 §2): one line, at most 32 bytes of UTF-8, no "#", which belongs to the code after
 * the name. Not unique. Every form of the same text becomes one (NFKC: wide letters, digits and "\uFF03" become ASCII),
 * and format characters (category Cf) go, as they are invisible and some reorder what follows. The two joiners stay:
 * U+200D holds emoji such as a profession together, and Persian and other scripts are misspelt without U+200C.
 */
object Nickname {
    const val MAX_BYTES = 32

    /** What you typed, as it is stored and announced; null when it is not a nickname (see [check]). */
    fun normalize(raw: String): String? = (check(raw) as? NicknameCheck.Valid)?.nickname

    /** What you typed, with the reason when it cannot be used. */
    fun check(raw: String): NicknameCheck {
        val nickname = canonical(raw)
        return when {
            !hasVisible(nickname) -> NicknameCheck.Empty
            '#' in nickname -> NicknameCheck.HasNumberSign
            nickname.encodeToByteArray().size > MAX_BYTES -> NicknameCheck.TooLong
            else -> NicknameCheck.Valid(nickname)
        }
    }

    /**
     * A nickname that did not come through [normalize] here, from a peer or stored by an older build, made safe to
     * show: a tail that looks like a code goes, and every other "#". Null when nothing visible is left.
     */
    fun shown(received: String): String? =
        // Composed again: what stood around a "#" may join now.
        NicknameTail.cut(canonical(received))?.replace("#", "")?.let(::nfkc)?.trim()?.takeIf(::hasVisible)

    /**
     * Your stored nickname as it is announced: one of an older build is repaired, never held back, as others see nobody
     * without an announce. When nothing is left of it ("#3F2A") this is [NAMELESS], and others see your code alone.
     */
    fun announced(stored: String): String {
        val nickname = shown(stored) ?: return NAMELESS
        var end = nickname.length
        while (nickname.substring(0, end).encodeToByteArray().size > MAX_BYTES) {
            end -= if (end > 1 && nickname[end - 1].isLowSurrogate() && nickname[end - 2].isHighSurrogate()) 2 else 1
        }
        return nickname.substring(0, end).trim().takeIf(::hasVisible) ?: NAMELESS
    }

    private fun canonical(raw: String): String {
        val text = StringBuilder(raw.length)
        raw.forEachCodePoint { codePoint, from, to ->
            when {
                codePoint == '\n'.code || codePoint == '\r'.code || codePoint == '\t'.code -> text.append(' ')
                codePoint == LINE_SEPARATOR || codePoint == PARAGRAPH_SEPARATOR -> text.append(' ')
                codePoint == MUSIC_SHARP || codePoint == VIEWDATA_SQUARE -> text.append('#')
                codePoint == ZWNJ || codePoint == ZWJ -> text.append(raw, from, to)
                isControlOrFormat(codePoint) -> Unit
                else -> text.append(raw, from, to)
            }
        }
        return nfkc(text.toString()).trim()
    }

    private fun isControlOrFormat(codePoint: Int): Boolean =
        if (codePoint < 0x10000) {
            codePoint in NEWER_FORMAT ||
                codePoint.toChar().category.let { it == CharCategory.CONTROL || it == CharCategory.FORMAT }
        } else {
            FORMAT_ABOVE_BMP.any { codePoint in it }
        }

    private fun hasVisible(text: String): Boolean {
        var visible = false
        text.forEachCodePoint { codePoint, from, _ ->
            // A combining mark alone has nothing to sit on.
            val mark =
                text[from].category.let { it == CharCategory.NON_SPACING_MARK || it == CharCategory.ENCLOSING_MARK }
            if (!mark && !text[from].isWhitespace() && !InvisibleText.contains(codePoint)) visible = true
        }
        return visible
    }

    private inline fun String.forEachCodePoint(action: (codePoint: Int, from: Int, to: Int) -> Unit) {
        var i = 0
        while (i < length) {
            val pair = this[i].isHighSurrogate() && i + 1 < length && this[i + 1].isLowSurrogate()
            val codePoint =
                if (pair) 0x10000 + ((this[i].code - 0xD800) shl 10) + (this[i + 1].code - 0xDC00) else this[i].code
            val next = if (pair) i + 2 else i + 1
            action(codePoint, i, next)
            i = next
        }
    }

    /** On the wire a nickname is never empty (ADR-018); [shown] makes null of this one. */
    private const val NAMELESS = "#"

    private const val LINE_SEPARATOR = 0x2028
    private const val PARAGRAPH_SEPARATOR = 0x2029

    /** They look like "#", and NFKC leaves them alone. */
    private const val MUSIC_SHARP = 0x266F
    private const val VIEWDATA_SQUARE = 0x2317

    /** Category Cf since Unicode 14; older systems do not know them. */
    private val NEWER_FORMAT = 0x0890..0x0891

    private const val ZWNJ = 0x200C
    private const val ZWJ = 0x200D

    /** Category Cf above U+FFFF; `Char.category` knows only what fits one Char. */
    private val FORMAT_ABOVE_BMP =
        listOf(
            0x110BD..0x110BD,
            0x110CD..0x110CD,
            0x13430..0x1343F,
            0x1BCA0..0x1BCA3,
            0x1D173..0x1D17A,
            0xE0001..0xE0001,
            0xE0020..0xE007F,
        )
}

/** The outcome of [Nickname.check]. */
sealed interface NicknameCheck {
    data class Valid(val nickname: String) : NicknameCheck

    data object Empty : NicknameCheck

    data object HasNumberSign : NicknameCheck

    data object TooLong : NicknameCheck
}

/** Unicode's compatibility composition, by the platform. Newer characters may stay as they are on an older system. */
internal expect fun nfkc(text: String): String
