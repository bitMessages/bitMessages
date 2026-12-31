package com.yet1other.bit.domain.chat.model

import com.yet1other.bit.domain.chat.ChatRepository

enum class EditResult {
    /** Stored; also when [ChatRepository.editText] got the text the message already has. */
    Done,

    /** The text is empty or too long: nothing changed. */
    Invalid,

    /** Not your text message or photo, too old ([ChatMessage.EDIT_TIME]), or a chat without edits. */
    NotAllowed,

    /** The message is not there any more. */
    Gone,
}
