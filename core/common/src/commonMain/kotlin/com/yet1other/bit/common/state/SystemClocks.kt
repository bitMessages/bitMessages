package com.yet1other.bit.common.state

import kotlin.time.Clock
import kotlin.time.TimeSource

object SystemClocks {
    private val start = TimeSource.Monotonic.markNow()

    val monotonic = MonotonicClock { start.elapsedNow().inWholeMilliseconds }
    val wall = WallClock { Clock.System.now().toEpochMilliseconds() }
}
