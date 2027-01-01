package com.yet1other.bit.common.call

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class LossMeterTest {
    private val meter = LossMeter(windowMs = 5_000, maxPercent = 3)

    private fun send(from: Long, until: Long, dropEvery: Int) {
        var packet = 0
        for (at in from until until step 20) meter.sent(dropped = ++packet % dropEvery == 0, at)
    }

    @Test
    fun aFewLostPacketsAreFineAndManyAreNot() {
        send(0, 5_000, dropEvery = 50)
        assertFalse(meter.isOver(4_999))
        send(5_000, 10_000, dropEvery = 20)
        assertTrue(meter.isOver(9_999))
    }

    @Test
    fun whatWasLostIsForgottenAfterTheWindow() {
        send(0, 3_000, dropEvery = 5)
        assertTrue(meter.isOver(3_000))
        send(3_000, 8_500, dropEvery = Int.MAX_VALUE)
        assertFalse(meter.isOver(8_500))
        assertFalse(meter.isOver(60_000), "nothing is sent any more")
    }

    @Test
    fun theFirstPacketsSayNothing() {
        meter.sent(dropped = true, now = 0)
        assertFalse(meter.isOver(0))
    }
}
