package com.yet1other.bit.domain.chat

import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.domain.chat.model.ChatMessage
import com.yet1other.bit.domain.chat.model.DeleteMessagesResult
import com.yet1other.bit.domain.chat.model.HistoryPlace
import com.yet1other.bit.domain.chat.model.MessageKey
import kotlinx.coroutines.flow.Flow

/**
 * The messages of a chat as an open chat reads them: a window around a place, never the whole chat. Works for every
 * kind of chat.
 */
interface ChatHistoryRepository {
    /**
     * One per open chat. Holds nothing until [ChatHistory.window] is collected. A [start] message that is gone opens
     * the end.
     */
    fun history(chat: ChatId, start: HistoryPlace): ChatHistory

    /** One message, wherever it is: message info, who reacted, the quoted one. Null once it is gone. */
    fun message(chat: ChatId, key: MessageKey): Flow<ChatMessage?>

    /** Those of [keys] that are still here, in display order: a selection can hold messages out of the window. */
    suspend fun messages(chat: ChatId, keys: Set<MessageKey>): List<ChatMessage>

    /**
     * The messages of [chat] whose text holds [query], ignoring case, in display order: all of them, also out of the
     * window. A message without a text is never one, a blank [query] finds nothing. Emits again when the answer
     * changes. It reads every text of the chat, so wait until the user pauses, and stop collecting an old query.
     */
    fun search(chat: ChatId, query: String): Flow<List<MessageKey>>

    /**
     * The peer's messages of [chat] up to and with [upTo], in display order, were on the screen: the unread count falls
     * by those of them that were unread, and with read receipts on the peer gets a receipt for them, at most one a
     * second. Never moves back; [upTo] that is gone or yours changes nothing. Cheap to repeat. The Live area counts
     * nothing as unread.
     */
    suspend fun markRead(chat: ChatId, upTo: MessageKey)

    /** Deletes every message of [chat] on this phone, as [ChatRepository.deleteMessages] with all its keys would. */
    suspend fun clear(chat: ChatId): DeleteMessagesResult
}
