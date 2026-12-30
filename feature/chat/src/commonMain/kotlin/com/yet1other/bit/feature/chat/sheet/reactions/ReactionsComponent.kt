package com.yet1other.bit.feature.chat.sheet.reactions

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.value.Value
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.domain.chat.model.MessageKey
import com.yet1other.bit.domain.peer.model.Avatar
import com.yet1other.bit.domain.peer.model.PeerName
import com.yet1other.bit.feature.chat.main.ChatComponent

/**
 * Who reacted (Reactions-more "+2 opens who reacted", Chat.dc.html "reaction-sheet"): "7 reactions", the quoted
 * message, then one row per person with their emoji as chips. Your chips are selected; a tap removes one. The
 * add_reaction button opens the emoji picker.
 */
interface ReactionsComponent {
    val model: Value<Model>

    /** One of your chips: removes that reaction. */
    fun onRemoveClicked(emoji: String)

    fun onAddClicked()

    fun onDismissed()

    data class Model(
        /** "7 reactions". */
        val count: Int,
        /** The quoted message: its text, or "Photo" for an album. */
        val body: ChatComponent.Body,
        /** You first, then the peer. */
        val rows: List<Row>,
    )

    data class Row(
        /** "You" with your identity colour. */
        val mine: Boolean,
        /** The peer's name; null for your row. */
        val name: PeerName?,
        val initial: String,
        val colorIndex: Int?,
        /** Null when it is not known: [initial] on [colorIndex]. */
        val avatar: Avatar?,
        /** In the order they were added. */
        val emoji: List<String>,
    )

    sealed interface Output {
        data object Dismissed : Output

        data class Removed(val emoji: String) : Output

        /** Opens the emoji picker. */
        data object AddReaction : Output
    }

    fun interface Factory {
        operator fun invoke(
            componentContext: ComponentContext,
            chat: ChatId,
            key: MessageKey,
            onOutput: (Output) -> Unit,
        ): ReactionsComponent
    }
}
