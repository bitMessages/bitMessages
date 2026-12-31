package com.yet1other.bit.domain.chat.model

import com.yet1other.bit.domain.chat.ChatRepository

/** The outcome of [ChatRepository.setReactions]. */
sealed interface SetReactionsResult {
    data object Committed : SetReactionsResult

    /** The same set as stored: nothing sent. */
    data object Unchanged : SetReactionsResult

    data object NoSuchMessage : SetReactionsResult

    /** Too many, a duplicate, or not an emoji (see [MessageReactions.MAX_PER_PERSON]). */
    data object Invalid : SetReactionsResult
}
