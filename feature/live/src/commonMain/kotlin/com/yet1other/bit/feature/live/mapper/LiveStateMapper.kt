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
    initial = nickname.firstOrNull()?.uppercase() ?: "?",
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
