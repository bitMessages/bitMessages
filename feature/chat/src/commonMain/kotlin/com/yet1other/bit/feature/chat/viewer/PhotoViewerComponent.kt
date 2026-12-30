package com.yet1other.bit.feature.chat.viewer

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.router.slot.ChildSlot
import com.arkivanov.decompose.value.Value
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.domain.chat.model.ChatMessage
import com.yet1other.bit.domain.chat.model.MessageKey
import com.yet1other.bit.domain.peer.model.PeerName
import com.yet1other.bit.feature.chat.Moment
import com.yet1other.bit.feature.chat.sheet.forward.ForwardComponent
import kotlinx.coroutines.flow.Flow

/**
 * C12 for photos (Media.dc.html, ADR-049): one photo at a time, always dark, swiped through the photos around it in the
 * chat. Only photos that are all here, and no covered one. Save, share and forward are for the photo on the screen.
 */
interface PhotoViewerComponent {
    val model: Value<Model>

    /** Forward, over the photo. Back closes it first. */
    val sheetSlot: Value<ChildSlot<*, ForwardComponent>>

    /** Each once, as it happens; nothing is kept for a later collector. */
    val events: Flow<Event>

    /** The swipe came to rest on [key]. */
    fun onPhotoShown(key: MessageKey)

    /** The JPEG of the photo [key], checked; null when it cannot be read. */
    suspend fun photo(key: MessageKey): ByteArray?

    fun onSaveClicked()

    /** [Event.Share] follows. */
    fun onShareClicked()

    /**
     * The system is done with the file of [Event.Share]. Not every system says so, and a file nobody speaks of goes in
     * 10 minutes.
     */
    fun onShareEnded(path: String)

    fun onForwardClicked()

    fun onCloseClicked()

    data class Model(
        /** In the chat's order, never empty. */
        val photos: List<Photo>,
        val current: MessageKey,
        val canForward: Boolean,
        /** Save or Share is under way: their buttons wait. */
        val busy: Boolean = false,
    )

    data class Photo(
        val key: MessageKey,
        val width: Int,
        val height: Int,
        val blurhash: String,
        /** Null: yours. */
        val sender: PeerName?,
        val sentAt: Moment,
        val caption: String,
    )

    sealed interface Event {
        /** The UI opens the system's share sheet with the file at [path] and nothing else. */
        data class Share(val path: String) : Event {
            override fun toString(): String = "Share"
        }

        data object ShareFailed : Event

        data object Saved : Event

        /** The user has to let the app add photos, in the system's settings. */
        data object SaveNotAllowed : Event

        data object SaveFailed : Event

        data class Forwarded(val chats: Int, val toSavedOnly: Boolean) : Event

        data class ForwardFailed(val toSavedOnly: Boolean) : Event
    }

    fun interface Factory {
        /**
         * Opens on [first]. [known]: the photos the chat shows now, [first] among them. [uncovered]: those the user
         * tapped to see.
         */
        operator fun invoke(
            componentContext: ComponentContext,
            chat: ChatId,
            first: MessageKey,
            known: List<ChatMessage>,
            uncovered: Set<MessageKey>,
            peer: PeerName,
            canForward: Boolean,
            onClosed: () -> Unit,
        ): PhotoViewerComponent
    }
}
