package com.yet1other.bit.domain.peer

/**
 * A nickname that ends like a code ("Alex #3F2A") would look like somebody else's name (ADR-055 §2).
 *
 * The end is read as a person sees it: invisible characters and combining marks do not count, and wide forms and
 * look-alikes of "#" and of the hex digits do. The list of look-alikes is not complete and cannot be; the real code is
 * drawn as an element of its own.
 */
object NicknameTail {
    private const val CODE_DIGITS = 4

    /** [nickname] without such tails; null when nothing is left. One without a tail stays as typed, only trimmed. */
    fun cut(nickname: String): String? {
        val seen = seen(nickname)
        var end = nickname.length
        var last = seen.size
        while (true) {
            while (
                last > 0 && seen[last - 1].kind.let { it == Kind.Space || it == Kind.Mark || it == Kind.Hash }
            ) last--
            val hash = last - CODE_DIGITS - 1
            if (hash < 0 || seen[hash].kind != Kind.Hash) break
            if ((hash + 1..<last).any { seen[it].kind != Kind.Digit }) break
            last = hash
            while (last > 0 && seen[last - 1].kind == Kind.Space) last--
            end = seen[last].start
        }
        return nickname.substring(0, end).trim().ifEmpty { null }
    }

    /** Punctuation is a [Mark]: "#3F2A." reads as a code too. */
    private enum class Kind {
        Space,
        Mark,
        Hash,
        Digit,
        Other,
    }

    private class Seen(val start: Int, val kind: Kind)

    private fun seen(text: String): List<Seen> = buildList {
        var i = 0
        while (i < text.length) {
            val c = text[i]
            if (c.isHighSurrogate() && i + 1 < text.length && text[i + 1].isLowSurrogate()) {
                val codePoint = 0x10000 + ((c.code - 0xD800) shl 10) + (text[i + 1].code - 0xDC00)
                if (!InvisibleText.contains(codePoint)) add(Seen(i, Kind.Other))
                i += 2
            } else {
                if (!InvisibleText.contains(c.code) && c.category !in COMBINING) add(Seen(i, kindOf(c)))
                i++
            }
        }
    }

    private fun kindOf(c: Char): Kind =
        when {
            c.isWhitespace() -> Kind.Space
            c in HASHES -> Kind.Hash
            // Digits of every script: Arabic-Indic and others stay themselves in NFKC.
            c.isDigit() || c in 'A'..'F' || c in 'a'..'f' -> Kind.Digit
            c in '\uFF21'..'\uFF26' || c in '\uFF41'..'\uFF46' -> Kind.Digit
            c in LIKE_HEX_LETTERS -> Kind.Digit
            c.category in PUNCTUATION -> Kind.Mark
            else -> Kind.Other
        }

    /** The number sign, its wide and small forms, the music sharp and the viewdata square. */
    private const val HASHES = "#\uFF03\uFE5F\u266F\u2317"

    /** Cyrillic A, Ve, Es, Ie and a, es, ie; Greek Alpha, Beta, Epsilon. */
    private const val LIKE_HEX_LETTERS = "\u0410\u0412\u0421\u0415\u0430\u0441\u0435\u0391\u0392\u0395"

    private val COMBINING = setOf(CharCategory.NON_SPACING_MARK, CharCategory.ENCLOSING_MARK)

    private val PUNCTUATION =
        setOf(
            CharCategory.CONNECTOR_PUNCTUATION,
            CharCategory.DASH_PUNCTUATION,
            CharCategory.START_PUNCTUATION,
            CharCategory.END_PUNCTUATION,
            CharCategory.INITIAL_QUOTE_PUNCTUATION,
            CharCategory.FINAL_QUOTE_PUNCTUATION,
            CharCategory.OTHER_PUNCTUATION,
        )
}
