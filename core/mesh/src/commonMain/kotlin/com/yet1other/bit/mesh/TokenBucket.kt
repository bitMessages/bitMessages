package com.yet1other.bit.mesh

internal class TokenBucket(private val rate: RelayLimits.Rate, private var at: Long) {
    private var tokens = rate.burst.toDouble()

    private fun refill(now: Long) {
        tokens = minOf(rate.burst.toDouble(), tokens + (now - at) * rate.perSecond / 1_000.0)
        at = now
    }

    fun isFull(now: Long): Boolean {
        refill(now)
        return tokens >= rate.burst
    }

    fun has(now: Long): Boolean {
        refill(now)
        return tokens >= 1
    }

    fun take(now: Long): Boolean {
        if (!has(now)) return false
        tokens -= 1
        return true
    }
}
