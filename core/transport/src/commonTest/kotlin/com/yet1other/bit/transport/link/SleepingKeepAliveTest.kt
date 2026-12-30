package com.yet1other.bit.transport.link

import com.yet1other.bit.transport.PeerId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest

/**
 * The Pixel asleep overnight (core phone check, 2026-12-17): its own timers do not run, a packet from the neighbor
 * still wakes it. Modeled by a keepalive timer that never fires; [writeMs] is its wake delay.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class SleepingKeepAliveTest {

    private val asleep = LinkLimits(keepAliveAfterMs = 24 * 60 * 60_000L)

    private fun TestScope.pair(
        central: LinkLimits = LinkLimits(),
        peripheral: LinkLimits = LinkLimits(),
    ): Triple<PairAir, PairAir.Phone, PairAir.Phone> {
        val air = PairAir(backgroundScope) { currentTime }
        val a = air.Phone(air.central, PeerId(1), central)
        val b = air.Phone(air.peripheral, PeerId(2), peripheral)
        while (a.ready() == null || b.ready() == null) advanceTimeBy(10)
        return Triple(air, a, b)
    }

    private fun TestScope.staysUp(air: PairAir, iphone: PairAir.Phone) {
        val link = assertNotNull(iphone.ready())
        advanceTimeBy(10 * 60_000L)
        assertEquals(link, iphone.ready(), "the iPhone's 45 s silence window ended the link")
        assertEquals(1, air.connects)
    }

    @Test
    fun aPeripheralWhoseKeepaliveTimerNeverFiresKeepsItsLink() = runTest {
        val (air, iphone, _) = pair(peripheral = asleep)
        staysUp(air, iphone)
    }

    @Test
    fun aSleepingPeripheralWhoseWakeDelayVariesUpToSixSecondsKeepsItsLink() = runTest {
        // Review 2026-12-18, finding 2: answering every second keepalive left 40 s between answers plus the difference
        // of two wake delays, against the 45 s window.
        val (air, iphone, _) = pair(peripheral = asleep)
        air.peripheral.wakeDelays = listOf(0L, 6_000L)
        staysUp(air, iphone)
    }

    @Test
    fun aSleepingPeripheralUnderAStreamWithNoPauseKeepsItsLink() = runTest {
        // Finding 3: the iPhone writes every 5 s, so its own keepalive timer never fires either.
        val (air, iphone, _) = pair(peripheral = asleep)
        iphone.sendEvery(5_000)
        staysUp(air, iphone)
    }

    @Test
    fun twoAwakePhonesNeverAnswerEachOtherInALoop() = runTest {
        val (air, _, _) = pair()
        val from = air.central.writes + air.peripheral.writes
        advanceTimeBy(10 * 60_000L)
        // Each side writes a keepalive at most every 10 s (the answer limit); a loop writes thousands.
        assertTrue(
            air.central.writes + air.peripheral.writes - from <= 2 * 60 + 4,
            "${air.central.writes} / ${air.peripheral.writes}",
        )
        assertEquals(1, air.connects)
    }

    @Test
    fun twoSleepingPhonesNeverAnswerEachOtherInALoop() = runTest {
        val (air, _, _) = pair(central = asleep, peripheral = asleep)
        val from = air.central.writes + air.peripheral.writes
        advanceTimeBy(10 * 60_000L)
        // Nobody starts a keepalive, as before: the link ends at the silence window and is made again; no storm.
        assertTrue(
            air.central.writes + air.peripheral.writes - from <= 400,
            "${air.central.writes} / ${air.peripheral.writes}",
        )
    }
}
