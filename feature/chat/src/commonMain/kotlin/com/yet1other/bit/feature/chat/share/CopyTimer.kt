package com.yet1other.bit.feature.chat.share

import com.yet1other.bit.common.AppDispatchers
import com.yet1other.bit.common.state.WallClock
import dev.zacsweers.metro.AppScope
import dev.zacsweers.metro.Inject
import dev.zacsweers.metro.SingleIn
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * The end of a readable file in the app's cache that was made for another app: nobody says when that app is done with
 * it (ADR-049 §4). It runs for the app process, not for a screen. What it does not come to is deleted at the next
 * start.
 */
@SingleIn(AppScope::class)
@Inject
class CopyTimer(dispatchers: AppDispatchers, private val wall: WallClock) {
    private val scope = CoroutineScope(SupervisorJob() + dispatchers.default)

    /** Calls [delete] in [LIFE_MS], on a background thread. */
    fun start(delete: () -> Unit) {
        val end = wall.nowEpochMs() + LIFE_MS
        scope.launch {
            // In steps: a delay stands still while the phone sleeps, and the clock may be set back.
            for (step in 1..STEPS) {
                delay(LIFE_MS / STEPS)
                if (wall.nowEpochMs() >= end) break
            }
            delete()
        }
    }

    companion object {
        const val LIFE_MS: Long = 10 * 60_000L
        private const val STEPS = 10
    }
}
