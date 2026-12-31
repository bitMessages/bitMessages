package com.yet1other.bit.common.state

/** Time for timers, backoff and timeouts. Tests use a virtual clock. */
fun interface MonotonicClock {
    fun nowMs(): Long
}
