package com.yet1other.bit.ui.screens.chat.component

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import com.yet1other.bit.feature.chat.main.ChatComponent.Body

/** A link found in a message: where it sits in the text, the [text] as written and the address it opens. */
internal data class MessageLink(val range: IntRange, val text: String, val url: String)

/**
 * Web addresses, e-mail addresses and phone numbers in a message, in the order of the text. Found on this phone;
 * nothing is asked of the network, and no preview is made.
 *
 * Only http, https and mailto and tel made here are linked; other schemes stay plain text, so a message cannot hand the
 * phone an app link. An address that only looks like one is worse than a link that is missed, because a tap opens it:
 * - Web: http, https, "www.", and bare domains with a top-level domain of [Domains]. Punctuation that ends a sentence
 *   is left out, and so is a closing bracket with no opening one.
 * - Phone: with "+" and the length its country has, or in one of three national forms ([NATIONAL_PHONE]). Other groups
 *   of digits are codes, prices, dates.
 */
internal fun findLinks(text: String): List<MessageLink> {
    // Most messages have none of these.
    if (text.none { it == '.' || it == '@' || it == '+' || it == ':' || it == '-' || it.isAsciiDigit() })
        return emptyList()
    val links = mutableListOf<MessageLink>()
    fun free(range: IntRange) = links.none { it.range.first <= range.last && range.first <= it.range.last }

    WEB.findAll(text).forEach { found -> webLink(text, found.range)?.let(links::add) }
    WORD.findAll(text).forEach { found ->
        // No address is that long, and trimming brackets from such a word is slow.
        if (found.value.length > MAX_WORD) return@forEach
        val range = found.range.withoutPunctuation(text)
        if (!range.isEmpty() && free(range)) addressLink(text, range)?.let(links::add)
    }
    (internationalPhones(text) + nationalPhones(text)).forEach { if (free(it.range)) links += it }
    return links.sortedBy { it.range.first }
}

private fun webLink(text: String, found: IntRange): MessageLink? {
    val range = found.withoutPunctuation(text)
    val address = text.substring(range)
    if (address.substringAfter("://", address).removePrefix("www.").isEmpty()) return null
    return MessageLink(
        range,
        address,
        if (address.startsWith("www.", ignoreCase = true)) "https://$address" else address,
    )
}

/** An e-mail address or a bare domain that is the whole word in [range]. */
private fun addressLink(text: String, range: IntRange): MessageLink? {
    val word = text.substring(range)
    if ('.' !in word) return null
    if ('@' in word) {
        val name = word.substringBefore('@')
        val domain = word.substringAfter('@')
        val isName =
            name.isNotEmpty() &&
                name.all { it.isAsciiLetter() || it.isAsciiDigit() || it in "._+-" } &&
                !name.startsWith('.') &&
                !name.endsWith('.')
        return if (isName && Domains.isDomain(domain, alone = false)) MessageLink(range, word, "mailto:$word") else null
    }
    val end =
        word.indexOfFirst { it == '/' || it == '?' || it == '#' || it == ':' }.let { if (it < 0) word.length else it }
    val rest = word.substring(end)
    val hasPath = rest.contains('/') && rest.length > 1
    if (rest.startsWith(':') && !PORT.matches(rest)) return null
    return if (Domains.isDomain(word.substring(0, end), alone = !hasPath)) MessageLink(range, word, "https://$word")
    else null
}

/** "+" and the digits of one number: as many as the country has where it is known, else 8 to 15. */
private fun internationalPhones(text: String): List<MessageLink> =
    PLUS.findAll(text)
        .mapNotNull { found ->
            val start = found.range.first
            if (!startsWord(text, start)) return@mapNotNull null
            val digits = StringBuilder()
            /** Where the number can end: after a group of digits. */
            val ends = mutableListOf<Pair<Int, Int>>()
            var at = start + 1
            while (at < text.length && digits.length < MAX_PHONE_DIGITS) {
                val char = text[at]
                when {
                    char.isAsciiDigit() -> {
                        digits.append(char)
                        if (text.getOrNull(at + 1)?.isAsciiDigit() != true) ends += at to digits.length
                    }
                    char !in PHONE_SEPARATORS || text[at - 1] == char -> break
                }
                at++
            }
            val length = COUNTRY_LENGTHS.entries.firstOrNull { digits.startsWith(it.key) }?.value
            val end =
                ends.lastOrNull { (last, count) ->
                    (if (length != null) count == length else count >= MIN_PHONE_DIGITS) && endsNumber(text, last)
                } ?: return@mapNotNull null
            val range = start..end.first
            MessageLink(range, text.substring(range), "tel:+" + digits.substring(0, end.second))
        }
        .toList()

