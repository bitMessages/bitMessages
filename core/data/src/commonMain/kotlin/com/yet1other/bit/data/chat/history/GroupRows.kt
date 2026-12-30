package com.yet1other.bit.data.chat.history

import com.yet1other.bit.common.bytes.toHex
import com.yet1other.bit.data.chat.toDomain
import com.yet1other.bit.data.chat.toMessageId
import com.yet1other.bit.data.group.OwnPeer
import com.yet1other.bit.data.group.toDomain
import com.yet1other.bit.data.storage.now
import com.yet1other.bit.database.group.GroupHistoryDao
import com.yet1other.bit.database.message.model.MessagePlace
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.domain.chat.model.MessageKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge

/** A group: queries over the index, as for a private chat, with the lines about it between the messages. */
internal class GroupRows(private val chat: ChatId, private val dao: GroupHistoryDao, private val own: OwnPeer) :
    HistoryRows {

    override fun changes(): Flow<Unit> = merge(dao.changes(), own.changes().map {})

    override suspend fun placeOf(key: MessageKey) = key.toMessageId()?.let { dao.placeOf(chat.value, it.toBytes()) }

    override suspend fun before(place: MessagePlace, count: Int) = dao.before(chat.value, place, count)

    override suspend fun after(place: MessagePlace, count: Int) = dao.after(chat.value, place, count)

    override suspend fun between(from: MessagePlace, to: MessagePlace): List<PlacedEntry> {
        val rows = dao.between(chat.value, from, to)
        if (rows.isEmpty()) return emptyList()
        val people = dao.people(chat.value, from, to).groupBy { it.message_id.toHex() }
        val you = if (people.isEmpty()) null else own.now()
        return rows.mapNotNull { row ->
            row.toDomain(people[row.message_id.toHex()].orEmpty(), you)?.let {
                PlacedEntry(MessagePlace(row.sort_key, row.counter, row.message_id), it)
            }
        }
    }

    override suspend fun firstUnread() = dao.firstUnread(chat.value)

    override suspend fun unreadAfter(place: MessagePlace) = dao.unreadAfter(chat.value, place).toInt()

    override fun search(query: String): Flow<List<MessageKey>> =
        dao.content(chat.value).searched(query) { place, count ->
            dao.textsAfter(chat.value, place, count).map {
                MessagePlace(it.sort_key, it.counter, it.message_id) to it.body
            }
        }
}
