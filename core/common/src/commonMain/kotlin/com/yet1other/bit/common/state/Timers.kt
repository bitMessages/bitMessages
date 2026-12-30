package com.yet1other.bit.common.state

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Runs the timer effects of one owner (architecture §4: `StartTimer(key, atMs)`, `CancelTimer(key)`). A fired timer
 * comes back to the owner as an event through [fire]. Starting a key that runs replaces it. Used only from the owner's
 * coroutine, like the owner's state.
 */
class Timers<K>(
    private val scope: CoroutineScope,
    private val clock: MonotonicClock,
    private val fire: (K) -> Unit,
) {
    private val jobs = HashMap<K, Job>()

    fun start(key: K, atMs: Long) {
        jobs.remove(key)?.cancel()
        jobs[key] = scope.launch {
            delay((atMs - clock.nowMs()).coerceAtLeast(0))
            jobs.remove(key)
            fire(key)
        }
    }

    fun cancel(key: K) {
        jobs.remove(key)?.cancel()
    }

    fun cancelAll() {
        jobs.values.forEach(Job::cancel)
        jobs.clear()
    }
}
