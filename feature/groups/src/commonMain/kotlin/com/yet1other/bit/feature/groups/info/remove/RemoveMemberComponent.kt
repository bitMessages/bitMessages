package com.yet1other.bit.feature.groups.info.remove

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.value.Value
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.domain.peer.model.PeerId
import com.yet1other.bit.domain.peer.model.PeerName

/** "Remove Sam?" (ADR-061): only the creator of the group can. The page closes it on every [Output]. */
interface RemoveMemberComponent {
    val model: Value<Model>

    fun onRemoveClicked()

    fun onCancelClicked()

    /** [notSaved]: the phone could not store it, and it can be tapped again. */
    data class Model(val name: PeerName, val notSaved: Boolean = false)

    sealed interface Output {
        data object Cancelled : Output

        /** They are out of the group. */
        data object Removed : Output

        /** The group is not yours any more. */
        data object NotPossible : Output
    }

    fun interface Factory {
        operator fun invoke(
            componentContext: ComponentContext,
            group: ChatId,
            member: PeerId,
            nickname: String?,
            onOutput: (Output) -> Unit,
        ): RemoveMemberComponent
    }
}
