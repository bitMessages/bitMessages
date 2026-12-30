package com.yet1other.bit.database.group

import com.yet1other.bit.database.GroupContentOf
import com.yet1other.bit.database.GroupMessagesBetween
import com.yet1other.bit.database.GroupTextsAfter
import com.yet1other.bit.database.LinePeopleBetween
import com.yet1other.bit.database.message.model.MessagePlace
import kotlinx.coroutines.flow.Flow

/**
 * The messages and lines of a group by place, as [com.yet1other.bit.database.message.HistoryDao] for a private chat.
 * The counter stands for the sender_seq in a [MessagePlace]. Nothing of a blocked member is in any answer.
 */
interface GroupHistoryDao {
    fun changes(): Flow<Unit>

    suspend fun placeOf(chatId: Long, messageId: ByteArray): MessagePlace?

    suspend fun before(chatId: Long, place: MessagePlace, count: Int): List<MessagePlace>

    suspend fun after(chatId: Long, place: MessagePlace, count: Int): List<MessagePlace>

    suspend fun between(chatId: Long, from: MessagePlace, to: MessagePlace): List<GroupMessagesBetween>

    /** Of the lines of [between]; there may be some of a line beside them. */
    suspend fun people(chatId: Long, from: MessagePlace, to: MessagePlace): List<LinePeopleBetween>

    suspend fun firstUnread(chatId: Long): MessagePlace?

    suspend fun unreadAfter(chatId: Long, place: MessagePlace): Long

    /** What stands up to and with [upTo] is read. Nothing when that message is gone. */
    suspend fun markRead(chatId: Long, upTo: ByteArray)

    suspend fun textsAfter(chatId: Long, place: MessagePlace, count: Int): List<GroupTextsAfter>

    fun content(chatId: Long): Flow<GroupContentOf>
}
