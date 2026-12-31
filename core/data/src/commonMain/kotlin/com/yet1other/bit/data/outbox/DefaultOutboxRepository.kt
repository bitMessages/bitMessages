package com.yet1other.bit.data.outbox

import com.yet1other.bit.common.AppDispatchers
import com.yet1other.bit.common.bytes.toHex
import com.yet1other.bit.data.chat.toDeliveryStatus
import com.yet1other.bit.data.chat.toMessageId
import com.yet1other.bit.data.peer.toDomain
import com.yet1other.bit.data.storage.shown
import com.yet1other.bit.data.storage.stored
import com.yet1other.bit.database.OutboxItems
import com.yet1other.bit.database.message.MessageDao
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.domain.chat.model.MessageKey
import com.yet1other.bit.domain.outbox.OutboxContent
import com.yet1other.bit.domain.outbox.OutboxItem
import com.yet1other.bit.domain.outbox.OutboxRepository
import com.yet1other.bit.domain.outbox.SendAgainResult
import com.yet1other.bit.messaging.Messaging
import com.yet1other.bit.messaging.OutboxControl
import com.yet1other.bit.transport.PeerId
import dev.zacsweers.metro.Inject
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Instant
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn

/**
 * The Outbox tab over the message and Outbox rows, one query. The rows come after every write; only a change is passed
 * on.
 */
@Inject
internal class DefaultOutboxRepository(
    private val messages: MessageDao,
    private val messaging: Messaging,
    private val outbox: OutboxControl,
    private val dispatchers: AppDispatchers,
) : OutboxRepository {

    override val items: Flow<List<OutboxItem>> =
        combine(messages.outboxItems(), messaging.nearby) { rows, nearby ->
                rows.mapNotNull { it.toDomain(nearby) }
            }
            .distinctUntilChanged()
            .flowOn(dispatchers.default)
            .shown("read the Outbox list")

    /** Saved messages and the Live area have no message that messaging finds, so they need no question of their own. */
    override suspend fun sendAgain(chat: ChatId, key: MessageKey): SendAgainResult {
        val id = key.toMessageId() ?: return SendAgainResult.NotInOutbox
        return stored { outbox.sendAgain(chat.value, id) }
    }
}

private fun OutboxItems.content(): OutboxContent {
    val file = file_name
    val duration = duration_ms
    return when {
        file != null -> OutboxContent.File(file, body)
        is_photo -> OutboxContent.Photo(body)
        duration != null -> OutboxContent.Voice(duration.milliseconds)
        else -> OutboxContent.Text(body)
    }
}

/** Null only for a row no private chat has: without a peer. */
private fun OutboxItems.toDomain(nearby: Set<PeerId>): OutboxItem? {
    val peer = PeerId.of(peer_id ?: return null)
    return OutboxItem(
        key = MessageKey(message_id.toHex()),
        chat = ChatId(chat_id),
        peer = peer.toDomain(),
        nearby = peer in nearby,
        content = content(),
        status = status.toDeliveryStatus(),
        sentAt = Instant.fromEpochMilliseconds(sent_at),
        expiresAt = Instant.fromEpochMilliseconds(expires_at ?: sent_at),
    )
}
