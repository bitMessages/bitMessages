package com.yet1other.bit.transport.link

import com.yet1other.bit.transport.PeerId
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

/** The Pixel asleep overnight (core phone check, 2026-12-17): its own timers do not run, packets still wake it. */
@OptIn(ExperimentalCoroutinesApi::class)
class SleepingKeepAliveTest {

    @Test
    fun aPeripheralWhoseKeepaliveTimerNeverFiresKeepsItsLink() = runTest {
        val air = PairAir(backgroundScope) { currentTime }
        val iphone = air.Phone(air.central, PeerId(1))
        val pixel = air.Phone(air.peripheral, PeerId(2), LinkLimits(keepAliveAfterMs = 24 * 60 * 60_000L))
        while (iphone.ready() == null || pixel.ready() == null) advanceTimeBy(10)
        val link = assertNotNull(iphone.ready())

        advanceTimeBy(10 * 60_000L)

        // Before: the iPhone's 45 s silence window ended the link, again and again.
        assertEquals(link, iphone.ready())
        assertEquals(1, air.connects)
    }
}
