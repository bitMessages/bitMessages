package com.yet1other.bit.database.message

import com.yet1other.bit.database.ContentOf
import com.yet1other.bit.database.MessagesBetween
import com.yet1other.bit.database.ReactionsBetween
import com.yet1other.bit.database.TextsAfter
import com.yet1other.bit.database.message.model.MessagePlace
import kotlinx.coroutines.flow.Flow

/** The messages of a private chat by place, a part at a time: no function here reads a whole chat (History.sq). */
interface HistoryDao {
    /** Now, and after each write that can change what [between] or [reactions] give, in any chat. */
    fun changes(): Flow<Unit>

    suspend fun placeOf(chatId: Long, messageId: ByteArray): MessagePlace?

    /** The [count] messages nearest to [place], the nearest first; [place] itself is not one. */
    suspend fun before(chatId: Long, place: MessagePlace, count: Int): List<MessagePlace>

    suspend fun after(chatId: Long, place: MessagePlace, count: Int): List<MessagePlace>

    /** In display order, both places in. */
    suspend fun between(chatId: Long, from: MessagePlace, to: MessagePlace): List<MessagesBetween>

    /** Those on the messages of [between]; there may be some of a message beside them. */
    suspend fun reactions(chatId: Long, from: MessagePlace, to: MessagePlace): List<ReactionsBetween>

    suspend fun firstUnread(chatId: Long): MessagePlace?

    suspend fun unreadAfter(chatId: Long, place: MessagePlace): Long

    suspend fun textsAfter(chatId: Long, place: MessagePlace, count: Int): List<TextsAfter>

    /** Another value when a message came or went or its text was replaced; the same after any other change. */
    fun content(chatId: Long): Flow<ContentOf>
}
