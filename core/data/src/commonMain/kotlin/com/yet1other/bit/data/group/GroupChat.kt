package com.yet1other.bit.data.group

import com.yet1other.bit.data.chat.history.HistoryRows
import com.yet1other.bit.domain.chat.model.ChatHeader
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.domain.chat.model.ChatSummary
import com.yet1other.bit.domain.chat.model.MessageDetails
import com.yet1other.bit.domain.chat.model.MessageKey
import com.yet1other.bit.domain.chat.model.SendResult
import kotlinx.coroutines.flow.Flow

/**
 * The part of the groups that the chat repositories send a group's chat to (ADR-044 §8), as
 * [LiveChat][com.yet1other.bit.data.live.LiveChat] for the Live area. What is not here, a group does not do yet: those
 * repositories refuse it.
 */
internal interface GroupChat {
    suspend fun isGroup(chat: ChatId): Boolean

    /** The rows of all groups, the newest first. */
    fun chats(): Flow<List<ChatSummary>>

    /** Null once the group is gone. */
    fun header(chat: ChatId): Flow<ChatHeader?>

    /** Null when [key] is no message of [chat]. */
    suspend fun messageDetails(chat: ChatId, key: MessageKey): MessageDetails?

    fun rows(chat: ChatId): HistoryRows

    suspend fun sendText(chat: ChatId, text: String, replyTo: MessageKey?): SendResult

    suspend fun markRead(chat: ChatId, upTo: MessageKey)

    /** On this phone only. How many of [keys] were messages of [chat]. */
    suspend fun delete(chat: ChatId, keys: List<MessageKey>): Int
}
