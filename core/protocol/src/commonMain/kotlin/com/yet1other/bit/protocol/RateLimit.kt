package com.yet1other.bit.protocol

/** Allows [burst] at once, then one per [everyMs]. */
internal class RateLimit(burst: Int, private val everyMs: Long) {
    private val depthMs = burst * everyMs

    /** When everything taken so far is allowed again. */
    private var fullAtMs = 0L

    /** One is free, and [keep] more after it. */
    fun allows(nowMs: Long, keep: Int = 0): Boolean = maxOf(fullAtMs, nowMs) + everyMs * (1 + keep) <= nowMs + depthMs

    fun take(nowMs: Long) {
        fullAtMs = maxOf(fullAtMs, nowMs) + everyMs
    }
}
