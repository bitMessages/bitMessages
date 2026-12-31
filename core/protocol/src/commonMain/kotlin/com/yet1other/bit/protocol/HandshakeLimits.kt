package com.yet1other.bit.protocol

/**
 * The handshake work of one claimed sender. [answers]: an extra to [AnswerCap], which is the bound. [reads]: messages 2
 * and 3 that cost cryptography; links and routes have only reads limits ([readsOfLink], [readsInTotal]).
 */
internal class HandshakeLimits private constructor(val answers: RateLimit, val reads: RateLimit) {
    companion object {
        fun ofSender() = HandshakeLimits(RateLimit(burst = 4, everyMs = 5_000), RateLimit(burst = 8, everyMs = 500))

        /** Relayed reads that came in over one link: a neighbor can make up any number of senders. */
        fun readsOfLink() = RateLimit(burst = 16, everyMs = 250)

        /** The reads of everyone on one route. */
        fun readsInTotal() = RateLimit(burst = 32, everyMs = 125)
    }
}
