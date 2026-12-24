package com.yet1other.bit.feature.tab.settings.page.chats.store

import com.arkivanov.mvikotlin.core.store.Store
import com.yet1other.bit.domain.settings.LiveHistory

internal interface ChatsAndMediaStore : Store<ChatsAndMediaStore.Intent, ChatsAndMediaStore.State, ChatsAndMediaStore.Label> {

    sealed interface Intent {
        data class SelectLiveHistory(val history: LiveHistory) : Intent
    }

    data class State(
        val liveHistory: LiveHistory = LiveHistory.ClearOnLeave,
    )

    sealed interface Label {
        /** The phone could not store the change; the state still shows what is stored. */
        data object NotSaved : Label
    }

    sealed interface Action {
        data object Observe : Action
    }

    sealed interface Msg {
        data class LiveHistoryLoaded(val history: LiveHistory) : Msg
    }
}
