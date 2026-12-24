package com.yet1other.bit.messaging.voice

import com.yet1other.bit.common.state.MonotonicClock
import com.yet1other.bit.common.state.WallClock
import kotlin.test.Test
import kotlin.test.assertEquals

class VoiceClockTest {

    private var tick = 0L
    private var shift = 0L
    private val start = 1_800_000_000_000L
    private val clock = VoiceClock(WallClock { start + tick + shift }, MonotonicClock { tick })
    private val day = 24 * 60 * 60_000L

    @Test
    fun withoutAJumpItIsTheWallClock() {
        tick += 5 * 60_000L
        shift += 60 * 60_000L // an hour set ahead, as a time zone or NTP fix: no jump
        assertEquals(start + tick + shift, clock.nowMs())
    }

    @Test
    fun aClockSetDaysAheadIsTakenOut() {
        tick += 5 * 60_000L
        shift += 4 * day
        assertEquals(start + tick, clock.nowMs())
        tick += 60_000L
        assertEquals(start + tick, clock.nowMs(), "and stays out")
    }

    @Test
    fun setBackItTakesOffWhatTheJumpAheadAddedAndNoMore() {
        shift += 4 * day
        clock.nowMs()
        shift -= 4 * day
        assertEquals(start + tick, clock.nowMs())
        shift -= 3 * day
        assertEquals(start + tick + shift, clock.nowMs(), "a clock set back only makes notes wait longer")
    }

    @Test
    fun aJumpBetweenTwoLooksIsSeenByTheFirstLookAfterIt() {
        clock.nowMs()
        tick += 5 * 60_000L
        shift += 3 * day
        tick += 1_000
        assertEquals(start + tick, clock.nowMs())
    }
}
