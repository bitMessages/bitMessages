package com.yet1other.bit.domain.chat.model

import com.yet1other.bit.domain.group.model.GroupReceipt
import kotlin.time.Instant

/**
 * What this phone keeps about one message of a private chat or the Live area (message info, C3). Times are this phone's
 * clock except [sentAt] of the peer's message, which is the sender's own claim.
 *
 * [sentAt]: when it was written (own) or when the sender says it wrote it (the peer's). When an own message first left
 * the phone is not kept (M4). [receivedAt]: the peer's message, when it arrived; null for own messages. [deliveredAt],
 * [readAt]: own messages, when the peer's ack or read mark reached this phone; null until then, and [readAt] also while
 * read receipts are off here. [hops]: the peer's message, the relays it came through as the packet said (0 = straight
 * from the sender). Not authenticated (relays change it): show it, never decide by it. Null for own messages, which
 * keep no count, and where it was not stored. [signedBy]: the Live area only, the hex of the author's full fingerprint,
 * whose signature was checked before the message was stored (ADR-046 §8).
 */
data class MessageDetails(
    val sentAt: Instant,
    val receivedAt: Instant? = null,
    val deliveredAt: Instant? = null,
    val readAt: Instant? = null,
    val hops: Int? = null,
    val signedBy: String? = null,
    /** When this phone changed the text, or got the change; null when it never was ([ChatMessage.edited]). */
    val editedAt: Instant? = null,
    /** Your edit is not acked yet: the peer's phone still shows the earlier text. */
    val editWaiting: Boolean = false,
    /** Your own message in a group: who has it, those who do not first. Empty in every other chat. */
    val receipts: List<GroupReceipt> = emptyList(),
) {
    /** Without [signedBy]: logs never print who somebody is. */
    override fun toString(): String = "MessageDetails(***)"
}
