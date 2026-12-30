package com.yet1other.bit.data.group

import com.yet1other.bit.data.chat.history.GroupRows
import com.yet1other.bit.data.chat.history.HistoryRows
import com.yet1other.bit.data.chat.toMessageId
import com.yet1other.bit.database.OtherMembers
import com.yet1other.bit.database.group.GroupDao
import com.yet1other.bit.database.group.GroupHistoryDao
import com.yet1other.bit.domain.chat.model.ChatHeader
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.domain.chat.model.ChatSummary
import com.yet1other.bit.domain.chat.model.MessageDetails
import com.yet1other.bit.domain.chat.model.MessageKey
import com.yet1other.bit.domain.chat.model.SendResult
import com.yet1other.bit.messaging.GroupMessaging
import com.yet1other.bit.transport.PeerId
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged

/** The groups as chats, over their tables. */
@Inject
internal class DefaultGroupChat(
    private val groups: GroupDao,
    private val history: GroupHistoryDao,
    private val messaging: GroupMessaging,
    private val own: OwnPeer,
) : GroupChat {

    override suspend fun isGroup(chat: ChatId): Boolean = groups.isGroup(chat.value)

    /** Chat to how many of its other members are in reach. */
    private val reachable: Flow<Map<Long, Int>> =
        combine(groups.others(), messaging.reachable) { others, near -> others.inReach(near) }.distinctUntilChanged()

    override fun chats(): Flow<List<ChatSummary>> =
        combine(groups.summaries(), reachable) { rows, near ->
            rows.map { it.toDomain(near[it.chat_id] ?: 0) }
        }

    override fun header(chat: ChatId): Flow<ChatHeader?> =
        combine(groups.header(chat.value), reachable) { row, near ->
                row?.toDomain(near[chat.value] ?: 0)
            }
            .distinctUntilChanged()

    override suspend fun messageDetails(chat: ChatId, key: MessageKey): MessageDetails? {
        val id = key.toMessageId()?.toBytes() ?: return null
        val details = groups.details(chat.value, id) ?: return null
        return details.toDomain(if (details.sender == null) groups.receipts(chat.value, id) else emptyList())
    }

    override fun rows(chat: ChatId): HistoryRows = GroupRows(chat, history, own)

    override suspend fun sendText(chat: ChatId, text: String, replyTo: MessageKey?): SendResult =
        messaging.sendText(chat.value, text, replyTo?.toMessageId())

    override suspend fun markRead(chat: ChatId, upTo: MessageKey) {
        history.markRead(chat.value, upTo.toMessageId()?.toBytes() ?: return)
    }

    override suspend fun delete(chat: ChatId, keys: List<MessageKey>): Int =
        messaging.delete(chat.value, keys.mapNotNull { it.toMessageId() })
}

internal fun List<OtherMembers>.inReach(near: Set<PeerId>): Map<Long, Int> = filter {
    PeerId.of(it.peer_id) in near
}
    .groupingBy { it.chat_id }
    .eachCount()
