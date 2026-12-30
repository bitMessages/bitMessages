package com.yet1other.bit.feature.chat

import com.yet1other.bit.domain.chat.ChatHistory
import com.yet1other.bit.domain.chat.ChatHistoryRepository
import com.yet1other.bit.domain.chat.model.ChatEntry
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.domain.chat.model.ChatMessage
import com.yet1other.bit.domain.chat.model.DeleteMessagesResult
import com.yet1other.bit.domain.chat.model.GoTo
import com.yet1other.bit.domain.chat.model.HistoryPlace
import com.yet1other.bit.domain.chat.model.HistoryWindow
import com.yet1other.bit.domain.chat.model.MessageKey
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update

/**
 * The contract of [ChatHistoryRepository] over the lists a test changes. [side]: how many entries a window has around
 * its place, all of them by default; [more]: per load. A test puts the keys of unread messages in [unread].
 */
internal class TestHistory(
    var side: Int = Int.MAX_VALUE,
    var more: Int = 40,
    private val entries: (ChatId) -> Flow<List<ChatEntry>>,
) : ChatHistoryRepository {

    private data class View(val first: MessageKey?, val last: MessageKey?, val at: MessageKey?, val move: Int)

    val unread = MutableStateFlow(emptySet<MessageKey>())

    /** Every place the chat was asked to go to, and every mark, in order. */
    val moves = mutableListOf<HistoryPlace>()
    val marks = mutableListOf<MessageKey>()
    val queries = mutableListOf<String>()
    val cleared = mutableListOf<ChatId>()

    /** Deleted between the look for its place and the read of the window: in no window, and [entries] have it still. */
    var goneInRead: MessageKey? = null

    /** Deleted before the move, and the window does not know it yet. */
    var goneInMove: MessageKey? = null

    /** Run before the call does something: to hold it or to fail it. */
    var onMark: suspend () -> Unit = {}
    var onClear: suspend () -> Unit = {}
    var onMove: suspend () -> Unit = {}
    var onMessages: suspend () -> Unit = {}

    /** The last one an open chat asked for. */
    var opened: ChatHistory? = null
        private set

    override fun history(chat: ChatId, start: HistoryPlace): ChatHistory = window(chat, start).also { opened = it }

    private fun window(chat: ChatId, start: HistoryPlace): ChatHistory =
        object : ChatHistory {
            private val view = MutableStateFlow<View?>(null)
            private var latest = emptyList<ChatEntry>()
            private var opened: HistoryWindow.Unread? = null

            override val window: Flow<HistoryWindow> =
                combine(entries(chat), view, unread) { list, now, _ ->
                        latest = list
                        if (now != null) return@combine cut(list, now)
                        opened =
                            list
                                .firstOrNull { it.key in unread.value }
                                ?.let { HistoryWindow.Unread(it.key, unread.value.size) }
                        view.value = around(start, 0) ?: around(HistoryPlace.Newest, 0)
                        null
                    }
                    .filterNotNull()

            private fun cut(list: List<ChatEntry>, now: View): HistoryWindow {
                val from = now.first?.let { indexOf(it) }?.coerceAtLeast(0) ?: 0
                val to = now.last?.let { indexOf(it) }?.takeIf { it >= 0 } ?: list.lastIndex
                return HistoryWindow(
                    entries = list.subList(from, to + 1).filter { it.key != goneInRead },
                    at = now.at,
                    move = now.move,
                    hasOlder = from > 0,
                    hasNewer = to < list.lastIndex,
                    unread = opened,
                    unreadNow = unread.value.size,
                )
            }

            private fun indexOf(key: MessageKey) = latest.indexOfFirst { it.key == key }

            /** The key [count] places from [index], or null past either end. */
            private fun key(index: Int, count: Int): MessageKey? =
                (index.toLong() + count).takeIf { it > 0 && it < latest.lastIndex }?.let { latest[it.toInt()].key }

            private fun around(place: HistoryPlace, move: Int): View? {
                val index =
                    when (place) {
                        HistoryPlace.Newest -> -1
                        HistoryPlace.FirstUnread -> latest.indexOfFirst { it.key in unread.value }
                        is HistoryPlace.Message -> indexOf(place.key).also { if (it < 0) return null }
                        is HistoryPlace.Time -> latest.indexOfFirst { it.at >= place.at }
                    }
                if (index < 0) return View(key(latest.size, -side), last = null, at = null, move)
                return View(key(index, -side), key(index, side), latest[index].key, move)
            }

            override suspend fun goTo(place: HistoryPlace): GoTo {
                moves += place
                onMove()
                if (place is HistoryPlace.Message && place.key == goneInMove) return GoTo.Gone
                val next = around(place, (view.value?.move ?: 0) + 1) ?: return GoTo.Gone
                view.value = next
                return GoTo.Shown
            }

            override fun loadOlder() = view.update { now ->
                now?.first?.let { now.copy(first = key(indexOf(it), -more)) } ?: now
            }

            override fun loadNewer() = view.update { now ->
                now?.last?.let { now.copy(last = key(indexOf(it), more)) } ?: now
            }
        }

    override fun message(chat: ChatId, key: MessageKey): Flow<ChatMessage?> =
        entries(chat).map { list -> list.firstOrNull { it.key == key } as? ChatMessage }

    override suspend fun messages(chat: ChatId, keys: Set<MessageKey>): List<ChatMessage> {
        onMessages()
        return entries(chat).first().filterIsInstance<ChatMessage>().filter { it.key in keys }
    }

    override fun search(chat: ChatId, query: String): Flow<List<MessageKey>> {
        queries += query
        val needle = query.trim()
        if (needle.isEmpty()) return flowOf(emptyList())
        return entries(chat).map { list ->
            list.filter { it is ChatMessage && it.text.contains(needle, ignoreCase = true) }.map { it.key }
        }
    }

    override suspend fun markRead(chat: ChatId, upTo: MessageKey) {
        onMark()
        marks += upTo
        val list = entries(chat).first()
        unread.value -= list.take(list.indexOfFirst { it.key == upTo } + 1).mapTo(HashSet()) { it.key }
    }

    override suspend fun clear(chat: ChatId): DeleteMessagesResult {
        onClear()
        cleared += chat
        return DeleteMessagesResult.Committed(0)
    }
}
