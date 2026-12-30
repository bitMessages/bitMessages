package com.yet1other.bit.domain.peer

/**
 * What an avatar of the kind Letter shows for [nickname] (ADR-055 §8): its first character as a person sees it, in
 * upper case. An emoji (a family, a flag, a skin-toned hand) or a letter with its marks is taken whole; spaces,
 * invisible characters and stray marks before it are skipped. "?" when nothing is visible.
 */
fun avatarInitial(nickname: String): String {
    var from = 0
    while (from < nickname.length && nickname.isSkipped(from)) from += nickname.width(from)
    if (from == nickname.length) return "?"
    val first = nickname.point(from)
    var to = from + nickname.width(from)
    if (isRegional(first) && to < nickname.length && isRegional(nickname.point(to))) to += nickname.width(to)
    while (to < nickname.length) {
        to +=
            when {
                nickname.extends(to) -> nickname.width(to)
                // Joined emoji are one; between letters the joiner only shapes them.
                nickname[to] == ZWJ && to + 1 < nickname.length && nickname.isEmojiLike(to + 1) ->
                    1 + nickname.width(to + 1)
                else -> break
            }
    }
    return nickname[from].uppercaseChar() + nickname.substring(from + 1, to)
}

private fun String.isPair(i: Int) = this[i].isHighSurrogate() && i + 1 < length && this[i + 1].isLowSurrogate()

private fun String.width(i: Int) = if (isPair(i)) 2 else 1

private fun String.point(i: Int) =
    if (isPair(i)) 0x10000 + ((this[i].code - 0xD800) shl 10) + (this[i + 1].code - 0xDC00) else this[i].code

private fun String.isSkipped(i: Int) = this[i].isWhitespace() || this[i].isMark() || InvisibleText.contains(point(i))

/** A mark, a variation selector, a skin tone or a tag of the flag before it. */
private fun String.extends(i: Int) =
    this[i].isMark() || point(i).let { it in 0x1F3FB..0x1F3FF || it in 0xE0020..0xE007F }

private fun String.isEmojiLike(i: Int) = isPair(i) || this[i].category == CharCategory.OTHER_SYMBOL

private fun Char.isMark() = category.let {
    it == CharCategory.NON_SPACING_MARK ||
        it == CharCategory.ENCLOSING_MARK ||
        it == CharCategory.COMBINING_SPACING_MARK
}

private fun isRegional(point: Int) = point in 0x1F1E6..0x1F1FF

private const val ZWJ = '\u200D'
