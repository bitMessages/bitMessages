package com.yet1other.bit.feature.groups.info.store

import com.arkivanov.mvikotlin.core.store.Store
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.domain.group.model.Group
import com.yet1other.bit.domain.peer.model.PeerId

internal interface GroupInfoStore : Store<GroupInfoStore.Intent, GroupInfoStore.State, GroupInfoStore.Label> {

    sealed interface Intent {
        data object ToggleMute : Intent

        /**
         * Asks for the private chat with [peer]: [Label.OpenProfile] for their [profile], else [Label.OpenChat]; or
         * [Label.NoPrivateChat].
         */
        data class OpenPrivate(val peer: PeerId, val profile: Boolean) : Intent

        data class Unblock(val peer: PeerId) : Intent

        data class CancelInvitation(val peer: PeerId) : Intent
    }

    data class State(val group: Group? = null, val muted: Boolean = false)

    sealed interface Label {
        /** You are not in the group any more. */
        data object Ended : Label

        data object NotSaved : Label

        data object NotPossible : Label

        data object InvitationCancelled : Label

        data object NoPrivateChat : Label

        data class OpenProfile(val chat: ChatId) : Label

        data class OpenChat(val chat: ChatId) : Label
    }

    sealed interface Action {
        data object Observe : Action
    }

    sealed interface Msg {
        data class GroupLoaded(val group: Group) : Msg

        data class MutedLoaded(val muted: Boolean) : Msg
    }
}
