package com.yet1other.bit.feature.chat.sendfile

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.value.Value
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.domain.chat.model.MessageKey
import com.yet1other.bit.feature.chat.main.ChatComponent.Counter

/**
 * The file that was just picked, before it is sent (ADR-049 §3): its name and size, a caption, and that it goes as it
 * is. A page over the chat. Nothing of it is in saved state: after the app was closed the file is picked again.
 */
interface SendFileComponent {
    val model: Value<Model>

    fun onCaptionChanged(caption: String)

    /** Only when [Model.canSend]. */
    fun onSendClicked()

    /** Back or the cross: nothing is sent. Neither does anything while [Model.sending]. */
    fun onCloseClicked()

    data class Model(
        val file: File,
        val caption: String,
        /** Null below 80 % of the limit, as in the chat's composer. */
        val counter: Counter?,
        val canSend: Boolean,
        val sending: Boolean,
        /** The last Send stored nothing; everything is still here. */
        val notSent: Boolean,
    )

    sealed interface File {
        /** It is copied; from a cloud that takes a while. */
        data object Reading : File

        data class Ready(val name: String, val bytes: Long) : File

        /** "This file is larger than 1 MB. Choose a smaller one." */
        data object TooLarge : File

        /** "This file cannot be read.": also an empty one. */
        data object Unreadable : File
    }

    sealed interface Output {
        data object Closed : Output

        /** Stored: in the Outbox, or in Saved messages. */
        data object Sent : Output
    }

    fun interface Factory {
        operator fun invoke(
            componentContext: ComponentContext,
            chat: ChatId,
            picked: PickedFile,
            replyTo: MessageKey?,
            onOutput: (Output) -> Unit,
        ): SendFileComponent
    }
}
