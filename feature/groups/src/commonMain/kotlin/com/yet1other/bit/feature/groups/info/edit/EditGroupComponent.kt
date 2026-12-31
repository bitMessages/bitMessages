package com.yet1other.bit.feature.groups.info.edit

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.router.stack.ChildStack
import com.arkivanov.decompose.value.Value
import com.arkivanov.essenty.backhandler.BackHandlerOwner
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.domain.peer.model.Avatar
import com.yet1other.bit.feature.avatar.AvatarPickerComponent
import com.yet1other.bit.feature.avatar.AvatarSerializer
import kotlinx.serialization.Serializable

/**
 * "Edit group" (ADR-061): its name and, one step further, its avatar; only its creator can. The avatar on the group's
 * page opens the picker at once ([Start.avatarOnly]), and Save there is the end. The page keeps it in its own sheet
 * slot and closes it on every [Output].
 */
interface EditGroupComponent : BackHandlerOwner {
    val stack: Value<ChildStack<*, Step>>

    /** Of the form. */
    val model: Value<Model>

    /** What does not fit any more is not taken. */
    fun onNameChanged(text: String)

    fun onAvatarClicked()

    fun onSaveClicked()

    /** From the picker to the form; elsewhere it closes. */
    fun onBackClicked()

    /** The scrim, a drag down, Close. */
    fun onCloseClicked()

    /** [notSaved]: the phone could not store it, and Save can be tapped again. */
    data class Model(val name: String, val avatar: Avatar, val hint: Hint = Hint.Usual, val notSaved: Boolean = false)

    enum class Hint {
        Usual,

        /** Save was tapped without a name. */
        Missing,

        /** No letter more fits. */
        Longest,
    }

    sealed interface Step {
        data object Form : Step

        class Avatar(val component: AvatarPickerComponent) : Step
    }

    /** The group as it is. [default]: what "Use default" goes back to. */
    @Serializable
    data class Start(
        val name: String,
        @Serializable(with = AvatarSerializer::class) val avatar: Avatar,
        @Serializable(with = AvatarSerializer::class) val default: Avatar,
        val avatarOnly: Boolean = false,
    )

    sealed interface Output {
        /** Nothing was changed. */
        data object Closed : Output

        data object Changed : Output

        /** Only the avatar is another one. */
        data object AvatarChanged : Output

        /** It was closed while it was being stored, and could not be. */
        data object NotSaved : Output

        /** The group is not yours any more. */
        data object NotPossible : Output
    }

    fun interface Factory {
        operator fun invoke(
            componentContext: ComponentContext,
            group: ChatId,
            start: Start,
            onOutput: (Output) -> Unit,
        ): EditGroupComponent
    }
}
