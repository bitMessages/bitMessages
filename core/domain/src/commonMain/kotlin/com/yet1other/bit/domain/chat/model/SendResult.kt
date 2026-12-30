package com.yet1other.bit.domain.chat.model

import com.yet1other.bit.domain.chat.ChatRepository
import com.yet1other.bit.domain.chat.forwardText

sealed interface SendResult {
    data object Committed : SendResult

    data object Invalid : SendResult

    data object NoSuchChat : SendResult

    /** The Live area: nobody took it. The message is in the chat as [ChatMessage.notSent]. */
    data object OutOfArea : SendResult

    /**
     * [forwardText] into a chat that takes none, [ChatRepository.sendAgain] of a message that is not waiting for it.
     */
    data object NotAllowed : SendResult
}
