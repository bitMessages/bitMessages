package com.yet1other.bit.transport

sealed interface SendResult {
    data object Queued : SendResult

    /** The caller decides: drop (relay) or keep in the Outbox (own message). */
    data object QueueFull : SendResult

    data object LinkGone : SendResult
}
