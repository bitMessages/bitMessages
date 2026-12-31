package com.yet1other.bit.data.chat.history

import com.yet1other.bit.common.bytes.toHex
import com.yet1other.bit.database.message.HistoryDao
import com.yet1other.bit.database.message.model.MessagePlace
import com.yet1other.bit.domain.chat.model.MessageKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.mapLatest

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

/**
 * The search again after each change. SQLite ignores the case of ASCII letters only, so the texts are compared here,
 * some at a time. [textsAfter]: the texts behind a place, at most so many.
 */
internal fun Flow<*>.searched(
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
