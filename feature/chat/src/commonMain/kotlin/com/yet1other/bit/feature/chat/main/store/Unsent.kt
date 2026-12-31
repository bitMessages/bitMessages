package com.yet1other.bit.feature.chat.main.store

import com.yet1other.bit.domain.chat.model.MessageKey

/** What stands in a composer: its text and the message it replies to. */
internal data class Unsent(val text: String = "", val replyTo: MessageKey? = null) {
    val isEmpty: Boolean
        get() = text.isBlank() && replyTo == null

    /** Texts of the user are in no log. */
    override fun toString(): String = "Unsent(***)"
}
