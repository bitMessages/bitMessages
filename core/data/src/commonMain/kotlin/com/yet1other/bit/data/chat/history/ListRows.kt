package com.yet1other.bit.data.chat.history

import com.yet1other.bit.common.bytes.hexToBytes
import com.yet1other.bit.database.message.model.MessagePlace
import com.yet1other.bit.domain.chat.model.ChatEntry
import com.yet1other.bit.domain.chat.model.ChatMessage
import com.yet1other.bit.domain.chat.model.MessageKey
import kotlin.concurrent.Volatile
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach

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
