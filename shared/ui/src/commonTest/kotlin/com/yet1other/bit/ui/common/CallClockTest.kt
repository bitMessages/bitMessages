package com.yet1other.bit.ui.common

import kotlin.test.Test
import kotlin.test.assertEquals

class CallClockTest {

    @Test
    fun theClockHasHoursOnlyWhenItNeedsThem() {
        assertEquals("0:07", callClock(7))
        assertEquals("2:14", callClock(134))
        assertEquals("59:59", callClock(3599))
        assertEquals("1:02:14", callClock(3734))
    }
}
