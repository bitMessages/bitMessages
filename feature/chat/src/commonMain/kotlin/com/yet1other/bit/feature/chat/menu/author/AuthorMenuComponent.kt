package com.yet1other.bit.feature.chat.menu.author

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.value.Value
import com.yet1other.bit.domain.peer.model.PeerName

/**
 * The menu of somebody who writes in a chat of many (C5 "Tap nickname: message privately"), at the name above their
 * message, "View profile" and "Block Alex" (ADR-060).
 */
interface AuthorMenuComponent {
    val model: Value<Model>

    fun onViewProfileClicked()

    fun onMessagePrivatelyClicked()

    fun onBlockClicked()

    /** The scrim, back or Escape. */
    fun onDismissed()

    data class Model(val name: PeerName)

    sealed interface Output {
        data object Dismissed : Output

        data object ViewProfile : Output

        data object MessagePrivately : Output

        data object Block : Output
    }

    fun interface Factory {
        operator fun invoke(
            componentContext: ComponentContext,
            name: PeerName,
            onOutput: (Output) -> Unit,
        ): AuthorMenuComponent
    }
}
