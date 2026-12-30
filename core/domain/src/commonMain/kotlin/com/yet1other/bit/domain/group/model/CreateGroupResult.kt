package com.yet1other.bit.domain.group.model

import com.yet1other.bit.domain.chat.model.ChatId

sealed interface CreateGroupResult {
    data class Created(val chat: ChatId) : CreateGroupResult

    /** The name, too many people, or one of them is no [GroupCandidate] without an obstacle. */
    data object Invalid : CreateGroupResult

    data object NotStored : CreateGroupResult
}
