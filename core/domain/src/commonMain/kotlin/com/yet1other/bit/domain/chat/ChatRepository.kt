package com.yet1other.bit.domain.chat

import kotlinx.coroutines.flow.Flow

interface ChatRepository {
    /** Home rows, most recent activity first; emits again after every change. */
    fun chats(): Flow<List<ChatSummary>>

    fun chat(id: ChatId): Flow<ChatHeader?>

    /** Messages of one chat in display order (architecture §6.3). */
    fun messages(id: ChatId): Flow<List<ChatMessage>>

    /** The stored times and hop count of one message of a private chat; null when it is not there (or [chat] is not private). */
    suspend fun messageDetails(chat: ChatId, key: MessageKey): MessageDetails?

    /**
     * Returns once the message is committed (it is in [messages] then); delivery goes on in the background.
     * [replyTo] quotes a message of the same chat.
     */
    suspend fun sendText(chat: ChatId, text: String, replyTo: MessageKey? = null): SendResult

    /**
     * Replaces your reactions on [key] of [chat] with [emoji] (empty removes them); committed when this returns, sent
     * to the peer in the background. [SetReactionsResult.NoSuchMessage] when the message is gone (or [chat] is Saved
     * messages, whose messages carry no reactions), [SetReactionsResult.Invalid] when the set is not valid reactions.
     */
    suspend fun setReactions(chat: ChatId, key: MessageKey, emoji: List<String>): SetReactionsResult

    /**
     * Deletes messages of [chat]; committed when this returns. [forEveryone]: your own messages only, also removed
     * from the peer's phone when it is reached (a message that never left this phone is just not sent).
     * [DeleteMessagesResult.NotOwn] when [forEveryone] names a message that is not yours.
     */
    suspend fun deleteMessages(chat: ChatId, keys: List<MessageKey>, forEveryone: Boolean): DeleteMessagesResult

    /**
     * The chat is on screen with its newest messages: its unread count goes to 0, and with read receipts on the peer
     * gets a receipt for them. Cheap to repeat.
     */
    suspend fun markRead(chat: ChatId)

    /** Your composer in [chat] has text, or was cleared. Cheap to call on every change; the peer sees "typing". */
    suspend fun setTyping(chat: ChatId, typing: Boolean)

    /** Pins or unpins private chats (C2). An archived chat is not pinned. Committed when this returns. */
    suspend fun setPinned(chats: Set<ChatId>, on: Boolean)

    /**
     * Archives (and unpins) or unarchives private chats. An archived chat comes back by itself when its peer sends a
     * new message, unless it is muted, and when you send in it.
     */
    suspend fun setArchived(chats: Set<ChatId>, on: Boolean)

    /** Mutes or unmutes private chats. */
    suspend fun setMuted(chats: Set<ChatId>, on: Boolean)
}

sealed interface SendResult {
    data object Committed : SendResult
    data object Invalid : SendResult
    data object NoSuchChat : SendResult
}

/**
 * The outcome of [ChatRepository.setReactions], mirroring the messaging layer's reasons. [Committed] drops the
 * messaging event id, as [SendResult.Committed] drops the sent message's id: the UI does not need it.
 */
sealed interface SetReactionsResult {
    data object Committed : SetReactionsResult

    /** The same set as stored: nothing sent. */
    data object Unchanged : SetReactionsResult
    data object NoSuchMessage : SetReactionsResult

    /** Too many, a duplicate, or not an emoji (see [MessageReactions.MAX_PER_PERSON]). */
    data object Invalid : SetReactionsResult
}

/** The outcome of [ChatRepository.deleteMessages], mirroring the messaging layer's reasons. */
sealed interface DeleteMessagesResult {
    /** [deleted] messages were removed from this phone (ids already gone are not counted). */
    data class Committed(val deleted: Int) : DeleteMessagesResult

    /** Delete for everyone named a message that is not this phone's own. */
    data object NotOwn : DeleteMessagesResult
}
