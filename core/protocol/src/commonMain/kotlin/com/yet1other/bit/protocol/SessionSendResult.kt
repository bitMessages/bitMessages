package com.yet1other.bit.protocol

import com.yet1other.bit.transport.LinkId

sealed interface SessionSendResult {
    /**
     * Queued on [link] (and [links]); the attempt is hop-acked when all [packetIds] are, by acks of the same [epoch]
     * (the session it was sealed in, ADR-028).
     */
    data class Sent(
        val packetIds: List<Long>,
        val link: LinkId,
        val epoch: Int = 0,
        /** Every link that took the whole attempt, [link] first; one when the peer's link is bound (ADR-064). */
        val links: List<LinkId> = listOf(link),
        /**
         * It went over the peer's own link. Otherwise it went to neighbors that relay it, and their hop acks have epoch
         * 0 (custody: the recipient has not opened it yet, ADR-028 amendment 2026-12-13).
         */
        val direct: Boolean = true,
    ) : SessionSendResult

    /** No Established session with the peer (yet). */
    data object NoSession : SessionSendResult

    data object NoRoute : SessionSendResult

    data object Backpressure : SessionSendResult
}
