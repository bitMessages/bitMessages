package com.yet1other.bit.mesh

import com.yet1other.bit.testing.Impairment
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest

/** Announces and live texts over several phones (ADR-020 B): real routers and link managers on the simulated air. */
@OptIn(ExperimentalCoroutinesApi::class)
class BroadcastRelaySimTest {

    private fun TestScope.chainDelivers(relays: Int) {
        val sim = BroadcastSim(this, relays + 2, BroadcastSim.chain(relays + 2)).linked()
        val last = sim.phones.last()
        sim[0].announce()
        last.announce()
        sim.run(3_000)
        repeat(10) {
            sim[0].say("a$it")
            last.say("b$it")
            sim.run(500)
        }
        sim.run(8_000) // each relay waits up to 600 ms
        // The random waits can let a text overtake the one before it.
        assertEquals(List(10) { "a$it" }, last.texts().sorted())
        assertEquals(List(10) { "b$it" }, sim[0].texts().sorted())
        assertEquals(setOf(relays), last.got.filter { it.sender == sim[0].id }.map { it.hops }.toSet())
        assertEquals(22L * (relays + 1), sim.frames(), "each packet once over each link")
    }

    @Test fun aChainOfThreeRelaysDeliversBothWays() = runTest { chainDelivers(3) }

    @Test fun aChainOfSevenRelaysIsTheLimit() = runTest { chainDelivers(7) }

    @Test
    fun onePhoneBeyondTheLimitGetsNothing() = runTest {
        val sim = BroadcastSim(this, 10, BroadcastSim.chain(10)).linked()
        sim[0].announce()
        sim[1].announce()
        sim.run(5_000)
        assertEquals(listOf(sim[1].id), sim[9].got.map { it.sender })
    }

    /** Everyone has 6 neighbors but those at the ends: the hop limit is the same as in a thin chain. */
    @Test
    fun inACrowdSevenRelaysAreTheLimitToo() = runTest {
        val sim =
            BroadcastSim(
                    this,
                    26,
                    (0 until 26).flatMap { a -> (1..3).map { a to a + it } }.filter { it.second < 26 }.toSet(),
                )
                .linked()
        sim[0].announce()
        sim.run(8_000)
        sim[0].say("hi")
        sim.run(8_000)
        // 1..3 have a link to 0, each relay carries it three phones further.
        for (p in sim.phones.drop(1)) assertEquals(
            if (p.index <= 24) listOf("hi") else emptyList(),
            p.texts(),
            "phone ${p.index}",
        )
    }

    @Test
    fun inARingNothingGoesRoundTwice() = runTest {
        val sim = BroadcastSim(this, 8, (0 until 8).map { it to (it + 1) % 8 }.toSet()).linked()
        sim.phones.forEach { it.announce() }
        sim.run(8_000)
        repeat(10) {
            sim[0].say("$it")
            sim.run(1_000)
        }
        sim.run(8_000)
        sim.phones.drop(1).forEach { p ->
            assertEquals(List(10) { "$it" }, p.texts().sorted())
            assertEquals(7, p.got.filterIsInstance<ReceivedBroadcast.AnnounceReceived>().size)
        }
        assertTrue(sim.frames() in 18L * 7..18L * 9, "8 links, at most one crossed by both sides: ${sim.frames()}")
        val frames = sim.frames()
        sim.run(60_000)
        assertEquals(frames, sim.frames(), "the traffic ended")
    }

    @Test
    fun aChainWithLossDuplicatesAndReorderKeepsEveryPhoneKnownAndShowsNoTextTwice() = runTest {
        val sim = BroadcastSim(this, 5, BroadcastSim.chain(5), seed = 7).linked().announcing()
        sim.air.impairment = Impairment(loss = 0.1, duplicate = 0.1, reorder = 0.2, maxSegment = 2_048)
        sim.run(60_000)
        repeat(60) {
            sim[0].say("$it")
            sim.run(1_000)
        }
        sim.run(60_000)
        val texts = sim[4].texts()
        assertEquals(texts.size, texts.toSet().size)
        assertTrue(texts.size in 25..59, "a live text has no resend: ${texts.size} of 60")
        for (p in sim.phones) assertEquals(sim.phones.map { it.id }.toSet() - p.id, p.got.map { it.sender }.toSet())
        assertEquals(0, sim.total { badSignatureDrops + malformedDrops })
        assertTrue(sim.air.lostWrites > 0 && sim.air.duplicatedWrites > 0)
    }

    @Test
    fun aPhoneWhoseOnlyLinkIsToAPhoneThatHearsTwoCopiesGetsEverything() = runTest {
        // 0, 1 and 2 are all linked; 3 is linked to 2 only. 2 often hears a text of 0 from 1 too: counting copies alone
        // would keep those from 3.
        val sim = BroadcastSim(this, 4, setOf(0 to 1, 0 to 2, 1 to 2, 2 to 3)).linked().announcing()
        sim.run(60_000)
        repeat(100) {
            sim[0].say("$it")
            sim.run(1_000)
        }
        assertEquals(List(100) { "$it" }, sim[3].texts())
    }

