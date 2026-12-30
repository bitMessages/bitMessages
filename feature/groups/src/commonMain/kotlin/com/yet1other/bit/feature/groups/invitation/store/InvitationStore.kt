package com.yet1other.bit.feature.groups.invitation.store

import com.arkivanov.mvikotlin.core.store.Store
import com.yet1other.bit.domain.group.model.Group

internal interface InvitationStore : Store<InvitationStore.Intent, InvitationStore.State, InvitationStore.Label> {

    sealed interface Intent {
        data object Join : Intent

        data object Decline : Intent
    }

    data class State(
        /** As it was last read; kept when the invitation is [gone] or answered. */
        val group: Group? = null,
        val answering: Boolean = false,
        val gone: Boolean = false,
    )

    sealed interface Label {
        data object Joined : Label

        data object Declined : Label

        data object NotSaved : Label
    }

    sealed interface Action {
        data object Observe : Action
    }

    sealed interface Msg {
        data class Loaded(val group: Group) : Msg

        data class Answering(val on: Boolean) : Msg

        data object TakenBack : Msg
    }
}
