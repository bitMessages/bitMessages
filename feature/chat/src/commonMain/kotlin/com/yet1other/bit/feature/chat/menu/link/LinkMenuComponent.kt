package com.yet1other.bit.feature.chat.menu.link

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.value.Value

/** The menu of a link in a message, from a long press on it: Open and Copy. Nothing of the link is loaded. */
interface LinkMenuComponent {
    val model: Value<Model>

    /** The UI has opened [Model.url]. */
    fun onOpenClicked()

    /** The UI has put [Model.text] on the clipboard. */
    fun onCopyClicked()

    /** The scrim, back or Escape. */
    fun onDismissed()

    data class Model(
        /** As written in the message: "example.com", "+995 555 12 34 56". */
        val text: String,
        /** What Open opens: https, http, mailto or tel. */
        val url: String,
    )

    sealed interface Output {
        /** Also after Open. */
        data object Dismissed : Output

        data object Copied : Output
    }

    fun interface Factory {
        operator fun invoke(
            componentContext: ComponentContext,
            link: Model,
            onOutput: (Output) -> Unit,
        ): LinkMenuComponent
    }
}
