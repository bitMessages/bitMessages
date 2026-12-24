package com.yet1other.bit.transport.link

import com.yet1other.bit.common.state.MonotonicClock

/**
 * Time that runs on while the phone sleeps (the monotonic clock of [MonotonicClock] does not, nor does a `delay`).
 * Only to tell how long a link has been silent in real time.
 */
internal expect fun bootClock(): MonotonicClock
