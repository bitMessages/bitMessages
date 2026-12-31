package com.yet1other.bit.data.chat.history

import com.yet1other.bit.common.AppDispatchers
import com.yet1other.bit.data.storage.shown
import com.yet1other.bit.data.storage.stored
import com.yet1other.bit.database.message.model.MessagePlace
import com.yet1other.bit.domain.chat.ChatHistory
import com.yet1other.bit.domain.chat.model.GoTo
import com.yet1other.bit.domain.chat.model.HistoryPlace
import com.yet1other.bit.domain.chat.model.HistoryWindow
import com.yet1other.bit.domain.chat.model.MessageKey
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.flow.update

/**
 * To be tuned by the measurement (HistoryMeasureTest). [side]: around a place. [more]: per load. [most]: in the window.
 */
internal class HistorySizes(val side: Int = 60, val more: Int = 40, val most: Int = 240)

/**
 * The window is two places, not a list: every change reads the messages between them again, so one that came late, went
 * or changed needs no case of its own. Only the collector of [window] touches [view]; the calls leave what they want in
 * [asked].
 */
internal class WindowedChatHistory(
    start: HistoryPlace,
    private val dispatchers: AppDispatchers,
    private val sizes: HistorySizes = HistorySizes(),
    private val open: suspend () -> HistoryRows,
) : ChatHistory {

    /**
     * A window without [last] reaches the end of the chat and grows with it. [keepsFirst]: a full one drops its last
     * entries.
     */
    private data class View(
        val first: MessagePlace,
        val last: MessagePlace?,
        val at: MessageKey?,
        val move: Int,
        val keepsFirst: Boolean = false,
    )

    private class Move(val place: HistoryPlace) {
        val answer = CompletableDeferred<GoTo>()
    }

    private data class Asked(val move: Move? = null, val older: Boolean = false, val newer: Boolean = false)

    private val start = MutableStateFlow(start)
    private val collected = MutableStateFlow(false)
    private val asked = MutableStateFlow(Asked())
    private var view: View? = null
    private var unread: HistoryWindow.Unread? = null

    // The outer flow ends with the screen, the inner one also with a read the database refused, and then starts again.
    override val window: Flow<HistoryWindow> = flow {
        collected.value = true
        try {
            emitAll(windows.shown("read the window of a chat"))
        } finally {
            // The next collection opens anew, where a goTo until then says.
            view = null
            unread = null
            collected.value = false
            overtake()
        }
    }

    private val windows: Flow<HistoryWindow>
        get() = flow {
            val rows = open()
            merge(rows.changes(), asked.map {}).conflate().collect { read(rows)?.let { emit(it) } }
        }
            .distinctUntilChanged()
            .flowOn(dispatchers.default)

    override suspend fun goTo(place: HistoryPlace): GoTo = stored {
        if (!collected.value) {
            if (place is HistoryPlace.Message && open().placeOf(place.key) == null) return@stored GoTo.Gone
            start.value = place
            return@stored GoTo.Shown
        }
        val move = Move(place)
        asked.getAndUpdate { it.copy(move = move) }.move?.answer?.complete(GoTo.Overtaken)
        if (!collected.value) overtake()
        move.answer.await()
    }

    override fun loadOlder() = asked.update { it.copy(older = true) }

    override fun loadNewer() = asked.update { it.copy(newer = true) }

    private fun overtake() {
        asked.getAndUpdate { Asked() }.move?.answer?.complete(GoTo.Overtaken)
    }

    /** Null when a later [goTo] came meanwhile: it is next. */
    private suspend fun read(rows: HistoryRows): HistoryWindow? {
        val ask = asked.getAndUpdate { Asked(it.move) }
        try {
            val move = ask.move
            var next = view ?: opened(rows)
            if (move != null) {
                val moved = around(rows, move.place, next.move + 1)
                if (moved == null) {
                    done(move, GoTo.Gone)
                } else {
                    next = moved
                }
            }
            if (ask.older) next = next.copy(first = older(rows, next.first), keepsFirst = true)
            if (ask.newer) next = next.copy(last = next.last?.let { newer(rows, it) }, keepsFirst = false)
            val (fitted, entries) = fit(rows, next)
            if (asked.value.move !== move && asked.value.move != null) return null
            view = fitted
            move?.let { done(it, GoTo.Shown) }
            return HistoryWindow(
                entries = entries.map { it.entry },
                at = fitted.at,
                move = fitted.move,
                hasOlder = fitted.first !== MessagePlace.FIRST,
                hasNewer = fitted.last != null,
                unread = unread,
                unreadNow = rows.unreadAfter(MessagePlace.FIRST),
            )
        } catch (e: Exception) {
            // The database refused: the read starts again, and what was asked with it.
            asked.update { it.copy(older = it.older || ask.older, newer = it.newer || ask.newer) }
            throw e
        }
    }

    private fun done(move: Move, answer: GoTo) {
        asked.update { if (it.move === move) it.copy(move = null) else it }
        move.answer.complete(answer)
    }

    /** What is unread now is what the line stands before; reading it is what changes it. */
    private suspend fun opened(rows: HistoryRows): View {
        unread = rows.firstUnread()?.let { HistoryWindow.Unread(it.key, 1 + rows.unreadAfter(it)) }
        return around(rows, start.value, move = 0) ?: newest(rows, move = 0)
    }

    /** Null when [place] is a message that is gone. */
    private suspend fun around(rows: HistoryRows, place: HistoryPlace, move: Int): View? {
        val middle =
            when (place) {
                HistoryPlace.Newest -> null
                HistoryPlace.FirstUnread -> rows.firstUnread()
                is HistoryPlace.Message -> rows.placeOf(place.key) ?: return null
                is HistoryPlace.Time ->
                    rows
                        .after(MessagePlace(place.at.toEpochMilliseconds(), Long.MIN_VALUE, ByteArray(0)), 1)
                        .firstOrNull()
            } ?: return newest(rows, move)
        return View(older(rows, middle, sizes.side), newer(rows, middle, sizes.side), middle.key, move)
    }

    private suspend fun newest(rows: HistoryRows, move: Int) =
        View(older(rows, MessagePlace.LAST, sizes.side), last = null, at = null, move)

    /** The place [count] messages before [place], or the start of the chat. */
    private suspend fun older(rows: HistoryRows, place: MessagePlace, count: Int = sizes.more): MessagePlace =
        if (place === MessagePlace.FIRST) place
        else rows.before(place, count).takeIf { it.size == count }?.last() ?: MessagePlace.FIRST

    /** The place [count] messages after [place], or null for the end of the chat. */
    private suspend fun newer(rows: HistoryRows, place: MessagePlace, count: Int = sizes.more): MessagePlace? =
        rows.after(place, count).takeIf { it.size == count }?.last()

    /** Reads [view], with more around it when messages of it went, and without what is too much. */
    private suspend fun fit(rows: HistoryRows, view: View): Pair<View, List<PlacedEntry>> {
        var fitted = view
        var entries: List<PlacedEntry>
        while (true) {
            if (fitted.first !== MessagePlace.FIRST && rows.before(fitted.first, 1).isEmpty())
                fitted = fitted.copy(first = MessagePlace.FIRST)
            fitted.last?.let { if (rows.after(it, 1).isEmpty()) fitted = fitted.copy(last = null) }
            entries = rows.between(fitted.first, fitted.last ?: MessagePlace.LAST)
            if (entries.size >= sizes.more || (fitted.first === MessagePlace.FIRST && fitted.last == null)) break
            fitted = fitted.copy(first = older(rows, fitted.first), last = fitted.last?.let { newer(rows, it) })
        }
        if (entries.size <= sizes.most) return fitted to entries
        return if (fitted.keepsFirst) {
            entries = entries.take(sizes.most)
            fitted.copy(last = entries.last().place) to entries
        } else {
            entries = entries.takeLast(sizes.most)
            fitted.copy(first = entries.first().place) to entries
        }
    }
}
