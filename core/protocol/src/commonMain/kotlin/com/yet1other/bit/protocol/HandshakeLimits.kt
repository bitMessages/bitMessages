package com.yet1other.bit.protocol

/** Allows [burst] at once, then one per [everyMs]. */
internal class RateLimit(burst: Int, private val everyMs: Long) {
    private val depthMs = burst * everyMs

    /** When everything taken so far is allowed again. */
    private var fullAtMs = 0L

    fun allows(nowMs: Long): Boolean = maxOf(fullAtMs, nowMs) + everyMs <= nowMs + depthMs

    fun take(nowMs: Long) {
        fullAtMs = maxOf(fullAtMs, nowMs) + everyMs
    }
}

/**
 * Who a handshake packet comes from, as far as we can tell: the sender field is not authenticated (ADR-030). Each
 * has limits of its own, so a flood in one cannot use up the others.
 */
internal enum class HandshakeRoute {
    /** Straight over the sender's own Ready link: nobody further away can send here. */
    Direct,

    /** Relayed, in the name of a peer with a session or that the user wrote to. */
    Known,

    /** Relayed, in any other name. */
    Stranger,
}

/** The handshake work of one claimed sender, or of all of them: [answers] to new messages 1, [reads] of messages 2 and 3. */
internal class HandshakeLimits private constructor(val answers: RateLimit, val reads: RateLimit) {
    companion object {
        fun ofSender() = HandshakeLimits(RateLimit(burst = 4, everyMs = 5_000), RateLimit(burst = 8, everyMs = 500))

        fun total() = HandshakeLimits(RateLimit(burst = 16, everyMs = 1_000), RateLimit(burst = 32, everyMs = 125))
    }
}
