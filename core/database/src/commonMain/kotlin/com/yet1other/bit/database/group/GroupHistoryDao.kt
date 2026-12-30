package com.yet1other.bit.database.group

import app.cash.sqldelight.async.coroutines.awaitAsList
import app.cash.sqldelight.async.coroutines.awaitAsOne
import app.cash.sqldelight.async.coroutines.awaitAsOneOrNull
import app.cash.sqldelight.coroutines.asFlow
import com.yet1other.bit.common.AppDispatchers
import com.yet1other.bit.database.AppDatabase
import com.yet1other.bit.database.GroupContentOf
import com.yet1other.bit.database.GroupMessagesBetween
import com.yet1other.bit.database.GroupTextsAfter
import com.yet1other.bit.database.LinePeopleBetween
import com.yet1other.bit.database.message.model.MessagePlace
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.withContext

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

@Inject
internal class DefaultGroupHistoryDao(
    private val database: AppDatabase,
    private val dispatchers: AppDispatchers,
) : GroupHistoryDao {

    private val rows
        get() = database.groupQueries

    // As in DefaultHistoryDao: the queries never run here, their flows tell of the writes to their tables.
    override fun changes(): Flow<Unit> =
        merge(
                rows.groupMessagesBetween(0, 0, 0, 0, NO_ID, 0, NO_ID).asFlow(),
                rows.linePeopleBetween(0, 0, 0).asFlow(),
            )
            .map {}

    override suspend fun placeOf(chatId: Long, messageId: ByteArray) = io {
        rows.groupPlaceOf(messageId, chatId, ::MessagePlace).awaitAsOneOrNull()
    }

    override suspend fun before(chatId: Long, place: MessagePlace, count: Int) = io {
        rows
            .groupPlacesBefore(chatId, place.sortKey, place.senderSeq, place.messageId, count.toLong(), ::MessagePlace)
            .awaitAsList()
    }

    override suspend fun after(chatId: Long, place: MessagePlace, count: Int) = io {
        rows
            .groupPlacesAfter(chatId, place.sortKey, place.senderSeq, place.messageId, count.toLong(), ::MessagePlace)
            .awaitAsList()
    }

    override suspend fun between(chatId: Long, from: MessagePlace, to: MessagePlace) = io {
        rows
            .groupMessagesBetween(
                chat_id = chatId,
                from_key = from.sortKey,
                from_counter = from.senderSeq,
                from_id = from.messageId,
                to_key = to.sortKey,
                to_counter = to.senderSeq,
                to_id = to.messageId,
            )
            .awaitAsList()
    }

    override suspend fun people(chatId: Long, from: MessagePlace, to: MessagePlace) = io {
        rows.linePeopleBetween(chatId, from.sortKey, to.sortKey).awaitAsList()
    }

    override suspend fun firstUnread(chatId: Long) = io {
        rows.groupFirstUnread(chatId, ::MessagePlace).awaitAsOneOrNull()
    }

    override suspend fun unreadAfter(chatId: Long, place: MessagePlace) = io {
        rows.groupUnreadAfter(chatId, place.sortKey, place.senderSeq, place.messageId).awaitAsOne()
    }

    override suspend fun markRead(chatId: Long, upTo: ByteArray) = io {
        database.transaction {
            val place = rows.groupPlaceOf(upTo, chatId, ::MessagePlace).awaitAsOneOrNull() ?: return@transaction
            if (rows.groupUnreadUpTo(chatId, place.sortKey, place.senderSeq, place.messageId).awaitAsOne() == 0L)
                return@transaction
            rows.clearGroupUnreadUpTo(chatId, place.sortKey, place.senderSeq, place.messageId)
        }
    }

    override suspend fun textsAfter(chatId: Long, place: MessagePlace, count: Int) = io {
        rows.groupTextsAfter(chatId, place.sortKey, place.senderSeq, place.messageId, count.toLong()).awaitAsList()
    }

    override fun content(chatId: Long): Flow<GroupContentOf> =
        rows.groupContentOf(chatId).asFlow().map { io { it.awaitAsOne() } }.distinctUntilChanged()

    private suspend fun <T> io(block: suspend () -> T): T = withContext(dispatchers.io) { block() }

    private companion object {
        val NO_ID = ByteArray(0)
    }
}
