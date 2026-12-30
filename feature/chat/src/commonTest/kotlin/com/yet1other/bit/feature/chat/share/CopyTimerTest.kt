package com.yet1other.bit.feature.chat.share

import com.yet1other.bit.common.AppDispatchers
import com.yet1other.bit.common.state.WallClock
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

@OptIn(ExperimentalCoroutinesApi::class)
class CopyTimerTest {
    private var deleted = 0
    private var clockAhead = 0L

    private fun TestScope.timer() =
        CopyTimer(
            AppDispatchers(default = StandardTestDispatcher(testScheduler)),
            object : WallClock {
                override fun nowEpochMs(): Long = testScheduler.currentTime + clockAhead
            },
        )

    private fun TestScope.pass(ms: Long) {
        advanceTimeBy(ms)
        runCurrent()
    }

    @Test
    fun aCopyGoesAfterTenMinutes() = runTest {
        timer().start { deleted++ }
        pass(CopyTimer.LIFE_MS - 1)
        assertEquals(0, deleted)
        pass(1)
        assertEquals(1, deleted)
    }

    @Test
    fun aPhoneThatSleptDeletesItSoonAfterItWakes() = runTest {
        timer().start { deleted++ }
        pass(1)
        clockAhead = CopyTimer.LIFE_MS
        pass(60_000)
        assertEquals(1, deleted)
    }

    @Test
    fun aClockSetBackDoesNotKeepIt() = runTest {
        clockAhead = 1_000_000
        timer().start { deleted++ }
        clockAhead = 0
        pass(CopyTimer.LIFE_MS)
        assertEquals(1, deleted)
    }
}
