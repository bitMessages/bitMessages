package com.yet1other.bit.feature.groups.name.store

import com.arkivanov.mvikotlin.core.store.Store
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.domain.peer.model.Avatar
import com.yet1other.bit.domain.peer.model.Peer
import com.yet1other.bit.feature.groups.name.GroupNameComponent.Hint

internal interface GroupNameStore : Store<GroupNameStore.Intent, GroupNameStore.State, GroupNameStore.Label> {

    sealed interface Intent {
        data class ChangeName(val text: String) : Intent

        data class ChangeAvatar(val avatar: Avatar) : Intent

        data object Create : Intent
    }

    data class State(
        val name: String,
        val avatar: Avatar,
        val hint: Hint = Hint.Usual,
        /** Those of the chosen who can be in it; null until they are read. */
        val people: List<Peer>? = null,
        /** The group is being made: nothing else happens meanwhile. */
        val working: Boolean = false,
    )

    sealed interface Label {
        data class NameChanged(val name: String) : Label

        data class Created(val chat: ChatId) : Label

        data object NotSaved : Label

        data object NotPossible : Label
    }

    sealed interface Action {
        data object Observe : Action
    }

    sealed interface Msg {
        data class NameChanged(val name: String, val hint: Hint) : Msg

        data object NameMissing : Msg

        data class AvatarChanged(val avatar: Avatar) : Msg

        data class PeopleLoaded(val people: List<Peer>) : Msg

        data class Working(val on: Boolean) : Msg
    }
}
