package com.yet1other.bit.common.state

/**
 * A pure state machine (architecture §2.0, ADR-002): no I/O, no clock reads, no randomness. Time and random bytes come
 * in as events; everything it wants done comes out as effects.
 */
fun interface Reducer<S, E, X> {
    fun reduce(state: S, event: E): Next<S, X>
}
