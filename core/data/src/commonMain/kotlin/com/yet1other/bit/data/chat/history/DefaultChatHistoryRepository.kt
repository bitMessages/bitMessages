package com.yet1other.bit.data.chat.history

import com.yet1other.bit.common.AppDispatchers
import com.yet1other.bit.common.state.WallClock
import com.yet1other.bit.data.chat.toMessageId
import com.yet1other.bit.data.group.GroupChat
import com.yet1other.bit.data.live.LiveChat
import com.yet1other.bit.data.saved.SavedChat
import com.yet1other.bit.data.storage.now
import com.yet1other.bit.data.storage.shown
import com.yet1other.bit.data.storage.stored
import com.yet1other.bit.database.event.PrivateEventDao
import com.yet1other.bit.database.message.HistoryDao
import com.yet1other.bit.database.message.MessageDao
import com.yet1other.bit.database.message.model.MessagePlace
import com.yet1other.bit.domain.chat.ChatHistory
import com.yet1other.bit.domain.chat.ChatHistoryRepository
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.domain.chat.model.ChatMessage
import com.yet1other.bit.domain.chat.model.DeleteMessagesResult
import com.yet1other.bit.domain.chat.model.HistoryPlace
import com.yet1other.bit.domain.chat.model.MessageKey
import com.yet1other.bit.domain.settings.SettingsRepository
import com.yet1other.bit.media.space.FreeSpace
import com.yet1other.bit.messaging.Messaging
import com.yet1other.bit.messaging.model.DeleteMessagesResult as MessagingDeleteResult
import com.yet1other.bit.messaging.model.MessageId
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map

@Inject
internal class DefaultChatHistoryRepository(
    private val dao: HistoryDao,
    private val messages: MessageDao,
    private val events: PrivateEventDao,
    private val messaging: Messaging,
    private val settings: SettingsRepository,
    private val saved: SavedChat,
    private val live: LiveChat,
    private val groups: GroupChat,
    private val space: FreeSpace,
    private val dispatchers: AppDispatchers,
    private val wall: WallClock,
) : ChatHistoryRepository {

    private suspend fun rowsOf(chat: ChatId): HistoryRows =
        when {
            saved.isSaved(chat) -> ListRows(saved.messages())
            live.isLive(chat) -> ListRows(live.lines())
            groups.isGroup(chat) -> groups.rows(chat)
            else -> PrivateRows(chat, dao, events, settings, space, messaging.movingFiles)
        }

    override fun history(chat: ChatId, start: HistoryPlace): ChatHistory =
        WindowedChatHistory(start, dispatchers) { rowsOf(chat) }

    override fun message(chat: ChatId, key: MessageKey): Flow<ChatMessage?> = flow {
        val rows = rowsOf(chat)
        emitAll(rows.changes().conflate().map { rows.message(key)?.second })
    }
        .distinctUntilChanged()
        .flowOn(dispatchers.default)
        .shown("read a message")

    override suspend fun messages(chat: ChatId, keys: Set<MessageKey>): List<ChatMessage> = stored {
        val rows = rowsOf(chat)
        keys.mapNotNull { rows.message(it) }.sortedWith { a, b -> a.first.compareTo(b.first) }.map { it.second }
    }

    private suspend fun HistoryRows.message(key: MessageKey): Pair<MessagePlace, ChatMessage>? {
        val place = placeOf(key) ?: return null
        return (between(place, place).singleOrNull()?.entry as? ChatMessage)?.let { place to it }
    }

    override fun search(chat: ChatId, query: String): Flow<List<MessageKey>> {
        val needle = query.trim()
        if (needle.isEmpty()) return flowOf(emptyList())
        return flow { emitAll(rowsOf(chat).search(needle)) }.flowOn(dispatchers.default).shown("search a chat")
    }

    override suspend fun markRead(chat: ChatId, upTo: MessageKey) = stored {
        if (saved.isSaved(chat) || live.isLive(chat)) return@stored
        // Nobody is told: a group has no read receipts (ADR-061).
        if (groups.isGroup(chat)) return@stored groups.markRead(chat, upTo)
        val id = upTo.toMessageId() ?: return@stored
        if (settings.readReceipts.now()) messaging.markReadUpTo(chat.value, id)
        else {
            messages.markReadUpTo(chat.value, id.toBytes(), tellPeer = false, nowMs = wall.nowEpochMs())
            Unit
        }
    }

    override suspend fun clear(chat: ChatId): DeleteMessagesResult = stored {
        if (live.isLive(chat)) return@stored DeleteMessagesResult.Committed(0)
        if (saved.isSaved(chat)) return@stored DeleteMessagesResult.Committed(saved.delete(keysOf(chat)))
        if (groups.isGroup(chat)) return@stored DeleteMessagesResult.Committed(groups.delete(chat, keysOf(chat)))
        val calls = events.clear(chat.value)
        val all = dao.after(chat.value, MessagePlace.FIRST, Int.MAX_VALUE)
        if (all.isEmpty()) return@stored DeleteMessagesResult.Committed(calls)
        when (val result = messaging.deleteMessages(all.map { MessageId.of(it.messageId) }, forEveryone = false)) {
            is MessagingDeleteResult.Committed -> DeleteMessagesResult.Committed(result.deleted + calls)
            MessagingDeleteResult.NotOwn -> DeleteMessagesResult.NotOwn
        }
    }

    private suspend fun keysOf(chat: ChatId): List<MessageKey> =
        rowsOf(chat).after(MessagePlace.FIRST, Int.MAX_VALUE).map { it.key }
}
