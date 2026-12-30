package com.yet1other.bit.feature.chat.sheet.text

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.value.Value
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.domain.chat.model.MessageKey

/**
 * One message's text on a sheet, to select a part of it. The system's own selection menu copies it. It dismisses itself
 * when the message is deleted, and stays while the chat only shows another part of its history.
 */
interface SelectTextComponent {
    val model: Value<Model>

    /** The scrim, a swipe down or back. */
    fun onDismissed()

    data class Model(val text: String)

    fun interface Factory {
        operator fun invoke(
            componentContext: ComponentContext,
            chat: ChatId,
            key: MessageKey,
            text: String,
            onDismissed: () -> Unit,
        ): SelectTextComponent
    }
}
