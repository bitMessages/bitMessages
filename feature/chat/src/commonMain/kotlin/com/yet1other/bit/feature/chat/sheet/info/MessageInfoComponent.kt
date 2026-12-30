package com.yet1other.bit.feature.chat.sheet.info

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.value.Value
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.domain.chat.model.MessageKey
import com.yet1other.bit.domain.peer.model.Avatar
import com.yet1other.bit.domain.peer.model.PeerId
import com.yet1other.bit.domain.peer.model.PeerName
import com.yet1other.bit.feature.chat.MessageStatus
import com.yet1other.bit.feature.chat.Moment
import com.yet1other.bit.feature.chat.main.ChatComponent

/**
 * Message info sheet (Chat.dc.html "msg-info"): "Message info", the quoted text, then the rows Sent, Delivered, Read,
 * Transport and Path, each with its time or value.
 *
 * In the code: the text, the side, the status, [Model.at] (when it was written, or when it arrived), the steps of an
 * own message from its stored times ([Model.steps]: Sent at the time it was written, Delivered and Read when they
 * reached this phone) and the Path of the peer's message from the hop count it came with ([Model.path]). Filled only by
 * [PreviewMessageInfoComponent]: [Model.transport] (the bearer is not stored) and "Waited in Outbox" (M4).
 */
interface MessageInfoComponent {
    val model: Value<Model>

    /** The scrim, a swipe down or back. */
    fun onDismissed()

    data class Model(
        /** Null while loading, or once the message is gone. */
        val body: ChatComponent.Body?,
        val mine: Boolean,
        /** Own messages: how far it got. Null for the peer's. */
        val status: MessageStatus?,
        /** When it was written (own) or arrived (the peer's): "Today", "14:03". */
        val at: Moment?,
        /**
         * The design's rows with their times, in order (check Sent, done_all Delivered, visibility Read). Empty for the
         * peer's message, an own message still Queued or Sending, and while loading: the UI shows one row for [status]
         * (or "Received") at [at].
         */
        val steps: List<Step>,
        /** Transport row: bluetooth "Bluetooth mesh", wifi_tethering "Fast transfer". Null: no row. */
        val transport: ChatComponent.Transport?,
        /**
         * Path row (route), the peer's message only: the hop count it came with. The relays set it and nothing checks
         * it, so it is shown and never used to decide. Null: no row (own messages keep no count).
         */
        val path: Path?,
        /**
         * "Edited" row: when its text was last changed. Null: no row (never edited, or the time is not stored, as in
         * Saved messages).
         */
        val editedAt: Moment? = null,
        /** "The other person has not received the change yet". */
        val editWaiting: Boolean = false,
        /** Your message in a group: who has it, those who do not first. Empty in every other chat. */
        val receipts: List<Receipt> = emptyList(),
    )

    data class Receipt(
        val id: PeerId,
        val name: PeerName,
        val avatar: Avatar,
        val verified: Boolean,
        val delivered: Boolean,
    )

    data class Step(val kind: StepKind, val at: Moment)

    enum class StepKind {
        Sent,
        Delivered,
        Read,
    }

    sealed interface Path {
        /** "Direct". */
        data object Direct : Path

        /** "Via 2 hops". */
        data class ViaHops(val hops: Int) : Path
    }

    fun interface Factory {
        operator fun invoke(
            componentContext: ComponentContext,
            chat: ChatId,
            key: MessageKey,
            onDismissed: () -> Unit,
        ): MessageInfoComponent
    }
}
