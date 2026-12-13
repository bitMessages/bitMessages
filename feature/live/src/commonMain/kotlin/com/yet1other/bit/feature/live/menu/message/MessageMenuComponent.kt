package com.yet1other.bit.feature.live.menu.message

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.value.Value
import com.yet1other.bit.domain.chat.MessageKey
import com.yet1other.bit.domain.live.PeerKey

/**
 * B1 message actions in the Live area ("Live area: Reply, Copy, Message privately, Block", Msgact-states): the
 * bubble lifts, the rest dims, the menu opens. No emoji row (reactions are for private chats only) and no Delete.
 * Your own message has Reply and Copy only. Copy: the UI puts [Model.text] on the clipboard itself, then calls
 * [onActionClicked].
 *
 * The Default offers [Model.actions] as the parent gives them (M3 phase 1: Reply and Copy; Message privately needs
 * a way from a peer to its private chat, Block needs `PeerRepository.block`, M5). No store.
 */
interface MessageMenuComponent {
    val model: Value<Model>

    fun onActionClicked(action: Action)

    /** Scrim tap or back. */
    fun onDismissed()

    /** The lifted bubble ("Alex #B71C", text, time) and the menu. [peer] / [from] null = your message. */
    data class Model(
        val message: MessageKey,
        val peer: PeerKey?,
        val from: String?,
        val fingerprintSuffix: String?,
        val text: String,
        val time: String,
        val actions: List<Action>,
    )

    /** Icons: reply, content_copy, lock, block. */
    enum class Action { Reply, Copy, MessagePrivately, Block }

    sealed interface Output {
        data class Picked(val message: MessageKey, val peer: PeerKey?, val action: Action) : Output

        data object Dismissed : Output
    }

    fun interface Factory {
        operator fun invoke(
            componentContext: ComponentContext,
            /** A snapshot of the pressed message and the actions the parent can handle now. */
            model: Model,
            onOutput: (Output) -> Unit,
        ): MessageMenuComponent
    }
}
