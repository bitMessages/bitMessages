package com.yet1other.bit.feature.tab.main.search.store

import com.arkivanov.mvikotlin.core.store.Store
import com.yet1other.bit.domain.chat.model.ChatSummary
import com.yet1other.bit.domain.saved.SavedSummary
import kotlinx.serialization.Serializable

internal interface SearchStore : Store<SearchStore.Intent, SearchStore.State, Nothing> {

    sealed interface Intent {
        /**
         * The closed field, or the button in the rail's top row: the field opens and the list switches to its search
         * state.
         */
        data object Open : Intent

        /** Close: back to the list, the query dropped. */
        data object Close : Intent

        data class ChangeQuery(val query: String) : Intent

        /** Keeps the current query in Recent (the search key, or opening a result). */
        data object SaveQuery : Intent

        data class RemoveRecent(val query: String) : Intent

        data object ClearRecents : Intent
    }

    data class State(
        val active: Boolean = false,
        val query: String = "",
        /** What the results are for: [query] 150 ms after the last key; blank while nothing is typed. */
        val searched: String = "",
        val chats: List<ChatSummary> = emptyList(),
        /** The Saved messages row (Chats only; null on People and until it loads). */
        val savedMessages: SavedSummary? = null,
        val recents: List<String> = emptyList(),
    )

    /**
     * What survives process death: open or not, and nothing else. The query is never saved: iOS writes restore state to
     * disk unencrypted, outside what an emergency wipe clears, so search comes back open and empty.
     */
    @Serializable data class Saved(val active: Boolean)

    sealed interface Action {
        data object ObserveChats : Action

        data object ObserveRecents : Action

        data object ObserveSavedMessages : Action
    }

    sealed interface Msg {
        data class ActiveChanged(val active: Boolean) : Msg

        data class QueryChanged(val query: String) : Msg

        data class Searched(val query: String) : Msg

        data class ChatsLoaded(val chats: List<ChatSummary>) : Msg

        data class RecentsLoaded(val recents: List<String>) : Msg

        data class SavedMessagesLoaded(val saved: SavedSummary) : Msg
    }

    companion object {
        /** N3: results update 150 ms after the last key. */
        const val DEBOUNCE_MILLIS = 150L
    }
}