private fun nationalPhones(text: String): List<MessageLink> =
    NATIONAL_PHONE.findAll(text)
        .mapNotNull { found ->
            val range = found.range
            // A longer row of groups is a code.
            val longer =
                text.getOrNull(range.last + 1) == ' ' && text.getOrNull(range.last + 2)?.isAsciiDigit() == true ||
                    text.getOrNull(range.first - 1) == ' ' && text.getOrNull(range.first - 2)?.isAsciiDigit() == true
            if (longer || !startsWord(text, range.first) || !endsNumber(text, range.last)) return@mapNotNull null
            MessageLink(range, found.value, "tel:" + found.value.filter { it.isAsciiDigit() })
        }
        .toList()

private fun startsWord(text: String, start: Int): Boolean =
    text.getOrNull(start - 1).let { it == null || it.isWhitespace() || it in "([{\"'«“„,;:" }

/** Not inside a longer code, a decimal, a time, a sum of money. */
private fun endsNumber(text: String, last: Int): Boolean {
    val next = text.getOrNull(last + 1) ?: return true
    if (next.isLetterOrDigit() || next in "%_/\\=+#*") return false
    if (next in ".,:-" && text.getOrNull(last + 2)?.isLetterOrDigit() == true) return false
    val afterSpace = if (next.isWhitespace()) text.getOrNull(last + 2) else next
    return afterSpace == null || afterSpace !in CURRENCY
}

private fun IntRange.withoutPunctuation(text: String): IntRange {
    var start = first
    var end = last + 1
    while (start < end && text[start] in "([{\"'«“„*_~") start++
    while (end > start && text[end - 1].trailing(text.substring(start, end))) end--
    return start until end
}

private fun Char.trailing(address: String): Boolean =
    when (this) {
        '.',
        ',',
        ';',
        ':',
        '!',
        '?',
        '\'',
        '"',
        '»',
        '”',
        '*',
        '…' -> true
        ')' -> address.count { it == '(' } < address.count { it == ')' }
        ']' -> address.count { it == '[' } < address.count { it == ']' }
        else -> false
    }

private fun Char.isAsciiDigit() = this in '0'..'9'

private fun Char.isAsciiLetter() = this in 'a'..'z' || this in 'A'..'Z'

/** The names after which a dot makes a domain of a word. */
private object Domains {
    /**
     * [alone]: nothing follows the domain. Then an ending that is also a common file type must have a path, and the
     * name before the ending must have a letter ("5.am").
     */
    fun isDomain(host: String, alone: Boolean): Boolean {
        val labels = host.split('.')
        if (labels.size < 2 || labels.any { !it.isLabel() }) return false
        val top = labels.last()
        val name = labels[labels.size - 2]
        // One alphabet for the whole name: "аpple.com" with a Cyrillic "а" is not opened as it reads.
        val isAscii = host.all { it.code < 128 }
        if (!isAscii && labels.any { label -> label.any { it.code < 128 && it.isAsciiLetter() } }) return false
        // "Come home.It was late": a sentence without its space.
        if (top.any { it.isUpperCase() } && host.any { it.isLowerCase() }) return false
        val ending = top.lowercase()
        if (alone && (ending in FILE_LIKE || name.none { it.isLetter() })) return false
        return if (isAscii) ending in TOP || ending in FILE_LIKE else ending in CYRILLIC
    }

    private fun String.isLabel() =
        length in 1..63 && first() != '-' && last() != '-' && all { it.isLetterOrDigit() || it == '-' }

    /** Top-level domains that are also the end of a file name. */
    private val FILE_LIKE = setOf("md", "py", "rs", "sh", "so", "ps", "cc", "zip", "mov", "app")

    private val CYRILLIC = setOf("рф", "рус", "укр", "срб")

