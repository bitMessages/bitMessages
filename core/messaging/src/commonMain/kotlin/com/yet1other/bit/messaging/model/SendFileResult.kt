package com.yet1other.bit.messaging.model

sealed interface SendFileResult {
    data class Committed(val id: MessageId) : SendFileResult

    data object NoSuchChat : SendFileResult

    data object Blocked : SendFileResult

    /** An empty, too big or unreadable file, no name, a caption that is too long, or no room for the copy. */
    data object Invalid : SendFileResult
}
