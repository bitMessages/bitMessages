package com.yet1other.bit.feature.tab.settings.page.notifications.muted.store

import com.arkivanov.mvikotlin.core.store.Store
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.domain.chat.model.ChatSummary

internal interface MutedChatsStore : Store<MutedChatsStore.Intent, MutedChatsStore.State, MutedChatsStore.Label> {

    sealed interface Intent {
        data class Unmute(val chat: ChatId) : Intent
    }

    /** Null until they are loaded. */
    data class State(val muted: List<ChatSummary>? = null)

    sealed interface Label {
        data class Unmuted(val chat: ChatSummary) : Label

        data object NotSaved : Label
    }

    sealed interface Action {
        data object Observe : Action
    }

    sealed interface Msg {
        data class Loaded(val muted: List<ChatSummary>) : Msg
    }
}
