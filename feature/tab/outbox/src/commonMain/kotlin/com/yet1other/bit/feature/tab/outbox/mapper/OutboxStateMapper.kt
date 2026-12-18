package com.yet1other.bit.feature.tab.outbox.mapper

import com.yet1other.bit.domain.chat.ChatMessage
import com.yet1other.bit.domain.chat.ChatSummary
import com.yet1other.bit.domain.chat.DeliveryStatus
import com.yet1other.bit.domain.chat.PeerInitial
import com.yet1other.bit.feature.tab.outbox.OutboxComponent
import com.yet1other.bit.feature.tab.outbox.OutboxComponent.Reason
import com.yet1other.bit.feature.tab.outbox.store.OutboxStore

/**
 * Oldest first across the chats. What the domain cannot say yet stays out: no time left (nothing ends a wait), no
 * "since" (nobody records when the peer left), no failed cards and no buttons ([OutboxComponent.Model.actions]).
 */
internal fun OutboxStore.State.toModel(): OutboxComponent.Model {
    val byId = chats.associateBy { it.id }
    val items = waiting
        .flatMap { (id, messages) -> byId[id]?.let { chat -> messages.map { chat to it } }.orEmpty() }
        .sortedWith(compareBy<Pair<ChatSummary, ChatMessage>>({ it.second.at }, { it.second.key.value }))
        .map { (chat, message) -> message.toItem(chat) }
    return OutboxComponent.Model(items = items, waiting = items.size, failed = 0, actions = false)
}

private fun ChatMessage.toItem(chat: ChatSummary) = OutboxComponent.Item(
    key = key,
    chat = chat.id,
    name = chat.name,
    initials = PeerInitial.of(chat.name),
    colorIndex = identityColorOf(chat.peerCode),
    group = false,
    preview = OutboxComponent.Preview.Text(text),
    reason = reasonFor(status, chat.nearby),
    progress = null,
    timeLeft = null,
    failed = false,
)

/**
 * On its way: Sending. On the next phone: waiting for the recipient's. Queued with no path (the peer is not nearby,
 * so no Established session over a Ready link): out of range. Queued while nearby: in range, not sent yet.
 */
private fun reasonFor(status: DeliveryStatus?, nearby: Boolean): Reason = when {
    status == DeliveryStatus.Sending -> Reason.Sending
    status == DeliveryStatus.Sent -> Reason.WaitingForRecipient
    !nearby -> Reason.PeerOutOfRange(since = null)
    else -> Reason.InRangeNotSent
}

/** The identity colour from the peer code, as in Chats and the chat header. */
internal fun identityColorOf(code: String): Int? = code.take(2).takeIf { it.length == 2 }?.toIntOrNull(16)?.rem(8)
