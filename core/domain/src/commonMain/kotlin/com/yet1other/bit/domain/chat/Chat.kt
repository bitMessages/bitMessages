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
 * The C3 header. Reach is [nearby] (M3 adds "via N hops"). The lock is not here: it shows the chat kind, and every
 * private chat is end-to-end encrypted (13-ui-coverage), whatever the session is doing right now.
 */
data class ChatHeader(
    val id: ChatId,
    val peerCode: String,
    val nearby: Boolean,
    /** The peer is typing to you now (told over a direct link only, so only while [nearby]). */
    val typing: Boolean = false,
    /**
     * Saved messages (C16, ADR-052): notes on this phone only. No peer ([peerCode] empty, never [nearby]); its
     * messages are never sent and carry no status, reply or reactions.
     */
    val saved: Boolean = false,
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
