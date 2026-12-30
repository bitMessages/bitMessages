package com.yet1other.bit.domain.chat

import com.yet1other.bit.domain.chat.model.GoTo
import com.yet1other.bit.domain.chat.model.HistoryPlace
import com.yet1other.bit.domain.chat.model.HistoryWindow
import kotlinx.coroutines.flow.Flow

interface ChatHistory {
    /**
     * The window; emits again after every change in it, after a move, and when [HistoryWindow.unreadNow] changes. A
     * change in the window (a tick, a reaction, a part of a voice note) never moves it. While it reaches the end of the
     * chat it grows with new messages, and drops the oldest ones past the limit. Collected once.
     */
    val window: Flow<HistoryWindow>

    /** Opens the window around [place]. Before [window] is collected it sets where that opens. */
    suspend fun goTo(place: HistoryPlace): GoTo

    /**
     * The user came near the first, or the last, entry of the window. Nothing at the end of the chat. Cheap to repeat.
     * A full window drops entries at the other end; after [loadOlder] it keeps its first ones, also when new messages
     * come.
     */
    fun loadOlder()

    fun loadNewer()
}
