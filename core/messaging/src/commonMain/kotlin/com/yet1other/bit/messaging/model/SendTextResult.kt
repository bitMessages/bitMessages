package com.yet1other.bit.messaging.model

sealed interface SendTextResult {
    data class Committed(val id: MessageId) : SendTextResult

    data object NoSuchChat : SendTextResult

    /** This user blocks the peer of the chat. */
    data object Blocked : SendTextResult

    data object Invalid : SendTextResult
}
