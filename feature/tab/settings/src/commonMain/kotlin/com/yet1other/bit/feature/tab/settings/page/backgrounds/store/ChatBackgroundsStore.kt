package com.yet1other.bit.feature.tab.settings.page.backgrounds.store

import com.arkivanov.mvikotlin.core.store.Store
import com.yet1other.bit.domain.settings.model.Appearance
import com.yet1other.bit.domain.settings.model.ChatBackground

internal interface ChatBackgroundsStore :
    Store<ChatBackgroundsStore.Intent, ChatBackgroundsStore.State, ChatBackgroundsStore.Label> {

    sealed interface Intent {
        data class Set(val background: ChatBackground) : Intent
    }

    data class State(
        val current: ChatBackground = Appearance().chatBackground,
    )

    sealed interface Label {
        /** The background is stored and in use. */
        data object Stored : Label

        /** The phone could not store the change; the state still shows what is stored. */
        data object NotSaved : Label
    }

    sealed interface Action {
        data object Observe : Action
    }

    sealed interface Msg {
        data class Loaded(val background: ChatBackground) : Msg
    }
}
