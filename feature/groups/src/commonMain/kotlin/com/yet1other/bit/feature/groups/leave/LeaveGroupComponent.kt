package com.yet1other.bit.feature.groups.leave

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.value.Value
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.domain.peer.model.PeerName

/**
 * "Leave Camp B?" (ADR-061): what goes from this phone and, when the group is yours, that nobody can add or remove any
 * more. After you were removed it is "Delete chat?". The screen that opens it keeps it in its own dialog slot and
 * closes it on every [Output].
 */
interface LeaveGroupComponent {
    /** The question; its name is null for the moment until the group is read. */
    val model: Value<Model>

    fun onLeaveClicked()

    /** Cancel, the scrim or back. */
    fun onCancelClicked()

    data class Model(
        val name: String?,
        /** You made it. */
        val yours: Boolean = false,
        /** Who can invite you again. Null when nobody can: the creator left. */
        val creator: PeerName? = null,
        /** You are out already: only the chat goes. */
        val removed: Boolean = false,
        /** The phone could not store it: nothing changed, and it can be tapped again. */
        val notSaved: Boolean = false,
    )

    sealed interface Output {
        /** Also when the group is gone by itself. */
        data object Cancelled : Output

        /** The chat is gone from this phone. */
        data object Left : Output
    }

    fun interface Factory {
        operator fun invoke(
            componentContext: ComponentContext,
            group: ChatId,
            onOutput: (Output) -> Unit,
        ): LeaveGroupComponent
    }
}
