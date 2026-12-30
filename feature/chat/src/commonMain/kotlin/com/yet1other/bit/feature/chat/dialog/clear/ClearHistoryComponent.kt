package com.yet1other.bit.feature.chat.dialog.clear

import com.arkivanov.decompose.ComponentContext
import com.yet1other.bit.domain.peer.model.PeerName

/**
 * Clear history on this phone, from the chat menu: "Clear history on this phone?", "Messages stay on Sam's phone. Yours
 * that have not gone yet are not sent. You cannot undo this.", Cancel and Clear (error). The chat clears on
 * [Output.Cleared].
 */
interface ClearHistoryComponent {
    /** Whose phone keeps the messages. */
    val peer: PeerName

    fun onClearClicked()

    /** Cancel, the scrim or back. */
    fun onCancelClicked()

    sealed interface Output {
        data object Cleared : Output

        data object Cancelled : Output
    }

    fun interface Factory {
        operator fun invoke(
            componentContext: ComponentContext,
            peer: PeerName,
            onOutput: (Output) -> Unit,
        ): ClearHistoryComponent
    }
}
