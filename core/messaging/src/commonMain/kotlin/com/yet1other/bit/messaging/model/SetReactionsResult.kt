package com.yet1other.bit.messaging.model

sealed interface SetReactionsResult {
    data class Committed(val eventId: MessageId) : SetReactionsResult

    /** The same set as stored: nothing sent. */
    data object Unchanged : SetReactionsResult

    data object NoSuchMessage : SetReactionsResult

    /**
     * More than [com.yet1other.bit.domain.chat.model.MessageReactions.MAX_PER_PERSON], a duplicate, or not an emoji; or
     * the peer is blocked.
     */
    data object Invalid : SetReactionsResult
}
