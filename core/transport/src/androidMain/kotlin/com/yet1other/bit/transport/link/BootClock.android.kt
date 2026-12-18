package com.yet1other.bit.transport.link

import android.os.SystemClock
import com.yet1other.bit.common.state.MonotonicClock

// Host tests have no Android framework: there it falls back to the JVM's clock, which is never asleep.
internal actual fun bootClock(): MonotonicClock =
    MonotonicClock { runCatching { SystemClock.elapsedRealtime() }.getOrElse { System.nanoTime() / 1_000_000 } }
