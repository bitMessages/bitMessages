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
import com.yet1other.bit.database.message.model.MessagePlace
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.withContext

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
