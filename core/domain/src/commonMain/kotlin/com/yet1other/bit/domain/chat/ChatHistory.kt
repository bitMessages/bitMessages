package com.yet1other.bit.domain.chat

import kotlinx.coroutines.flow.Flow
import kotlin.time.Instant

/**
 * The messages of a chat as an open chat reads them: a window around a place, never the whole chat. It replaces
 * [ChatRepository.messages], [ChatRepository.entries] and [ChatRepository.markRead], which go with their last reader.
 * Works for every kind of chat.
 */
interface ChatHistoryRepository {
    /** One per open chat. Holds nothing until [ChatHistory.window] is collected. */
    fun history(chat: ChatId, start: HistoryPlace): ChatHistory

    /** One message, wherever it is: message info, who reacted, the quoted one. Null once it is gone. */
    fun message(chat: ChatId, key: MessageKey): Flow<ChatMessage?>

    /** Those of [keys] that are still here, in display order: a selection can hold messages out of the window. */
    suspend fun messages(chat: ChatId, keys: Set<MessageKey>): List<ChatMessage>

    /**
     * The messages of [chat] whose text holds [query], ignoring case, in display order: all of them, also out of the
     * window. A message without a text is never one. Emits again when the answer changes.
     */
    fun search(chat: ChatId, query: String): Flow<List<MessageKey>>

    /**
     * The peer's messages of [chat] up to and with [upTo], in display order, were on the screen: the unread count falls by
     * those of them that were unread, and with read receipts on the peer gets a receipt for them. Never moves back; [upTo]
     * that is gone or yours changes nothing. Cheap to repeat: the caller batches, one receipt may stand for many.
     */
    suspend fun markRead(chat: ChatId, upTo: MessageKey)

    /** Deletes every message of [chat] on this phone, as [ChatRepository.deleteMessages] with all its keys would. */
    suspend fun clear(chat: ChatId): DeleteMessagesResult
}

interface ChatHistory {
    /**
     * The window; emits again after every change in it, after a move, and when [HistoryWindow.newer] changes. A change in the
     * window (a tick, a reaction, a part of a voice note) never moves it. While it reaches the end of the chat it grows
     * with new messages, and drops the oldest ones past the limit. Collected once.
     */
    val window: Flow<HistoryWindow>

    /**
     * Opens the window around [place]. False when that is not in the chat (any more): the window stays. A call made while
     * another one runs wins over it.
     */
    suspend fun goTo(place: HistoryPlace): Boolean

    /** The user came near the first, or the last, entry of the window. Nothing at the end of the chat. Cheap to repeat. */
    fun loadOlder()

    fun loadNewer()
}

/** Where a chat opens or goes to. */
sealed interface HistoryPlace {
    /** The end of the chat. */
    data object Newest : HistoryPlace

    /** The first message of the peer that is not read yet; [Newest] when there is none. */
    data object FirstUnread : HistoryPlace

    data class Message(val key: MessageKey) : HistoryPlace

    /** The first entry at or after [at] (a day picked in the calendar); [Newest] when there is none. */
    data class Time(val at: Instant) : HistoryPlace
}

/**
 * Part of a chat, oldest first, without holes.
 *
 * [at]: the entry the last move was for, null for the end of the chat; the list goes there when [move] changed, and
 * stays where it is when only the rest did. [hasOlder], [hasNewer]: the chat goes on past the window. [newer]: messages
 * of the peer after the window, for the button down. [unread]: what was unread when the chat opened, never changed after:
 * the line "N new messages" stands before it. Null: nothing was.
 */
data class HistoryWindow(
    val entries: List<ChatEntry>,
    val at: MessageKey?,
    val move: Int,
    val hasOlder: Boolean,
    val hasNewer: Boolean,
    val newer: Int,
    val unread: Unread?,
) {
    /** [first]: the first unread message in display order. [count]: how many there were. */
    data class Unread(val first: MessageKey, val count: Int)
}
