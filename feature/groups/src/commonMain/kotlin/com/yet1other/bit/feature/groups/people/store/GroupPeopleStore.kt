package com.yet1other.bit.feature.groups.people.store

import com.arkivanov.mvikotlin.core.store.Store
import com.yet1other.bit.domain.group.model.GroupCandidate
import com.yet1other.bit.domain.peer.model.PeerId
import com.yet1other.bit.domain.peer.model.PeerName

internal interface GroupPeopleStore : Store<GroupPeopleStore.Intent, GroupPeopleStore.State, GroupPeopleStore.Label> {

    sealed interface Intent {
        data class ChangeQuery(val query: String) : Intent

        data class Toggle(val id: PeerId) : Intent

        data object Finish : Intent
    }

    data class State(
        val isNew: Boolean,
        val query: String = "",
        /**
         * Who can be in it or could with a newer version; null until they are read. Nobody you blocked, nobody who is
         * in it.
         */
        val candidates: List<GroupCandidate>? = null,
        /** Who was in reach since this opened: somebody who leaves for a moment keeps their row. */
        val met: Set<PeerId> = emptySet(),
        /** In the order they were chosen. */
        val chosen: Set<PeerId> = emptySet(),
        /** How many more the group takes. */
        val room: Int = 0,
        /** The group is being changed: nothing else happens meanwhile. */
        val working: Boolean = false,
    ) {
        val canFinish: Boolean
            get() = !working && chosen.isNotEmpty()
    }

    sealed interface Label {
        data class ChosenChanged(val people: Set<PeerId>) : Label

        data object Next : Label

        data class Invited(val people: List<PeerName>) : Label

        data object NotSaved : Label

        data object NotPossible : Label
    }

    sealed interface Action {
        data object Observe : Action
    }

    sealed interface Msg {
        data class QueryChanged(val query: String) : Msg

        data class CandidatesLoaded(val candidates: List<GroupCandidate>) : Msg

        data class ChosenChanged(val chosen: Set<PeerId>) : Msg

        data class RoomChanged(val room: Int) : Msg

        data class Working(val on: Boolean) : Msg
    }
}