    @Test
    fun sixteenPhonesGetEverythingForAtMost60PercentOfAPlainFlood() =
        runTest(timeout = 5.minutes) {
            val circle = (0 until 16).flatMap { a -> (1..3).map { a to (a + it) % 16 } }.toSet()
            costOfSixteen("in a circle, fast air", circle, 5..40, 8)
        }

    // --- the directory on top (M3 step 3.4) ----------------------------------------------------------------

    @Test
    fun everyPhoneOfAChainSeesEveryOtherAtItsDistance() = runTest {
        val sim = BroadcastSim(this, 9, BroadcastSim.chain(9)).linked().announcing()
        sim.run(20_000)
        for (p in sim.phones) for (o in sim.phones) if (p !== o) {
            val relays = kotlin.math.abs(p.index - o.index) - 1
            assertEquals(
                if (relays == 0) Reachability.Nearby else Reachability.ViaHops(relays),
                p.sees(o),
                "${p.index} to ${o.index}",
            )
        }
    }

    @Test
    fun aPhoneThatWalksAlongTheChainAndAwayIsShownWhereItIs() = runTest {
        // 0 - 1 - 2 - 3; phone 4 starts next to 0, walks to 3, then leaves.
        val sim = BroadcastSim(this, 5, BroadcastSim.chain(4) + (0 to 4)).linked().announcing()
        sim.run(20_000)
        assertEquals(Reachability.Nearby, sim[0].sees(sim[4]))
        sim.setInRange(0, 4, false)
        sim.setInRange(3, 4, true)
        sim.linked()
        sim.run(60_000)
        assertEquals(Reachability.ViaHops(3), sim[0].sees(sim[4]))
        assertEquals(Reachability.ViaHops(3), sim[4].sees(sim[0]))
        assertEquals(Reachability.Nearby, sim[3].sees(sim[4]))
        sim.setInRange(3, 4, false)
        sim.run(MeshPeerDirectory.SILENT_MS + 20_000)
        for (i in 0..3) assertIs<Reachability.OutOfRange>(sim[i].sees(sim[4]), "phone $i")
        for (i in 0..3) assertIs<Reachability.OutOfRange>(sim[4].sees(sim[i]))
        assertEquals(Reachability.ViaHops(2), sim[0].sees(sim[3]), "the others stay")
    }

    @Test
    fun withLossNobodyInTheChainIsShownAsGone() = runTest {
        val sim = BroadcastSim(this, 8, BroadcastSim.chain(8), seed = 5).linked().announcing()
        sim.air.impairment = Impairment(loss = 0.05, duplicate = 0.05, reorder = 0.05, maxSegment = 2_048)
        sim.run(120_000)
        repeat(60) {
            sim.run(10_000)
            for (p in sim.phones) assertEquals(
                7,
                p.directory.reachability.value.values.count { it.isReachable },
                "phone ${p.index}",
            )
        }
    }
}

/** Sixteen phones, five minutes of a text each second and everyone's announces; all must arrive. */
@OptIn(ExperimentalCoroutinesApi::class)
internal fun TestScope.costOfSixteen(name: String, near: Set<Pair<Int, Int>>, delayMs: IntRange, writeDelayMs: Long) {
    val sim = BroadcastSim(this, 16, near, seed = 3).linked().announcing()
    sim.air.impairment = Impairment(maxSegment = 2_048, delayMs = delayMs, writeDelayMs = writeDelayMs)
    sim.run(60_000)
    val frames = sim.frames()
    val before = sim.phones.map { it.got.size }
    var texts = 0
    repeat(300) {
        sim.phones[it % 16].say("t$it")
        texts++
        sim.run(1_000)
    }
    val packets = texts + 16 * 300 / 15
    val flood = packets * (2 * near.size - 16 + 1)
    val share = (sim.frames() - frames).toDouble() / flood
    sim.run(5_000)
    println("16 nodes, $name: ${sim.frames() - frames} writes, plain flood $flood, ${(share * 1000).toInt() / 10.0} %")
    sim.phones.forEachIndexed { i, p ->
        assertEquals((0 until 300).filter { it % 16 != i }.map { "t$it" }.toSet(), p.texts().toSet(), "$name: phone $i")
        val heard =
            p.got
                .drop(before[i])
                .filterIsInstance<ReceivedBroadcast.AnnounceReceived>()
                .groupingBy { it.sender }
                .eachCount()
        assertEquals(15, heard.size)
        assertTrue(heard.values.all { it in 20..21 }, "$name: every announce at phone $i: $heard")
    }
    assertTrue(share <= 0.6, "$name: $share")
}
