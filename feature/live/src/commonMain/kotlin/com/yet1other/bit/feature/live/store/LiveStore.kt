package com.yet1other.bit.feature.live.store

import com.arkivanov.mvikotlin.core.store.Store
import com.yet1other.bit.domain.chat.MessageKey
import com.yet1other.bit.domain.live.LiveEntry
import com.yet1other.bit.domain.live.LiveText

internal interface LiveStore : Store<LiveStore.Intent, LiveStore.State, Nothing> {

    sealed interface Intent {
        data class ChangeText(val text: String) : Intent

        /** Sends the text (with the reply, if any) when [State.canSend]. */
        data object Send : Intent

        /** The reply preview in the composer: [key] must be a message of [State.entries]. */
        data class Reply(val key: MessageKey) : Intent

        data object CancelReply : Intent
    }

    data class State(
        /** Other phones in the area now; 0 = out of the area, sending off. */
        val inArea: Int = 0,
        /** The kept history, oldest first. */
        val entries: List<LiveEntry> = emptyList(),
        val text: String = "",
        /** The message the composer replies to; only a key of a message in [entries]. */
        val replyTo: MessageKey? = null,
        /** A send is on its way to the mesh; the draft stays until it is Sent. */
        val sending: Boolean = false,
        /** The mesh took the last send on no link: the draft is still here, until it is edited or sent again. */
        val notSent: Boolean = false,
    )

    sealed interface Action {
        data object Observe : Action
    }

    sealed interface Msg {
        data class AreaChanged(val inArea: Int) : Msg
        data class EntriesLoaded(val entries: List<LiveEntry>) : Msg
        data class TextChanged(val text: String) : Msg
        data class ReplyChanged(val key: MessageKey?) : Msg
        data class Sending(val on: Boolean) : Msg
        data object NotSent : Msg
    }
}

/** Send is on in the area, with a text of 1-500 bytes, one send at a time (ADR-011). */
internal fun LiveStore.State.canSend(): Boolean = !sending && inArea > 0 && LiveText.normalize(text) != null
