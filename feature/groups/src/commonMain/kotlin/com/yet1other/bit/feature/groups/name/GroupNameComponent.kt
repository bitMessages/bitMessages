package com.yet1other.bit.feature.groups.name

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.value.Value
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.domain.peer.model.Avatar
import com.yet1other.bit.domain.peer.model.PeerId
import com.yet1other.bit.domain.peer.model.PeerName
import kotlinx.coroutines.flow.Flow

/**
 * The last step of New group (ADR-061, NewChat7 board): its name and avatar, and who gets an invitation. The avatar is
 * chosen in the picker, which the owner of the steps opens and then answers with [onAvatarChosen].
 */
interface GroupNameComponent {
    val model: Value<Model>

    /** Shown once each; dropped when nobody collects them. */
    val notices: Flow<Notice>

    /** What does not fit the name any more is not taken. */
    fun onNameChanged(text: String)

    fun onAvatarClicked()

    fun onAvatarChosen(avatar: Avatar)

    /** Without a name it says so and makes nothing. */
    fun onCreateClicked()

    /** The arrow, and the row with the people. Not while the group is being made: from there it could be made again. */
    fun onBackClicked()

    /**
     * The sheet goes. While the group is being made it waits for that, and then [Output.Created] or [Output.NotMade]
     * ends it.
     */
    fun onCloseClicked()

    data class Model(
        val name: String,
        val avatar: Avatar,
        val hint: Hint,
        /** In the order they were chosen. Empty until they are read. */
        val people: List<Person>,
        /** False while the group is being made. */
        val canCreate: Boolean,
    )

    data class Person(val name: PeerName, val avatar: Avatar)

    enum class Hint {
        Usual,

        /** "Write a name first": Create was pressed without one. */
        Missing,

        /** The last letters typed did not fit any more. */
        Longest,
    }

    enum class Notice {
        /** The phone could not store it; the step stays as it is. */
        NotSaved,

        /** Somebody chosen cannot be in a group any more. */
        NotPossible,
    }

    sealed interface Output {
        data object Back : Output

        data object Closed : Output

        data class NameChanged(val name: String) : Output

        data object ChooseAvatar : Output

        data class Created(val chat: ChatId) : Output

        /** Closed meanwhile, so the step itself cannot say it. */
        data object NotMade : Output
    }

    fun interface Factory {
        operator fun invoke(
            componentContext: ComponentContext,
            people: Set<PeerId>,
            name: String,
            avatar: Avatar,
            onOutput: (Output) -> Unit,
        ): GroupNameComponent
    }
}
