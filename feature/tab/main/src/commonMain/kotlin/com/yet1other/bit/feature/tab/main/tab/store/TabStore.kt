package com.yet1other.bit.feature.tab.main.tab.store

import com.arkivanov.mvikotlin.core.store.Store

/** What the navigation bar shows besides the tabs. */
internal interface TabStore : Store<Nothing, TabStore.State, Nothing> {

    data class State(val outboxFailed: Int = 0)

    sealed interface Action {
        data object ObserveOutbox : Action
    }

    sealed interface Msg {
        data class FailedCounted(val failed: Int) : Msg
    }
}