    private val TOP =
        ("com net org edu gov mil int info biz io ai dev xyz online site shop store tech cloud blog news live club pro mobi tv fm gg " +
                "page link space website team agency digital media travel museum eu su " +
                "ru ua by kz ge am az uz kg tj tm lt lv ee md de at ch fr be nl lu uk ie es pt it gr tr cy il ae sa qa ir iq " +
                "in pk bd lk np cn hk tw jp kr sg my th vn id ph mn au nz us ca mx br ar cl co pe ve uy ec za ng ke eg ma tn " +
                "se no dk fi is pl cz sk hu ro bg hr si ba mk al rs mt li mc me cat to ly")
            .split(' ')
            .toSet() - FILE_LIKE
}

private val WEB = Regex("""(?i)\b(?:https?://|www\.)[^\s<>"]+""")
private val WORD = Regex("""[^\s<>"]+""")
private val PORT = Regex(""":[0-9]{2,5}(?:[/?#].*)?""")
private val PLUS = Regex("""\+(?=\(?[1-9])""")

/** "8 800 555 35 35" with or without its separators, "(555) 123-45-67", "555-123-4567". */
private val NATIONAL_PHONE =
    Regex(
        """8[ -]?\(?[3489][0-9]{2}\)?[ -]?[0-9]{3}[ -]?[0-9]{2}[ -]?[0-9]{2}(?![0-9])""" +
            """|\([0-9]{3}\) ?[0-9]{3}[ -]?[0-9]{2}[ -]?[0-9]{2}(?![0-9])""" +
            """|[0-9]{3}-[0-9]{3}-[0-9]{4}(?![0-9])""",
    )

private const val MAX_WORD = 2000
private const val PHONE_SEPARATORS = " -()\u00A0"
private const val MIN_PHONE_DIGITS = 8
private const val MAX_PHONE_DIGITS = 15
private const val CURRENCY = "$€£¥₽₾₸₴₺₹₪֏₼"

/** Digits with the country code, where every number has the same count. */
private val COUNTRY_LENGTHS =
    mapOf(
        "7" to 11,
        "1" to 11,
        "995" to 12,
        "374" to 11,
        "994" to 12,
        "380" to 12,
        "375" to 12,
        "996" to 12,
        "998" to 12,
        "90" to 12,
        "44" to 12,
        "33" to 11,
        "34" to 11,
        "48" to 11,
    )

/**
 * The links of one message and where they are drawn: a tap on one is the text's own ([LinkAnnotation]), a long press is
 * the bubble's, which asks here what is under the finger.
 */
@Stable
internal class MessageLinks(val found: List<MessageLink>) {
    var layout: TextLayoutResult? = null
    var place: LayoutCoordinates? = null

    /** The link under [point], a point in [bubble]'s coordinates. */
    fun at(bubble: LayoutCoordinates?, point: Offset): MessageLink? {
        val layout = layout ?: return null
        val text = place?.takeIf { it.isAttached } ?: return null
        if (bubble == null || !bubble.isAttached) return null
        val inText = text.localPositionOf(bubble, point)
        return found.firstOrNull { link -> link.range.any { inText in layout.getBoundingBox(it) } }
    }
}

/** Null when [body] has no links. */
@Composable
internal fun rememberMessageLinks(body: Body): MessageLinks? =
    remember(body) {
        body
            .takeUnless { it is Body.Text && it.bigEmoji.isNotEmpty() }
            ?.words
            ?.let { findLinks(it) }
            ?.takeIf { it.isNotEmpty() }
            ?.let(::MessageLinks)
    }

/** This text with [links] opening on tap, drawn in [styles]. */
internal fun AnnotatedString.withLinks(links: List<MessageLink>, styles: TextLinkStyles): AnnotatedString {
    if (links.isEmpty()) return this
    return buildAnnotatedString {
        append(this@withLinks)
        links.forEach { addLink(LinkAnnotation.Url(it.url, styles), it.range.first, it.range.last + 1) }
    }
}

/** Opens [url] as a tap on the link does: without an app for it nothing happens. */
internal fun UriHandler.open(url: String) {
    try {
        openUri(url)
    } catch (_: IllegalArgumentException) {
        // No app for it, as with a phone number on a tablet.
    }
}
