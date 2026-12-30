package com.yet1other.bit.data.live

import com.yet1other.bit.domain.chat.model.ChatEntry
import com.yet1other.bit.domain.chat.model.ChatHeader
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.domain.chat.model.MessageDetails
import com.yet1other.bit.domain.chat.model.MessageKey
import com.yet1other.bit.domain.chat.model.SendResult
import kotlinx.coroutines.flow.Flow

/**
 * The part of the Live area that [DefaultChatRepository][com.yet1other.bit.data.chat.DefaultChatRepository] sends the
 * Live chat to (ADR-044 §8), as [SavedChat][com.yet1other.bit.data.saved.SavedChat] for Saved messages. What is not
 * here, the Live area does not do: that repository refuses it.
 */
internal interface LiveChat {
    suspend fun isLive(chat: ChatId): Boolean

    fun header(chat: ChatId): Flow<ChatHeader>

    /** The kept history, oldest first: messages, and the notes between them. */
    fun lines(): Flow<List<ChatEntry>>

    /** Null when [key] is not a message of the Live area. */
    suspend fun messageDetails(key: MessageKey): MessageDetails?

    /**
     * Stores the message as not sent, then signs and broadcasts it: refused by the database, nothing went out. It stays
     * not sent when no link took it ([SendResult.OutOfArea]). A [replyTo] that is no message of the Live area is left
     * out: the id of a private message must not become public.
     */
    suspend fun sendText(text: String, replyTo: MessageKey?): SendResult

    /**
     * Broadcasts your message that is not sent once more: the same id and quote, a new time. Still nobody: nothing
     * changes.
     */
    suspend fun sendAgain(key: MessageKey): SendResult
}
