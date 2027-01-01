package com.yet1other.bit.feature.call

import com.yet1other.bit.common.state.MonotonicClock
import kotlinx.coroutines.delay

/** Says how many whole seconds went by since [sinceMs]: now, and then each time it is one more. */
internal suspend fun MonotonicClock.countSeconds(sinceMs: Long, onSeconds: (Int) -> Unit) {
    while (true) {
        onSeconds(secondsSince(sinceMs))
        delay(SECOND_MS - msSince(sinceMs) % SECOND_MS)
    }
}

internal fun MonotonicClock.secondsSince(sinceMs: Long): Int = (msSince(sinceMs) / SECOND_MS).toInt()

private fun MonotonicClock.msSince(sinceMs: Long): Long = (nowMs() - sinceMs).coerceAtLeast(0)

private const val SECOND_MS = 1_000L
