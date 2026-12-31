package com.yet1other.bit.domain.outbox

enum class SendAgainResult {
    Queued,

    /** Delivered meanwhile, deleted, not an own message, or no message of this chat. Nothing changed. */
    NotInOutbox,

    /** Failed and older than [SendAgainLimit]. Nothing changed. */
    TooOld,
}
