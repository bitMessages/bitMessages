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

/**
 * Says how many seconds are left until [untilMs], a part of one counts as a whole: now, each time it is less, and 0.
 */
internal suspend fun MonotonicClock.countDown(untilMs: Long, onSeconds: (Int) -> Unit) {
    while (true) {
        val left = untilMs - nowMs()
        if (left <= 0) return onSeconds(0)
        onSeconds(((left + SECOND_MS - 1) / SECOND_MS).toInt())
        delay((left - 1) % SECOND_MS + 1)
    }
}

internal fun MonotonicClock.secondsSince(sinceMs: Long): Int = (msSince(sinceMs) / SECOND_MS).toInt()

private fun MonotonicClock.msSince(sinceMs: Long): Long = (nowMs() - sinceMs).coerceAtLeast(0)

private const val SECOND_MS = 1_000L
