package com.yet1other.bit.feature.chat.dialog.delete

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.value.Value
import com.yet1other.bit.domain.peer.model.PeerName

/**
 * Delete (Chat.dc.html "delete-confirm"): "Delete this message on this phone?" / "Delete 2 messages on this phone?",
 * "It stays on Sam's phone. You cannot undo this." / "They stay …", Cancel and Delete (error).
 *
 * Delete for everyone (ADR draft 2026-12-11): when every selected message is yours, an "Also delete for Sam" option.
 * Ticked, the title reads "Delete this message for everyone?" and the text says it also goes from Sam's phone once that
 * phone is in range.
 */
interface DeleteMessagesComponent {
    val model: Value<Model>

    fun onForEveryoneToggled()

    fun onDeleteClicked()

    /** Cancel, the scrim or back. */
    fun onCancelClicked()

    data class Model(
        val count: Int,
        /** Whose phone keeps the messages, or also loses them; null when it is not one person. */
        val peer: PeerName?,
        /** The phones of the others in a group keep them. */
        val inGroup: Boolean = false,
        /** Every message is yours: the option shows. */
        val forEveryoneOffered: Boolean = false,
        val forEveryone: Boolean = false,
    )

    sealed interface Output {
        data class Deleted(val forEveryone: Boolean) : Output

        data object Cancelled : Output
    }

    fun interface Factory {
        operator fun invoke(
            componentContext: ComponentContext,
            count: Int,
            peer: PeerName?,
            inGroup: Boolean,
            forEveryoneOffered: Boolean,
            onOutput: (Output) -> Unit,
        ): DeleteMessagesComponent
    }
}
