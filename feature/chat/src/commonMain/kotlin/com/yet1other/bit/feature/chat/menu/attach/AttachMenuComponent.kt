package com.yet1other.bit.feature.chat.menu.attach

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.value.Value
import kotlinx.serialization.Serializable

/** The menu of the attach button: Photos, and Camera and Paste where there is something to take a photo from. */
interface AttachMenuComponent {
    val model: Value<Model>

    /** The scrim, back or Escape, and after a choice: what was chosen opens in the system, and comes to the chat from there. */
    fun onDismissed()

    @Serializable
    data class Model(
        val camera: Boolean,
        /** A picture is on the clipboard. */
        val paste: Boolean,
    )

    fun interface Factory {
        operator fun invoke(componentContext: ComponentContext, items: Model, onDismissed: () -> Unit): AttachMenuComponent
    }
}
