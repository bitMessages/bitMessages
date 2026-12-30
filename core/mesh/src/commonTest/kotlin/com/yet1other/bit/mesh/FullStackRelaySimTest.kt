package com.yet1other.bit.mesh

import com.yet1other.bit.testing.SimAir
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest

/** Two phones behind others find each other and exchange texts, with the app's whole runtime ([StackPhone]). */
@OptIn(ExperimentalCoroutinesApi::class)
class FullStackRelaySimTest {

    private fun TestScope.phones(air: SimAir, count: Int, seed: Long): List<StackPhone> =
        stackPhones(air, count, BroadcastSim.chain(count), seed)

    @Test
    fun twoPhonesThatOnlySeeTheOneBetweenThemFindEachOtherAndExchangeTexts() =
        runTest(timeout = 5.minutes) {
            val (a, b, c) = phones(SimAir(backgroundScope, 41) { testScheduler.currentTime }, 3, 41)
            await("A and C know of each other", 30_000) {
                a.sees(c) == Reachability.ViaHops(1) && c.sees(a) == Reachability.ViaHops(1)
            }
            a.send(c, "hello C")
            c.send(a, "hello A")
            await("both delivered", 60_000) { a.status("hello C") == "DELIVERED" && c.status("hello A") == "DELIVERED" }
            repeat(5) {
                a.send(c, "a$it")
                c.send(a, "c$it")
                advanceTimeBy(1_000)
            }
            await("all delivered", 60_000) {
                (0 until 5).all { a.status("a$it") == "DELIVERED" && c.status("c$it") == "DELIVERED" }
            }
            assertEquals((List(5) { "a$it" } + "hello C").sorted(), c.received().sorted(), "each once")
            assertEquals((List(5) { "c$it" } + "hello A").sorted(), a.received().sorted())
            assertEquals(emptyList(), b.received(), "B only carries them")
            assertTrue(b.runtime.diagnostics().mesh.relayedPackets > 0)

            a.say("to everyone")
            await("the Live area over a hop", 5_000) { "to everyone" in c.live && "to everyone" in b.live }
        }

    @Test
    fun aTextToAPhoneThatIsAwayGoesOutWhenItComesBackBehindARelay() =
        runTest(timeout = 5.minutes) {
            val air = SimAir(backgroundScope, 43) { testScheduler.currentTime }
            val (a, _, c) = phones(air, 3, 43)
            await("A knows of C", 30_000) { a.sees(c) == Reachability.ViaHops(1) }
            air.setInRange("N1", "N2", false)
            await("C is gone for A", 240_000) { a.sees(c) is Reachability.OutOfRange }
            a.send(c, "while away")
            advanceTimeBy(120_000)
            assertEquals("QUEUED", a.status("while away"))
            air.setInRange("N1", "N2", true)
            await("delivered", 60_000) { a.status("while away") == "DELIVERED" }
            assertEquals(listOf("while away"), c.received())
        }

    @Test
    fun theEndsOfAChainOf7HopsFindEachOtherAndExchangeTexts() =
        runTest(timeout = 10.minutes) {
            val all = phones(SimAir(backgroundScope, 47) { testScheduler.currentTime }, 8, 47)
            val (a, b) = all.first() to all.last()
            await("the ends know of each other", 180_000) {
                a.sees(b) == Reachability.ViaHops(6) && b.sees(a) == Reachability.ViaHops(6)
            }
            a.send(b, "there")
            b.send(a, "back")
            await("delivered", 180_000) { a.status("there") == "DELIVERED" && b.status("back") == "DELIVERED" }
            assertEquals(listOf("there"), b.received())
            assertEquals(listOf("back"), a.received())
        }
}
