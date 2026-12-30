package com.yet1other.bit.transport.link

import com.yet1other.bit.common.state.MonotonicClock
import platform.posix.CLOCK_MONOTONIC
import platform.posix.clock_gettime_nsec_np

// On Apple platforms CLOCK_MONOTONIC counts the time asleep (CLOCK_UPTIME_RAW does not).
internal actual fun bootClock(): MonotonicClock = MonotonicClock {
    (clock_gettime_nsec_np(CLOCK_MONOTONIC.toUInt()) / 1_000_000u).toLong()
}
