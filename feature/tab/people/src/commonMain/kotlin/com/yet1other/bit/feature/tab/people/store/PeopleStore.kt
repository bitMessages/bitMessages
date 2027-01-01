package com.yet1other.bit.feature.tab.people.store

import com.arkivanov.mvikotlin.core.store.Store
import com.yet1other.bit.domain.call.CallReach
import com.yet1other.bit.domain.call.CallsAround
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.domain.peer.model.Person
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/** Everybody this phone met, and who stands in "In this area now". */
internal interface PeopleStore : Store<Nothing, PeopleStore.State, Nothing> {

    data class State(
        /** Null until they are loaded: nobody is not the same as not known yet. */
        val people: List<Person>? = null,
        /** The chats of the people nearby, and of those who left less than [LeaveDelay] ago; without blocked people. */
        val inArea: Set<ChatId> = emptySet(),
        val calls: CallsAround = CallsAround.Off,
    ) {
        fun callReach(person: Person): CallReach =
            if (person.peer.blocked) CallReach.Off else calls.reach(person.peer.id)
    }

    sealed interface Action {
        data object Observe : Action
    }

    sealed interface Msg {
        data class PeopleLoaded(val people: List<Person>, val inArea: Set<ChatId>) : Msg

        /** Out of reach for [LeaveDelay]. */
        data class Left(val chat: ChatId) : Msg

        data class CallsChanged(val around: CallsAround) : Msg
    }

    companion object {
        /** C6: a link that breaks for a moment does not move the row. */
        val LeaveDelay: Duration = 10.seconds
    }
}
