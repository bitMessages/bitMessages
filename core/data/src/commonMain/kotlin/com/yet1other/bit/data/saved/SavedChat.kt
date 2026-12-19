package com.yet1other.bit.data.saved

import com.yet1other.bit.domain.chat.ChatHeader
import com.yet1other.bit.domain.chat.ChatId
import com.yet1other.bit.domain.chat.ChatMessage
import com.yet1other.bit.domain.chat.MessageKey
import com.yet1other.bit.domain.chat.SendResult
import com.yet1other.bit.domain.chat.SetReactionsResult
import kotlinx.coroutines.flow.Flow

/**
 * The part of Saved messages (C16, ADR-052) that
 * [DefaultChatRepository][com.yet1other.bit.data.chat.DefaultChatRepository] sends the Saved chat to: whether a chat
 * is the Saved one, and its header, messages, notes and deletes. Internal to `:core:data`, where both sides live, so
 * the chat repository depends on this narrow view and not on
 * [DefaultSavedMessagesRepository][com.yet1other.bit.data.saved.DefaultSavedMessagesRepository] itself. The public
 * contract towards the features stays [com.yet1other.bit.domain.saved.SavedMessagesRepository].
 */
internal interface SavedChat {
    suspend fun isSaved(chat: ChatId): Boolean

    fun header(chat: ChatId): ChatHeader

    fun messages(): Flow<List<ChatMessage>>

    /** A note to yourself: stored at once, never sent. [replyTo] quotes another Saved row, if any. */
    suspend fun note(text: String, replyTo: MessageKey? = null): SendResult

    /** Replaces this phone's local reactions on a Saved row. Never queued or sent. */
    suspend fun setReactions(key: MessageKey, emoji: List<String>): SetReactionsResult

    /** How many of [keys] were Saved messages rows (now deleted). */
    suspend fun delete(keys: List<MessageKey>): Int
}
