package com.yet1other.bit.feature.chat.photos

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.value.Value
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.domain.chat.model.MessageKey
import com.yet1other.bit.feature.chat.main.ChatComponent.Counter

/**
 * The photos that were just picked, before they are sent: each as the other phone will get it, with a caption for all
 * of them. A page over the chat. Nothing of it is in saved state: after the app was closed the photos are picked again.
 */
interface PhotosComponent {
    val model: Value<Model>

    /** Takes a photo out; the page closes with the last one. */
    fun onRemoveClicked(key: String)

    fun onCaptionChanged(caption: String)

    /** Only when [Model.canSend]. */
    fun onSendClicked()

    /** Back or the arrow: nothing is sent. Neither does anything while [Model.sending]. */
    fun onCloseClicked()

    /** The JPEG of the photo [key] as it is sent; null unless it is [PhotoStatus.Ready]. */
    fun photo(key: String): ByteArray?

    data class Model(
        val photos: List<Photo>,
        val caption: String,
        /** Null below 80 % of the limit, as in the chat's composer. */
        val counter: Counter?,
        /** Every photo is prepared, one at least can be sent, and the caption is not too long. */
        val canSend: Boolean,
        val sending: Boolean,
        /** The last Send stored nothing; everything is still here. */
        val notSent: Boolean,
        /** More were picked than an album takes, and the rest was left out. */
        val leftOut: Boolean,
    )

    data class Photo(
        val key: String,
        val status: PhotoStatus,
        /** Of the picture; 0 until it is [PhotoStatus.Ready]. */
        val width: Int = 0,
        val height: Int = 0,
    )

    enum class PhotoStatus {
        Preparing,
        Ready,

        /** This phone cannot read it or make it small enough. Send leaves it out. */
        Unreadable,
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
            picked: List<PickedPhoto>,
            replyTo: MessageKey?,
            onOutput: (Output) -> Unit,
        ): PhotosComponent
    }
}
