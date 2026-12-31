package com.yet1other.bit.mesh

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

/**
 * Our own share for packets to peers that are not neighbors (see [RelayLimits.ownOther]). [take] may run on any thread:
 * the router's send runs on the caller's coroutine.
 */
internal class OwnShare(private val rate: RelayLimits.Rate, now: Long) {
    private class State(val tokens: Double, val at: Long)

    private val state = MutableStateFlow(State(rate.burst.toDouble(), now))

    /** [n] tokens taken for a packet that no link queued. */
    fun giveBack(n: Int) = state.update { State(minOf(rate.burst.toDouble(), it.tokens + n), it.at) }

    /**
     * [n] tokens at once, only if [keep] stay; a packet larger than that goes when the share is full, and the share
     * goes below 0.
     */
    fun take(n: Int, now: Long, keep: Int = 0): Boolean {
        while (true) {
            val old = state.value
            val tokens =
                minOf(rate.burst.toDouble(), old.tokens + (now - old.at).coerceAtLeast(0) * rate.perSecond / 1_000.0)
            if (tokens < minOf(n + keep, rate.burst)) return false
            if (state.compareAndSet(old, State(tokens - n, maxOf(now, old.at)))) return true
        }
    }
}
