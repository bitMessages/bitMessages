package com.yet1other.bit.domain.chat

import kotlin.jvm.JvmInline
import kotlin.time.Instant

@JvmInline
value class ChatId(val value: Long)

/** A message as the UI knows it; the id is opaque (hex of the 16-byte message id). */
@JvmInline
value class MessageKey(val value: String)

/**
 * Delivery of an own message (architecture §4.3; Sent = the next phone has it, ADR-028; Read = the peer's read
 * receipt reached it, ADR draft 2026-12-11). Failed and Cancelled come with M4.
 * The UI maps each value to exactly one icon (13-ui-coverage.md, status icon map).
 */
enum class DeliveryStatus { Queued, Sending, Sent, Delivered, Read }

/** A Home row (C2). [peerCode] is "3F2A" until nicknames arrive with announces in M3 (ADR-029). */
data class ChatSummary(
    val id: ChatId,
    val peerCode: String,
    val nearby: Boolean,
    val lastMessage: LastMessage?,
    val lastActivity: Instant,
    /** In the Pinned section. Never with [archived]. */
    val pinned: Boolean = false,
    /** On the Archived page, not in Chats; still found by search. */
    val archived: Boolean = false,
    /** Shows the muted icon and keeps an archived chat archived when the peer writes (notifications come in M8). */
    val muted: Boolean = false,
    /** Messages from the peer since the chat was last on screen with its newest messages (task 6). */
    val unread: Int = 0,
)

data class LastMessage(
    val text: String,
    val mine: Boolean,
    /** Null for a message from the peer. */
    val status: DeliveryStatus?,
    val at: Instant,
)

/**
 * What kind of chat this is (ADR-044). A kind is added with its first user, never ahead of it. "Not known yet" is no
 * kind: whoever has no header yet holds null.
 */
sealed interface ChatKind {
    /**
     * What a chat of this kind can do. A screen asks this, not the kind, so a kind gets a feature in one place. The
     * kind itself is still asked for how a chat looks: its name, its icon, the lock.
     */
    val capabilities: ChatCapabilities
        get() = when (this) {
            is Private -> ChatCapabilities(
                hasProfile = true, canReply = true, canReact = true, canDeleteForEveryone = true, hasDeliveryInfo = true,
                canPin = true, canMute = true, canArchive = true, canDelete = true,
            )
            Saved -> ChatCapabilities(
                hasProfile = false, canReply = true, canReact = true, canDeleteForEveryone = false, hasDeliveryInfo = false,
                canPin = false, canMute = false, canArchive = false, canDelete = false,
            )
            // Only its row on Chats is there; the group chat (C4) sets the rest when it comes.
            Group -> ChatCapabilities(
                hasProfile = false, canReply = false, canReact = false, canDeleteForEveryone = false, hasDeliveryInfo = false,
                canPin = true, canMute = true, canArchive = true, canDelete = true,
            )
        }

    /** With one peer, named by the code until the domain has a peer of its own (ADR-055). */
    data class Private(val peerCode: String) : ChatKind

    /**
     * Saved messages (C16, ADR-052): notes on this phone only. No peer and never nearby; its messages are never sent
     * and carry no status. A reply quotes another note, and the reactions are your own, on this phone only.
     */
    data object Saved : ChatKind

    /** A group. Only the Chats row draws one so far; it gets an id when groups have storage (ADR-012). */
    data object Group : ChatKind
}

/** See [ChatKind.capabilities]. No defaults: a new one is decided for every kind. A flag comes with the code that reads it. */
data class ChatCapabilities(
    /** The title and the menu open the peer's profile (C7). */
    val hasProfile: Boolean,
    val canReply: Boolean,
    val canReact: Boolean,
    /** Offered for your own messages: there is somebody to delete them for. */
    val canDeleteForEveryone: Boolean,
    /** Info shows when a message was sent, delivered and read. */
    val hasDeliveryInfo: Boolean,
    /** The actions of its row on Chats (C2). */
    val canPin: Boolean,
    val canMute: Boolean,
    val canArchive: Boolean,
    val canDelete: Boolean,
)

/**
 * The C3 header. Reach is [nearby] (M3 adds "via N hops"). The lock is not here: it shows [kind], and every
 * private chat is end-to-end encrypted (13-ui-coverage), whatever the session is doing right now.
 */
data class ChatHeader(
    val id: ChatId,
    val kind: ChatKind,
    val nearby: Boolean,
    /** The peer is typing to you now (told over a direct link only, so only while [nearby]). */
    val typing: Boolean = false,
)

data class ChatMessage(
    val key: MessageKey,
    val text: String,
    val mine: Boolean,
    /** Null for a message from the peer. */
    val status: DeliveryStatus?,
    val at: Instant,
    /** The message this one replies to; null when it is not a reply. */
    val replyTo: QuotedMessage? = null,
    val reactions: MessageReactions = MessageReactions.NONE,
    /** Saved messages only: the author's label of a forwarded copy ("3F2A"); null for your own note or message. */
    val forwardedFrom: String? = null,
)

/**
 * What this phone keeps about one message of a private chat (message info, C3). Times are this phone's clock except
 * [sentAt] of the peer's message, which is the sender's own claim.
 *
 * [sentAt]: when it was written (own) or when the sender says it wrote it (the peer's). When an own message first
 * left the phone is not kept (M4). [receivedAt]: the peer's message, when it arrived; null for own messages.
 * [deliveredAt], [readAt]: own messages, when the peer's ack or read mark reached this phone; null until then, and
 * [readAt] also while read receipts are off here. [hops]: the peer's message, the relays it came through as the
 * packet said (0 = straight from the sender). Not authenticated (relays change it): show it, never decide by it.
 * Null for own messages, which keep no count.
 */
data class MessageDetails(
    val sentAt: Instant,
    val receivedAt: Instant? = null,
    val deliveredAt: Instant? = null,
    val readAt: Instant? = null,
    val hops: Int? = null,
)

/**
 * Reactions on one message of a private chat: the peer's set and yours, each in the order chosen. [pending] are yours
 * the peer has not acked yet (it may not support reactions yet, or is not reachable).
 */
data class MessageReactions(val peer: List<String>, val mine: List<String>, val pending: Set<String>) {
    companion object {
        val NONE = MessageReactions(emptyList(), emptyList(), emptySet())

        /** At most this many emoji per person on one message (ADR draft 2026-12-11). The wire limit is this rule. */
        const val MAX_PER_PERSON = 8
    }
}

/**
 * The message a reply quotes. [text] and [mine] are null when this phone does not have it (never got it, or deleted).
 * [from] is the author's label when the quoted message is a forwarded copy in Saved messages; it is not yours then.
 */
data class QuotedMessage(val key: MessageKey, val text: String?, val mine: Boolean?, val from: String? = null)

/** Text rules shared by the composer (enable Send) and the sender (reject). Architecture §5.8: 4 096 B UTF-8. */
object MessageText {
    const val MAX_BYTES = 4_096

    /** The text to send, or null when there is nothing to send or it is too long. */
    fun normalize(raw: String): String? {
        val text = raw.trim()
        if (text.isEmpty() || text.encodeToByteArray().size > MAX_BYTES) return null
        return text
    }
}
