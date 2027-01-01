package com.yet1other.bit.data.chat.history

import com.yet1other.bit.common.bytes.toHex
import com.yet1other.bit.data.call.pastCall
import com.yet1other.bit.data.chat.toDomain
import com.yet1other.bit.data.chat.toMessageId
import com.yet1other.bit.data.group.toDomain
import com.yet1other.bit.data.storage.now
import com.yet1other.bit.database.event.PrivateEventDao
import com.yet1other.bit.database.event.model.eventPlace
import com.yet1other.bit.database.message.HistoryDao
import com.yet1other.bit.database.message.model.MessagePlace
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.domain.chat.model.ChatNote
import com.yet1other.bit.domain.chat.model.MessageKey
import com.yet1other.bit.domain.settings.SettingsRepository
import com.yet1other.bit.media.space.FreeSpace
import com.yet1other.bit.messaging.model.MessageId
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge

/** A private chat: queries over the index. Its calls stand among its messages by their time. */
internal class PrivateRows(
    private val chat: ChatId,
    private val dao: HistoryDao,
    private val events: PrivateEventDao,
    private val settings: SettingsRepository,
    private val space: FreeSpace,
    /** The files whose bytes come or go now. */
    private val moving: StateFlow<Set<MessageId>>,
) : HistoryRows {

    override fun changes(): Flow<Unit> =
        merge(dao.changes(), events.changes(), settings.readReceipts.map {}, space.isLow.map {}, moving.map {})

    override suspend fun placeOf(key: MessageKey): MessagePlace? {
        val id = key.toMessageId()?.toBytes() ?: return null
        return dao.placeOf(chat.value, id) ?: events.placeOf(chat.value, id)
    }

    override suspend fun before(place: MessagePlace, count: Int): List<MessagePlace> =
        (dao.before(chat.value, place, count) + events.before(chat.value, place, count))
            .sortedWith { one, other -> other.compareTo(one) }
            .take(count)

    override suspend fun after(place: MessagePlace, count: Int): List<MessagePlace> =
        (dao.after(chat.value, place, count) + events.after(chat.value, place, count))
            .sortedWith { one, other -> one.compareTo(other) }
            .take(count)

    override suspend fun between(from: MessagePlace, to: MessagePlace): List<PlacedEntry> =
        (messages(from, to) + calls(from, to)).sortedWith { one, other -> one.place.compareTo(other.place) }

    private suspend fun calls(from: MessagePlace, to: MessagePlace): List<PlacedEntry> =
        events.between(chat.value, from.sortKey, to.sortKey).mapNotNull { row ->
            val place = eventPlace(row.at, row.event_id).takeIf { it >= from && it <= to }
            val call = pastCall(row.kind, row.at, row.seconds, row.outcome)
            if (place == null || call == null) null else PlacedEntry(place, ChatNote.Call(place.key, call))
        }

    private suspend fun messages(from: MessagePlace, to: MessagePlace): List<PlacedEntry> {
        val rows = dao.between(chat.value, from, to)
        if (rows.isEmpty()) return emptyList()
        val showRead = settings.readReceipts.now()
        val room = HashMap<Long, Boolean>()
        val movingNow = moving.value
        val reactions = dao.reactions(chat.value, from, to).groupBy { it.message_id.toHex() }
        return rows.map { row ->
            val message = row.toDomain(showRead, movingNow) { more -> room.getOrPut(more) { space.isEnough(more) } }
            val withReactions = reactions[message.key.value]?.let { message.copy(reactions = it.toDomain()) } ?: message
            PlacedEntry(MessagePlace(row.sort_key, row.sender_seq, row.message_id), withReactions)
        }
    }

    override suspend fun firstUnread() = dao.firstUnread(chat.value)

    override suspend fun unreadAfter(place: MessagePlace) = dao.unreadAfter(chat.value, place).toInt()

    override fun search(query: String): Flow<List<MessageKey>> =
        dao.content(chat.value).searched(query) { place, count ->
            dao.textsAfter(chat.value, place, count).map {
                MessagePlace(it.sort_key, it.sender_seq, it.message_id) to it.body
            }
        }
}
