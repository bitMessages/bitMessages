package com.yet1other.bit.feature.block

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.value.Value
import com.yet1other.bit.domain.peer.model.PeerId
import com.yet1other.bit.domain.peer.model.PeerName

/**
 * "Block Sam?" (ADR-060; Profile.dc.html "block-confirm"): what a block does and what it does not, Cancel and Block. It
 * takes a person and not a chat: somebody who writes in the Live area may have none. The screen that opens it keeps it
 * in its own dialog slot, closes it on every [Output] and tells the user about [Output.NotSaved].
 */
interface BlockPeerComponent {
    val model: Value<Model>

    fun onBlockClicked()

    /** Cancel, the scrim or back. */
    fun onCancelClicked()

    data class Model(
        val name: PeerName,
        /** You are in a group with them, where they still see what you write. */
        val sharesGroup: Boolean = false,
        /** False for the moment until [sharesGroup] is known: nobody says yes before the question is whole. */
        val canBlock: Boolean = true,
    )

    sealed interface Output {
        data object Blocked : Output

        /** The phone could not store it: they are not blocked. */
        data object NotSaved : Output

        data object Cancelled : Output
    }

    fun interface Factory {
        /** [nickname]: as the screen names them; null: by the code. */
        operator fun invoke(
            componentContext: ComponentContext,
            peer: PeerId,
            nickname: String?,
            onOutput: (Output) -> Unit,
        ): BlockPeerComponent
    }
}
