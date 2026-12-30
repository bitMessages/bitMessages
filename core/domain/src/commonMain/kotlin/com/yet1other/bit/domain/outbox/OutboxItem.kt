package com.yet1other.bit.domain.outbox

import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.domain.chat.model.DeliveryStatus
import com.yet1other.bit.domain.chat.model.MessageKey
import com.yet1other.bit.domain.peer.model.PeerId
import kotlin.time.Instant

data class OutboxItem(
    val key: MessageKey,
    val chat: ChatId,
    val peer: PeerId,
    /** The recipient is reachable now, as `ChatHeader.nearby`. */
    val nearby: Boolean,
    val content: OutboxContent,
    /** Never Delivered or Read: those have left the Outbox. */
    val status: DeliveryStatus,
    val sentAt: Instant,
    /** When it fails, or failed. */
    val expiresAt: Instant,
) {
    /** No text and no id: logs may print it. */
    override fun toString(): String = "OutboxItem($status)"
}
