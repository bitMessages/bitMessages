package com.yet1other.bit.database.message

import app.cash.sqldelight.async.coroutines.awaitAsList
import app.cash.sqldelight.async.coroutines.awaitAsOne
import app.cash.sqldelight.async.coroutines.awaitAsOneOrNull
import app.cash.sqldelight.coroutines.asFlow
import com.yet1other.bit.common.AppDispatchers
import com.yet1other.bit.database.AppDatabase
import com.yet1other.bit.database.ContentOf
import com.yet1other.bit.database.MessagesBetween
import com.yet1other.bit.database.ReactionsBetween
import com.yet1other.bit.database.TextsAfter
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.withContext

/** A place in the display order of a chat (§6.3). It holds also when its message is gone. */
class MessagePlace(val sortKey: Long, val senderSeq: Long, val messageId: ByteArray) {
    companion object {
        /** Before every message, and after every message. A message id has 16 bytes. */
        val FIRST = MessagePlace(Long.MIN_VALUE, Long.MIN_VALUE, ByteArray(0))
        val LAST = MessagePlace(Long.MAX_VALUE, Long.MAX_VALUE, ByteArray(17) { -1 })
    }
}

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

@Inject
internal class DefaultHistoryDao(
    private val database: AppDatabase,
    private val dispatchers: AppDispatchers,
) : HistoryDao {

    private val history
        get() = database.historyQueries

    // The queries never run here: a Query knows its tables, and its flow tells of every write to them.
    override fun changes(): Flow<Unit> =
        merge(
                history.messagesBetween(0, 0, 0, 0, NO_ID, 0, NO_ID).asFlow(),
                history.reactionsBetween(0, 0, 0).asFlow(),
            )
            .map {}

    override suspend fun placeOf(chatId: Long, messageId: ByteArray): MessagePlace? =
        withContext(dispatchers.io) {
            history.placeOf(messageId, chatId, ::MessagePlace).awaitAsOneOrNull()
        }

    override suspend fun before(chatId: Long, place: MessagePlace, count: Int): List<MessagePlace> =
        withContext(dispatchers.io) {
            history
                .placesBefore(chatId, place.sortKey, place.senderSeq, place.messageId, count.toLong(), ::MessagePlace)
                .awaitAsList()
        }

    override suspend fun after(chatId: Long, place: MessagePlace, count: Int): List<MessagePlace> =
        withContext(dispatchers.io) {
            history
                .placesAfter(chatId, place.sortKey, place.senderSeq, place.messageId, count.toLong(), ::MessagePlace)
                .awaitAsList()
        }

    override suspend fun between(chatId: Long, from: MessagePlace, to: MessagePlace): List<MessagesBetween> =
        withContext(dispatchers.io) {
            history
                .messagesBetween(
                    chat_id = chatId,
                    from_key = from.sortKey,
                    from_seq = from.senderSeq,
                    from_id = from.messageId,
                    to_key = to.sortKey,
                    to_seq = to.senderSeq,
                    to_id = to.messageId,
                )
                .awaitAsList()
        }

    override suspend fun reactions(chatId: Long, from: MessagePlace, to: MessagePlace): List<ReactionsBetween> =
        withContext(dispatchers.io) {
            history.reactionsBetween(chatId, from.sortKey, to.sortKey).awaitAsList()
        }

    override suspend fun firstUnread(chatId: Long): MessagePlace? =
        withContext(dispatchers.io) {
            history.firstUnread(chatId, ::MessagePlace).awaitAsOneOrNull()
        }

    override suspend fun unreadAfter(chatId: Long, place: MessagePlace): Long =
        withContext(dispatchers.io) {
            history.unreadAfter(chatId, place.sortKey, place.senderSeq, place.messageId).awaitAsOne()
        }

    override suspend fun textsAfter(chatId: Long, place: MessagePlace, count: Int): List<TextsAfter> =
        withContext(dispatchers.io) {
            history.textsAfter(chatId, place.sortKey, place.senderSeq, place.messageId, count.toLong()).awaitAsList()
        }

    override fun content(chatId: Long): Flow<ContentOf> =
        history
            .contentOf(chatId)
            .asFlow()
            .map { withContext(dispatchers.io) { it.awaitAsOne() } }
            .distinctUntilChanged()

    private companion object {
        val NO_ID = ByteArray(0)
    }
}
