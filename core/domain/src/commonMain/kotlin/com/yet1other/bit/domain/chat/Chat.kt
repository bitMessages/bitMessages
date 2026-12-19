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
 * What kind of chat this is. [Private] carries the peer's code because the domain has no Peer type yet (that is a
 * later stage; until then the code is the peer's identity label, as it already was on [ChatHeader] and
 * [ChatSummary]); [Group] carries its chat id, which is the group's id today; [Saved] and [Live] are singletons
 * because they have no peer or group of their own (Saved messages, C16, ADR-052, has no peer and is never nearby;
 * its messages are never sent). [Live] has no header or row yet (the Live area is its own component); it is here so
 * a Live chat is never encoded as a private chat with an empty code.
 *
 * [capabilities] is the one place that says which chat features a kind supports. Stores, mappers and UI read it
 * instead of branching on the kind (or on `saved == true`): a new feature is added once against
 * [ChatRepository] plus these capabilities, and a kind-specific implementation lives only in the `:core:data` /
 * `:core:messaging` adapters, never in a feature or the UI. Pin, archive and mute are local chat flags and work for
 * every kind; wire features are `false` where no wire path exists (Saved messages have nobody to tell; the Live
 * area has no typing, read receipts or reactions over the mesh). [Group] mirrors [Private]: no group storage or
 * stack exists yet, and its capabilities declare the intended full set, so a future group implementation turns
 * features on in its adapters without touching feature or UI code.
 */
sealed interface ChatKind {

    val capabilities: Capabilities
        get() = when (this) {
            is Private -> Capabilities(
                canPin = true, canArchive = true, canMute = true, canReply = true, canReact = true,
                canDeleteForEveryone = true, canTyping = true, canReadReceipts = true, canForward = true,
            )
            // Notes on this phone only: reply and your own reactions are local (no wire, no peer set); there is
            // nobody to delete for, type to or send a read receipt to.
            Saved -> Capabilities(
                canPin = true, canArchive = true, canMute = true, canReply = true, canReact = true,
                canDeleteForEveryone = false, canTyping = false, canReadReceipts = false, canForward = true,
            )
            // Broadcasts carry a reply_to the stack stores and sends, but there are no typing, read or reaction
            // packets on the Live wire, and nothing is deleted for everyone there.
            Live -> Capabilities(
                canPin = true, canArchive = true, canMute = true, canReply = true, canReact = false,
                canDeleteForEveryone = false, canTyping = false, canReadReceipts = false, canForward = true,
            )
            is Group -> Capabilities(
                canPin = true, canArchive = true, canMute = true, canReply = true, canReact = true,
                canDeleteForEveryone = true, canTyping = true, canReadReceipts = true, canForward = true,
            )
        }

    /** Which chat features this kind supports; see [capabilities]. */
    data class Capabilities(
        val canPin: Boolean,
        val canArchive: Boolean,
        val canMute: Boolean,
        val canReply: Boolean,
        val canReact: Boolean,
        /** Delete also removes the message from the peer's phone (needs a peer and a wire path). */
        val canDeleteForEveryone: Boolean,
        val canTyping: Boolean,
        val canReadReceipts: Boolean,
        val canForward: Boolean,
    )

    data class Private(val peerCode: String) : ChatKind
    data object Saved : ChatKind
    data object Live : ChatKind
    data class Group(val groupId: ChatId) : ChatKind
}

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

/** The message a reply quotes. [text] and [mine] are null when this phone does not have it (never got it, or deleted). */
data class QuotedMessage(val key: MessageKey, val text: String?, val mine: Boolean?)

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
