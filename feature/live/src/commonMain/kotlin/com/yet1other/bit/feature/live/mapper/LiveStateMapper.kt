package com.yet1other.bit.feature.live.mapper

import com.yet1other.bit.domain.chat.MessageKey
import com.yet1other.bit.domain.live.LiveAuthor
import com.yet1other.bit.domain.live.LiveEntry
import com.yet1other.bit.domain.live.LiveText
import com.yet1other.bit.domain.live.PeerKey
import com.yet1other.bit.feature.live.ByteLimit
import com.yet1other.bit.feature.live.LiveComponent.Author
import com.yet1other.bit.feature.live.LiveComponent.Composer
import com.yet1other.bit.feature.live.LiveComponent.LiveEvent
import com.yet1other.bit.feature.live.LiveComponent.Message
import com.yet1other.bit.feature.live.LiveComponent.Model
import com.yet1other.bit.feature.live.LiveComponent.Quote
import com.yet1other.bit.feature.live.store.LiveStore
import com.yet1other.bit.feature.live.store.canSend
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Instant

/**
 * What M3 phase 1 knows: the in-area count, messages with their author from the signed ANNOUNCE, joined lines and
 * "You left the area". No "N hops away" lines before relaying (phase 3); verified is false until M5.
 */
internal fun LiveStore.State.toModel(zone: TimeZone): Model {
    val messages = entries.filterIsInstance<LiveEntry.Message>().associateBy { it.key }
    val shared = sharedNicknames(entries)
    return Model(
        inArea = inArea,
        messages = entries.map { it.toMessage(messages, shared, zone) },
        composer = Composer(
            text = text,
            replyTo = replyTo?.let { quoteOf(it, messages) },
            counter = ByteLimit.charsLeft(text, LiveText.MAX_BYTES),
            canSend = canSend(),
            notSent = notSent,
        ),
    )
}

/** "14:03": 24 h, as in the private chat. */
internal fun clockOf(at: Instant, zone: TimeZone): String {
    val local = at.toLocalDateTime(zone)
    return "${local.hour.toString().padStart(2, '0')}:${local.minute.toString().padStart(2, '0')}"
}

private fun LiveEntry.toMessage(
    messages: Map<MessageKey, LiveEntry.Message>,
    shared: Set<String>,
    zone: TimeZone,
): Message = when (this) {
    is LiveEntry.Message -> {
        val quote = replyTo?.let { quoteOf(it, messages) }
        val author = author
        if (author == null) {
            Message.Outgoing(key, text, clockOf(at, zone), quote)
        } else {
            Message.Incoming(key, author.toAuthor(shared), text, clockOf(at, zone), quote)
        }
    }
    is LiveEntry.Joined -> Message.Event(key, LiveEvent.Joined(isolated(author.nickname)))
    is LiveEntry.YouLeft -> Message.Event(key, LiveEvent.YouLeft(clockOf(at, zone)))
}

/** A reply to a message that is no longer in the history shows no quote. */
private fun quoteOf(key: MessageKey, messages: Map<MessageKey, LiveEntry.Message>): Quote? =
    messages[key]?.let { Quote(key, from = it.author?.nickname?.let(::isolated), text = it.text) }

private fun LiveAuthor.toAuthor(shared: Set<String>): Author = Author(
    peer = peer,
    nickname = isolated(nickname),
    initial = initialOf(nickname),
    colorIndex = colorIndex,
    fingerprintSuffix = "#$fingerprintSuffix".takeIf { nameKey(nickname) in shared },
    verified = false,
)

/**
 * The nicknames that alone do not tell peers apart (ADR-011): two or more peers in the history use them. They are
 * compared by [nameKey], so names that look the same to a reader count as the same.
 */
internal fun sharedNicknames(entries: List<LiveEntry>): Set<String> {
    val peersByName = HashMap<String, MutableSet<PeerKey>>()
    for (entry in entries) {
        val author = when (entry) {
            is LiveEntry.Message -> entry.author
            is LiveEntry.Joined -> entry.author
            is LiveEntry.YouLeft -> null
        } ?: continue
        peersByName.getOrPut(nameKey(author.nickname)) { HashSet() } += author.peer
    }
    return peersByName.filterValues { it.size > 1 }.keys
}

/**
 * A peer's nickname as every Model field carries it: in a first-strong isolate (FSI U+2068 … PDI U+2069), so a
 * right-to-left name cannot reorder the "#B71C" suffix or the words of a string it is put into ("%1$s joined the
 * area"). Added here, after the data layer has stripped the sender's own isolates and overrides.
 */
internal fun isolated(nickname: String): String = "\u2068$nickname\u2069"

/** See [NameSkeleton]. */
internal fun nameKey(nickname: String): String = NameSkeleton.of(nickname)

/**
 * The avatar letter: the first visible character of the nickname, whole (review 2026-12-11 M3 1.4, finding 7, and
 * re-review R2). Walked by code point: invisible code points (a leading RLM, a zero-width space), spaces and stray
 * combining marks are skipped; an emoji keeps its skin tone, variation selector and ZWJ sequence, a flag both regional
 * indicators, a letter its combining marks (above U+FFFF too). Only the base is upper-cased, and only when it has a
 * one-character upper case: "é" and "e" + U+0301 give "É" and "E" + U+0301, "ß" stays "ß". "?" when nothing visible
 * is left.
 */
internal fun initialOf(nickname: String): String {
    var i = 0
    while (i < nickname.length) {
        val cp = nickname.codePointAt(i)
        if (!NameSkeleton.invisible(cp) && !cp.isMark() && !nickname[i].isWhitespace()) break
        i += cp.charCount()
    }
    if (i >= nickname.length) return "?"
    val start = i
    val first = nickname.codePointAt(i)
    i += first.charCount()
    if (first.isRegionalIndicator() && i < nickname.length && nickname.codePointAt(i).isRegionalIndicator()) {
        i += 2
    }
    while (i < nickname.length) {
        val cp = nickname.codePointAt(i)
        when {
            cp.isMark() || cp in 0xFE00..0xFE0F || cp in 0x1F3FB..0x1F3FF || cp in 0xE0020..0xE007F ->
                i += cp.charCount()
            cp == ZWJ && i + 1 < nickname.length -> i += 1 + nickname.codePointAt(i + 1).charCount()
            else -> break
        }
    }
    val rest = nickname.substring(start + first.charCount(), i)
    val base = if (first < 0x10000) first.toChar().uppercaseChar().toString() else nickname.substring(start, start + 2)
    return base + rest
}

private const val ZWJ = 0x200D

private fun Int.charCount(): Int = if (this >= 0x10000) 2 else 1

private fun Int.isRegionalIndicator(): Boolean = this in 0x1F1E6..0x1F1FF

private fun Int.isMark(): Boolean = if (this < 0x10000) {
    toChar().category.let {
        it == CharCategory.NON_SPACING_MARK || it == CharCategory.ENCLOSING_MARK ||
            it == CharCategory.COMBINING_SPACING_MARK
    }
} else {
    NameSkeleton.isSupplementaryMark(this)
}
