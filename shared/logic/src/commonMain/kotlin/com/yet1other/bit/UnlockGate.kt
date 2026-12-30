package com.yet1other.bit

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Holds the whole app back while the system keeps its files closed: iOS after a restart, until the first unlock
 * (ADR-007). Until [open] finds them readable, nothing is made that could read the keys or the database, finish a wipe
 * or decide that there is no identity. What the system hands over meanwhile waits in [whenOpen]. Main thread only.
 */
class UnlockGate<T : Any>(private val locked: () -> Boolean, private val create: () -> T) {

    private val made = MutableStateFlow<T?>(null)
    private val waiting = mutableListOf<(T) -> Unit>()

    /** Null while locked, then the same app until the process ends. */
    val app: StateFlow<T?> = made.asStateFlow()

    /**
     * At launch and after each unlock: makes the app once, as soon as it can. [locked] is not asked again after that.
     */
    fun open() {
        if (made.value != null || locked()) return
        val app = create()
        made.value = app
        waiting.forEach { it(app) }
        waiting.clear()
    }

    /** Runs [action] now, or once the app is made, in the order of the calls. */
    fun whenOpen(action: (T) -> Unit) {
        val app = made.value
        if (app != null) action(app) else waiting += action
    }
}
