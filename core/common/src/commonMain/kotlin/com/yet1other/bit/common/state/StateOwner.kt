package com.yet1other.bit.common.state

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * A pure state machine (architecture §2.0, ADR-002): no I/O, no clock reads, no randomness. Time and random bytes come
 * in as events; everything it wants done comes out as effects.
 */
fun interface Reducer<S, E, X> {
    fun reduce(state: S, event: E): Next<S, X>
}

data class Next<S, X>(val state: S, val effects: List<X> = emptyList())

/** The only place a module's state changes. One coroutine, one inbox, state published as snapshots. */
interface StateOwner<S, E> {
    val state: StateFlow<S>

    /** Never suspends, never blocks the caller. Returns false if the inbox is full (the event is dropped). */
    fun offer(event: E): Boolean
}

/**
 * The standard [StateOwner]: a bounded inbox drained by one coroutine in [scope] that runs [reducer] and then hands
 * each effect to [interpret]. [interpret] runs on the owner coroutine and must not block: slow work (database, radio)
 * is launched elsewhere and reports back with [offer].
 *
 * [scope] should be single-threaded (`limitedParallelism(1)`) or a test scope; the owner itself never touches its state
 * from another coroutine, so it needs no lock either way.
 */
class ActorStateOwner<S, E, X>(
    scope: CoroutineScope,
    initial: S,
    private val reducer: Reducer<S, E, X>,
    capacity: Int = DEFAULT_INBOX,
    private val onDrop: (E) -> Unit = {},
    private val interpret: (X) -> Unit,
) : StateOwner<S, E> {

    private val inbox = Channel<E>(capacity)
    private val mutableState = MutableStateFlow(initial)
    override val state: StateFlow<S> = mutableState.asStateFlow()

    init {
        scope.launch {
            for (event in inbox) {
                val next = reducer.reduce(mutableState.value, event)
                mutableState.value = next.state
                next.effects.forEach(interpret)
            }
        }
    }

    override fun offer(event: E): Boolean {
        val accepted = inbox.trySend(event).isSuccess
        if (!accepted) onDrop(event)
        return accepted
    }

    companion object {
        /** Architecture §8.5: every owner inbox holds 1 024 events. */
        const val DEFAULT_INBOX = 1_024
    }
}
