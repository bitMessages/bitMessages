package com.yet1other.bit.feature.chat.sendfile.store

import com.arkivanov.mvikotlin.core.store.Store
import com.yet1other.bit.domain.file.FileLimits

internal interface SendFileStore : Store<SendFileStore.Intent, SendFileStore.State, SendFileStore.Label> {

    sealed interface Intent {
        data class ChangeCaption(val caption: String) : Intent {
            override fun toString(): String = "ChangeCaption(***)"
        }

        data object Send : Intent
    }

    /** [file] null: it is being copied. */
    data class State(
        val file: Read? = null,
        val caption: String = "",
        val sending: Boolean = false,
        val notSent: Boolean = false,
    ) {
        val canSend: Boolean
            get() =
                !sending &&
                    file is Read.Ready &&
                    caption.trim().encodeToByteArray().size <= FileLimits.MAX_CAPTION_BYTES

        override fun toString(): String = "State(***)"
    }

    sealed interface Read {
        /** [name] is cleaned: it is only shown, and no path is made of it. */
        class Ready(val name: String, val size: Long) : Read

        data object TooLarge : Read

        data object Unreadable : Read
    }

    sealed interface Action {
        data object Copy : Action
    }

    sealed interface Msg {
        class Copied(val file: Read) : Msg

        class CaptionChanged(val caption: String) : Msg

        data object Sending : Msg

        data object NotSent : Msg
    }

    sealed interface Label {
        data object Sent : Label
    }
}
