package com.yet1other.bit.database.event

import app.cash.sqldelight.async.coroutines.awaitAsList
import app.cash.sqldelight.async.coroutines.awaitAsOne
import app.cash.sqldelight.async.coroutines.awaitAsOneOrNull
import app.cash.sqldelight.coroutines.asFlow
import com.yet1other.bit.common.AppDispatchers
import com.yet1other.bit.database.AppDatabase
import com.yet1other.bit.database.EventsBetween
import com.yet1other.bit.database.Private_event
import com.yet1other.bit.database.event.model.NewPrivateEvent
import com.yet1other.bit.database.event.model.PrivateEventKind
import com.yet1other.bit.database.message.model.MessagePlace
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext

@Inject
internal class DefaultPrivateEventDao(
    private val database: AppDatabase,
    private val dispatchers: AppDispatchers,
) : PrivateEventDao {

    private val rows
        get() = database.privateEventQueries

    override suspend fun add(peerId: ByteArray, event: NewPrivateEvent): Boolean = io {
        database.transactionWithResult {
            val chats = database.chatQueries
            val chat = chats.chatIdForPeer(peerId).awaitAsOneOrNull() ?: return@transactionWithResult false
            rows.insertEvent(Private_event(event.id, chat, event.kind, event.atMs, event.seconds, event.outcome))
            chats.touchChat(event.atMs, chat)
            if (event.kind == PrivateEventKind.CALL_OUT) chats.unarchiveForOwnMessage(chat)
            else chats.unarchiveForPeerMessage(chat)
            true
        }
    }

    // As in DefaultHistoryDao: the query never runs here, its flow tells of the writes to its table.
    override fun changes(): Flow<Unit> = rows.eventsOfChat(0).asFlow().map {}

    override suspend fun placeOf(chatId: Long, eventId: ByteArray): MessagePlace? = io {
        rows.eventPlaceOf(eventId, chatId, ::place).awaitAsOneOrNull()
    }

    override suspend fun before(chatId: Long, place: MessagePlace, count: Int): List<MessagePlace> = io {
        rows
            .eventPlacesBefore(chatId, place.sortKey, place.senderSeq, place.messageId, count.toLong(), ::place)
            .awaitAsList()
    }

    override suspend fun after(chatId: Long, place: MessagePlace, count: Int): List<MessagePlace> = io {
        rows
            .eventPlacesAfter(chatId, place.sortKey, place.senderSeq, place.messageId, count.toLong(), ::place)
            .awaitAsList()
    }

    override suspend fun between(chatId: Long, fromMs: Long, toMs: Long): List<EventsBetween> = io {
        rows.eventsBetween(chatId, fromMs, toMs).awaitAsList()
    }

    // Asks first: a DELETE of no row still makes every query of the table read again.
    override suspend fun clear(chatId: Long): Int = io {
        database.transactionWithResult {
            val count = rows.eventsOfChat(chatId).awaitAsOne().toInt()
            if (count > 0) rows.clearEvents(chatId)
            count
        }
    }

    private fun place(at: Long, id: ByteArray) = MessagePlace(at, 0, id)

    private suspend fun <T> io(block: suspend () -> T): T = withContext(dispatchers.io) { block() }
}
