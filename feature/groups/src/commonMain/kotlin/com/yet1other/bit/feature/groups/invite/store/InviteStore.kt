package com.yet1other.bit.feature.groups.invite.store

import com.arkivanov.mvikotlin.core.store.Store
import com.yet1other.bit.domain.chat.ChatId
import com.yet1other.bit.domain.group.GroupCandidate
import com.yet1other.bit.domain.peer.PeerId
import kotlinx.serialization.Serializable

internal interface InviteStore : Store<InviteStore.Intent, InviteStore.State, InviteStore.Label> {

    sealed interface Intent {
        data class ChangeName(val text: String) : Intent
        data class ChangeQuery(val query: String) : Intent
        data class Toggle(val id: PeerId) : Intent
        data object Finish : Intent
    }

    data class State(
        val isNew: Boolean,
        val name: String = "",
        val query: String = "",
        /** Null until they are read. */
        val candidates: List<GroupCandidate>? = null,
        val selected: Set<PeerId> = emptySet(),
        /** How many more the group takes. */
        val room: Int = 0,
        /** The group is being made or changed: nothing else happens meanwhile. */
        val working: Boolean = false,
    )

    /** What outlives the process: typed and chosen, not what was searched for. */
    @Serializable
    data class Saved(val name: String, val selected: Set<PeerId>)

    sealed interface Label {
        data class Done(val chat: ChatId) : Label
        data object NotSaved : Label
        data object NotPossible : Label
    }

    sealed interface Action {
        data object Observe : Action
    }

    sealed interface Msg {
        data class NameChanged(val text: String) : Msg
        data class QueryChanged(val query: String) : Msg
        data class CandidatesLoaded(val candidates: List<GroupCandidate>) : Msg
        data class SelectionChanged(val selected: Set<PeerId>) : Msg
        data class RoomChanged(val room: Int) : Msg
        data class Working(val on: Boolean) : Msg
    }
}
