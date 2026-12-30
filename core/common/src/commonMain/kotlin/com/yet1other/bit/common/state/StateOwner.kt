package com.yet1other.bit.common.state

import kotlinx.coroutines.flow.StateFlow

/** The only place a module's state changes. One coroutine, one inbox, state published as snapshots. */
interface StateOwner<S, E> {
    val state: StateFlow<S>

    /** Never suspends, never blocks the caller. Returns false if the inbox is full (the event is dropped). */
    fun offer(event: E): Boolean
}
