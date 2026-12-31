package com.yet1other.bit.feature.tab.chats.sheet.newchat.message.store

import com.arkivanov.mvikotlin.core.store.Store
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.domain.peer.model.Person

internal interface NewMessageStore : Store<NewMessageStore.Intent, NewMessageStore.State, Nothing> {

    sealed interface Intent {
        data class ChangeQuery(val query: String) : Intent
    }

    data class State(
        val query: String = "",
        /** Nobody you blocked; null until they are read. */
        val people: List<Person>? = null,
        /**
         * Who was in reach since the sheet opened: somebody who leaves for a moment keeps their row under the finger.
         */
        val met: Set<ChatId> = emptySet(),
    )

    sealed interface Action {
        data object Observe : Action
    }

    sealed interface Msg {
        data class QueryChanged(val query: String) : Msg

        data class PeopleLoaded(val people: List<Person>) : Msg
    }
}
