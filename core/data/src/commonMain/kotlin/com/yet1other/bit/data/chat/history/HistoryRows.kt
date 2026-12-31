package com.yet1other.bit.data.chat.history

import com.yet1other.bit.common.bytes.hexToBytes
import com.yet1other.bit.common.bytes.toHex
import com.yet1other.bit.data.chat.toDomain
import com.yet1other.bit.data.chat.toMessageId
import com.yet1other.bit.data.group.OwnPeer
import com.yet1other.bit.data.group.toDomain
import com.yet1other.bit.data.storage.now
import com.yet1other.bit.database.group.GroupHistoryDao
import com.yet1other.bit.database.message.HistoryDao
import com.yet1other.bit.database.message.model.MessagePlace
import com.yet1other.bit.domain.chat.model.ChatEntry
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.domain.chat.model.ChatMessage
import com.yet1other.bit.domain.chat.model.MessageKey
import com.yet1other.bit.domain.settings.SettingsRepository
import com.yet1other.bit.media.space.FreeSpace
import com.yet1other.bit.messaging.MessageId
import kotlin.concurrent.Volatile
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.onEach

internal class PlacedEntry(val place: MessagePlace, val entry: ChatEntry)

/** What a window reads of its chat, a part at a time. Places as in [HistoryDao]. */
internal interface HistoryRows {
    /** Now, and after each change that may show in a window. */
    fun changes(): Flow<Unit>

    suspend fun placeOf(key: MessageKey): MessagePlace?

    suspend fun before(place: MessagePlace, count: Int): List<MessagePlace>

    suspend fun after(place: MessagePlace, count: Int): List<MessagePlace>

    suspend fun between(from: MessagePlace, to: MessagePlace): List<PlacedEntry>

    suspend fun firstUnread(): MessagePlace?

    suspend fun unreadAfter(place: MessagePlace): Int

    /** [query] is not blank. */
    fun search(query: String): Flow<List<MessageKey>>
}

internal val MessagePlace.key
    get() = MessageKey(messageId.toHex())

/** A private chat: queries over the index. */
internal class PrivateRows(
    private val chat: ChatId,
    private val dao: HistoryDao,
    private val settings: SettingsRepository,
    private val space: FreeSpace,
    /** The files whose bytes come or go now. */
    private val moving: StateFlow<Set<MessageId>>,
) : HistoryRows {

    override fun changes(): Flow<Unit> =
        merge(dao.changes(), settings.readReceipts.map {}, space.isLow.map {}, moving.map {})

    override suspend fun placeOf(key: MessageKey) = key.toMessageId()?.let { dao.placeOf(chat.value, it.toBytes()) }

    override suspend fun before(place: MessagePlace, count: Int) = dao.before(chat.value, place, count)

    override suspend fun after(place: MessagePlace, count: Int) = dao.after(chat.value, place, count)

    override suspend fun between(from: MessagePlace, to: MessagePlace): List<PlacedEntry> {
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

/**
 * The search again after each change. SQLite ignores the case of ASCII letters only, so the texts are compared here,
 * some at a time. [textsAfter]: the texts behind a place, at most so many.
 */
private fun Flow<*>.searched(
    query: String,
    textsAfter: suspend (MessagePlace, Int) -> List<Pair<MessagePlace, String>>,
): Flow<List<MessageKey>> = mapLatest {
    val found = mutableListOf<MessageKey>()
    var place = MessagePlace.FIRST
    while (true) {
        val texts = textsAfter(place, SEARCH_CHUNK)
        for ((at, text) in texts) if (text.contains(query, ignoreCase = true)) found += at.key
        if (texts.size < SEARCH_CHUNK) break
        place = texts.last().first
    }
    found.toList()
}
    .distinctUntilChanged()

private const val SEARCH_CHUNK = 500

/**
 * Saved messages and the Live area: their repositories give the whole list, and the window is cut from it. The Live
 * area holds one day, and Saved changes only when the user does something. Nothing in them is ever unread.
 */
internal class ListRows(private val entries: Flow<List<ChatEntry>>) : HistoryRows {

    /** The list of the last change while [changes] is collected. */
    @Volatile private var latest: List<PlacedEntry>? = null

    override fun changes(): Flow<Unit> = entries.onEach { latest = it.placed() }.map {}

    private suspend fun all() = latest ?: entries.first().placed()

    private fun List<ChatEntry>.placed() = map {
        PlacedEntry(MessagePlace(it.at.toEpochMilliseconds(), 0, it.key.value.hexToBytes()), it)
    }

    override suspend fun placeOf(key: MessageKey) = all().firstOrNull { it.entry.key == key }?.place

    override suspend fun before(place: MessagePlace, count: Int) =
        all().asReversed().asSequence().map { it.place }.filter { it < place }.take(count).toList()

    override suspend fun after(place: MessagePlace, count: Int) =
        all().asSequence().map { it.place }.filter { it > place }.take(count).toList()

    override suspend fun between(from: MessagePlace, to: MessagePlace) =
        all().filter { it.place >= from && it.place <= to }

    override suspend fun firstUnread(): MessagePlace? = null

    override suspend fun unreadAfter(place: MessagePlace) = 0

    override fun search(query: String): Flow<List<MessageKey>> =
        entries
            .map { list ->
                list.filter { it is ChatMessage && it.text.contains(query, ignoreCase = true) }.map { it.key }
            }
            .distinctUntilChanged()
}

/** The order of the queries: SQLite compares a BLOB byte by byte, unsigned, and a shorter one stands first. */
internal operator fun MessagePlace.compareTo(other: MessagePlace): Int {
    val byTime = compareValuesBy(this, other, { it.sortKey }, { it.senderSeq })
    if (byTime != 0) return byTime
    for (i in 0 until minOf(messageId.size, other.messageId.size)) {
        val byByte = messageId[i].toUByte().compareTo(other.messageId[i].toUByte())
        if (byByte != 0) return byByte
    }
    return messageId.size.compareTo(other.messageId.size)
}
