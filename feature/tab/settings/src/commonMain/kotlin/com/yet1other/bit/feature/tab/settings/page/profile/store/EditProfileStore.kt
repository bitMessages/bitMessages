package com.yet1other.bit.feature.tab.settings.page.profile.store

import com.arkivanov.mvikotlin.core.store.Store
import com.yet1other.bit.domain.identity.MyIdentity
import com.yet1other.bit.domain.identity.Nickname
import com.yet1other.bit.domain.peer.model.Avatar
import com.yet1other.bit.feature.avatar.AvatarSerializer
import com.yet1other.bit.feature.tab.settings.page.profile.EditProfileComponent.NotSaved
import kotlinx.serialization.Serializable

internal interface EditProfileStore : Store<EditProfileStore.Intent, EditProfileStore.State, EditProfileStore.Label> {

    sealed interface Intent {
        /** Cut at the byte limit, at the last whole character. */
        data class ChangeName(val text: String) : Intent

        data class ChangeAvatar(val avatar: Avatar) : Intent

        data object Save : Intent
    }

    sealed interface Action {
        data object Observe : Action
    }

    data class State(
        /** What is stored; null until it is read. */
        val identity: MyIdentity? = null,
        /** Null: not touched. */
        val name: String? = null,
        /** Null: not touched. */
        val avatar: Avatar? = null,
        val saving: Boolean = false,
        val notSaved: NotSaved? = null,
    ) {
        val shownName: String
            get() = name ?: identity?.nickname.orEmpty()

        val shownAvatar: Avatar?
            get() = avatar ?: identity?.avatar

        /** A space at an end is no change: it is not stored. */
        val nameChanged: Boolean
            get() = identity != null && (Nickname.normalize(shownName) ?: shownName) != identity.nickname

        val avatarChanged: Boolean
            get() = identity != null && shownAvatar != identity.avatar

        val changed: Boolean
            get() = nameChanged || avatarChanged
    }

    sealed interface Msg {
        data class IdentityLoaded(val identity: MyIdentity?) : Msg

        data class NameChanged(val name: String) : Msg

        data class AvatarChanged(val avatar: Avatar) : Msg

        data object Saving : Msg

        data class NotStored(val what: NotSaved) : Msg
    }

    sealed interface Label {
        /** All of it is stored. */
        data object Saved : Label
    }

    /** The changes, for a process that dies meanwhile. */
    @Serializable data class Draft(val name: String?, @Serializable(with = AvatarSerializer::class) val avatar: Avatar?)
}
