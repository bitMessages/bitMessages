package com.yet1other.bit.domain.chat.model

import com.yet1other.bit.domain.chat.ChatRepository

/** The outcome of [ChatRepository.deleteMessages]. */
sealed interface DeleteMessagesResult {
    /** [deleted] messages were removed from this phone; fewer than asked when some were already gone. */
    data class Committed(val deleted: Int) : DeleteMessagesResult

    /** Delete for everyone named a message that is not this phone's own; nothing was deleted. */
    data object NotOwn : DeleteMessagesResult
}
