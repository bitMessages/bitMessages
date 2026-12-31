package com.yet1other.bit.mesh

import com.yet1other.bit.messaging.model.MessageId
import com.yet1other.bit.testing.Impairment
import com.yet1other.bit.testing.SimAir
import com.yet1other.bit.transport.radio.BleRadio
import com.yet1other.bit.transport.radio.RadioDeviceRef
import com.yet1other.bit.transport.radio.WriteResult
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

/**
 * A voice note in parts over relays, with the app's whole runtime, while others use the same links. The largest one is
 * 16 parts of 8 192 B = 128 KB, which is also the size planned for a photo, so these runs give its cost too.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class RelayedPartsSimTest {

    /** [parts] full parts: frames of 255 B, 32 of them in a part. */
    private fun content(parts: Int) =
        ByteArray(parts * 8_192) { i -> if (i % 256 == 0) -1 else (i * 7 + i / 256).toByte() }

    /** 5 kB/s each way on each link: 182 B in 36 ms. */
    private val slow = Impairment(delayMs = 30..60, maxSegment = 182, writeDelayMs = 36)

    /**
     * The same speed with one write per frame, so [loss] loses whole packets; a short frame takes as long as a full
     * one.
     */
    private fun lossy(loss: Double) = Impairment(loss = loss, delayMs = 30..60, maxSegment = 2_048, writeDelayMs = 200)

    /** One phone writes at a time: all of them together have the 5 kB/s. */
    private class OneAir(private val radio: BleRadio, private val air: Mutex) : BleRadio by radio {
        override suspend fun write(ref: RadioDeviceRef, segment: ByteArray): WriteResult = air.withLock {
            radio.write(ref, segment)
        }
    }

    /** All know of each other, and the first of [talk] has a session with the second. */
    private suspend fun TestScope.ready(phones: List<StackPhone>, vararg talk: Pair<StackPhone, StackPhone>) {
        await("all know of each other", 300_000) {
            phones.all { p -> phones.all { p === it || p.sees(it)?.isReachable == true } }
        }
        for ((from, to) in talk) from.send(to, "hi ${from.name}")
        await("sessions", 120_000) { talk.all { (from, _) -> from.status("hi ${from.name}") == "DELIVERED" } }
        advanceTimeBy(20_000)
    }

    private class Waits(val ms: List<Long>) {
        val p50
            get() = ms.sorted()[ms.size / 2]

        val max
            get() = ms.max()

        override fun toString() = "p50 $p50 ms, max $max ms (${ms.size})"
    }

    private class Run(val phones: List<StackPhone>, val doneMs: Long, val own: Waits, val others: Waits)

    /**
     * N0 sends 128 KB to the phone [hops] away. All the while it and a neighbor of the first relay (for one hop: of N0)
     * send that phone a text every [textEveryMs].
     */
    private suspend fun TestScope.cost(hops: Int, seed: Long, oneAir: Boolean = false, textEveryMs: Int = 2_000): Run {
        val air = SimAir(backgroundScope, seed) { currentTime }
        val shared = Mutex()
        val near = BroadcastSim.chain(hops + 1) + ((if (hops == 1) 0 else 1) to hops + 1)
        val phones = stackPhones(air, hops + 2, near, seed) { _, radio -> if (oneAir) OneAir(radio, shared) else radio }
        val (a, c, other) = listOf(phones[0], phones[hops], phones[hops + 1])
        ready(phones, a to c, other to c)
        air.impairment = slow

        val sentAt = HashMap<String, Long>()
        val start = currentTime
        val id = a.sendVoice(c, content(16))
        var done = 0L
        while (done == 0L && currentTime - start < 900_000) {
            for (p in listOf(a, other)) "${p.name} at $currentTime"
                .let {
                    sentAt[it] = currentTime
                    p.send(c, it)
                }
            repeat(textEveryMs / 100) {
                advanceTimeBy(100)
                runCurrent()
                c.watch()
                if (done == 0L && c.mediaState(id) == "COMPLETE") done = currentTime - start
            }
        }
        await("every text arrives", 300_000, 100) {
            c.watch()
            sentAt.keys.all { it in c.arrivedAt }
        }
        await("delivered", 120_000) { a.status("") == "DELIVERED" }
        assertContentEquals(content(16), c.mediaContent(id))
        assertEquals(1, c.runtime.diagnostics().inbox.mediaCompleted)
        val received = c.received()
        assertEquals(received.size, received.toSet().size, "each once")
        fun waits(p: StackPhone) =
            Waits(sentAt.filterKeys { it.startsWith(p.name) }.map { (text, at) -> c.arrivedAt.getValue(text) - at })
        return Run(phones, done, waits(a), waits(other)).also {
            val writes = phones.sumOf { p -> p.mesh.relayedFrames + p.mesh.packetsOut }
            println(
                "128 KB, $hops hops${if (oneAir) ", one air" else ""}: ${done / 1_000.0} s; own texts ${it.own}; others' ${it.others}; $writes frames",
            )
        }
    }

    @Test
    fun a128KBNoteGoesWholeOverOneToThreeHopsAt5KBPerSecondAndTextsPassIt() =
        runTest(timeout = 10.minutes) {
            for (hops in 1..3) {
                val run = cost(hops, seed = 71L + hops)
                assertTrue(run.doneMs in 25_000..60_000, "$hops hops: ${run.doneMs} ms")
                // Two links more for a text over three hops, each with a fragment of 200 ms before it.
                assertTrue(
                    run.own.max <= 1_500 && run.others.max <= 1_500,
                    "$hops hops: own ${run.own}, others ${run.others}",
                )
                assertEquals(
                    0,
                    run.phones.sumOf { it.mesh.relayQueueDrops + it.mesh.fragmentTimeouts + it.mesh.relayUnacked },
                )
            }
        }

    @Test
    fun textsReactionsReadsAndDeletesOfBothSidesGoWithANoteOverALossyRelay() =
        runTest(timeout = 10.minutes) {
            val air = SimAir(backgroundScope, 81) { currentTime }
            air.impairment = lossy(0.0) // the links take their segment size when they come up
            val phones = stackPhones(air, 3, BroadcastSim.chain(3), 81)
            val (a, _, c) = phones
            ready(phones, a to c, c to a)
            air.impairment = lossy(0.03)

            val note = a.sendVoice(c, content(12))
            val wrong = a.send(c, "wrong")
            await("the text is there", 60_000) { "wrong" in c.received() }
            a.delete(wrong)
            c.look(a)
            await("the note is whole", 900_000) { c.mediaState(note) == "COMPLETE" }
            c.react(note, "👍")
            a.react(note, "🎉")
            c.look(a)
            c.send(a, "heard")
            await("the reactions", 300_000) {
                a.reactions(c).sorted() == listOf("me:🎉", "peer:👍") &&
                    c.reactions(a).sorted() == listOf("me:👍", "peer:🎉")
            }
            await("read, answered, deleted, nothing open", 900_000) {
                a.status("") == "READ" &&
                    "heard" in a.received() &&
                    "wrong" !in c.received() &&
                    phones.all { it.runtime.diagnostics().openDeliveries == 0 }
            }
            assertContentEquals(content(12), c.mediaContent(note))
            assertEquals(12, c.runtime.diagnostics().inbox.partsStored)
            assertEquals(1, c.runtime.diagnostics().inbox.mediaCompleted)
            assertTrue(air.lostWrites > 5, "${air.lostWrites} lost")
            val received = c.received()
            assertEquals(received.size, received.toSet().size)
        }

    @Test
    fun theOutboxSendsTheRestWhenTheMiddlePhoneComesBack() =
        runTest(timeout = 10.minutes) {
            val air = SimAir(backgroundScope, 82) { currentTime }
            val phones = stackPhones(air, 3, BroadcastSim.chain(3), 82)
            val (a, b, c) = phones
            ready(phones, a to c)
            air.impairment = slow
            val note = a.sendVoice(c, content(16))
            await("some parts", 60_000, 100) { c.mediaParts(note) >= 4 }
            b.kill()
            a.send(c, "while it is away")
            advanceTimeBy(5 * 60_000)
            val before = c.mediaParts(note)
            assertTrue(before < 16)
            assertEquals("RECEIVING", c.mediaState(note))
            b.start()
            await("whole after the middle phone is back", 6 * 60_000) {
                c.mediaState(note) == "COMPLETE" && "while it is away" in c.received()
            }
            await("delivered", 120_000) { a.status("") == "DELIVERED" && a.runtime.diagnostics().openDeliveries == 0 }
            assertContentEquals(content(16), c.mediaContent(note))
            assertEquals(16, c.runtime.diagnostics().inbox.partsStored, "each part stored once")
            assertEquals(1, c.runtime.diagnostics().inbox.mediaCompleted)
        }

    @Test
    fun aNoteCrossesSevenHops() =
        runTest(timeout = 20.minutes) {
            val air = SimAir(backgroundScope, 83) { currentTime }
            val phones = stackPhones(air, 8, BroadcastSim.chain(8), 83)
            val (a, z) = phones.first() to phones.last()
            ready(phones, a to z)
            air.impairment = slow
            val start = currentTime
            val note = a.sendVoice(z, content(16))
            val text = a.send(z, "beside it")
            await("the text passes it", 5_000, 100) { "beside it" in z.received() }
            println("7 hops: a text beside the note after ${currentTime - start} ms")
            await("whole", 300_000) { z.mediaState(note) == "COMPLETE" }
            println("7 hops: 128 KB after ${currentTime - start} ms")
            z.react(text, "👍")
            z.look(a)
            await("read and reacted", 120_000) { a.status("") == "READ" && a.reactions(z) == listOf("peer:👍") }
            assertContentEquals(content(16), z.mediaContent(note))
            assertEquals(1, z.runtime.diagnostics().inbox.mediaCompleted)
        }

    /**
     * What ADR-020 lets a directed packet cost: it goes over every link, once each way at most, but not past a neighbor
     * of the recipient.
     */
    @Test
    fun aNoteInARoomOfSixteenArrivesForNoMoreThanAFlood() =
        runTest(timeout = 20.minutes) {
            val near = (0 until 16).flatMap { a -> (1..3).map { a to (a + it) % 16 } }.toSet()
            val air = SimAir(backgroundScope, 84) { currentTime }
            val phones = stackPhones(air, 16, near, 84, central = 8)
            val (a, z) = phones[0] to phones[8]
            ready(phones, a to z, phones[4] to phones[12])
            air.impairment = slow
            val sentBefore = phones.sumOf { it.mesh.relayedFrames }
            val start = currentTime
            val note: MessageId = a.sendVoice(z, content(12))
            val texts = List(10) { "beside $it" }
            val sentAt = texts.associateWith { text ->
                phones[4].send(phones[12], text)
                currentTime.also {
                    repeat(10) {
                        advanceTimeBy(100)
                        runCurrent()
                        phones[12].watch()
                    }
                }
            }
            await("the texts of two others", 60_000, 100) {
                phones[12].watch()
                texts.all { it in phones[12].arrivedAt }
            }
            await("whole", 600_000) { z.mediaState(note) == "COMPLETE" }
            val done = currentTime - start
            val frames = phones.sumOf { it.mesh.relayedFrames } - sentBefore
            val waits = Waits(texts.map { phones[12].arrivedAt.getValue(it) - sentAt.getValue(it) })
            println(
                "16 phones: 96 KB in $done ms, $frames relayed frames, others' texts $waits, queue drops ${phones.sumOf { it.mesh.relayQueueDrops }}, resends ${phones.sumOf { it.mesh.relayResends }}",
            )
            assertContentEquals(content(12), z.mediaContent(note))
            assertTrue(waits.max <= 3_000, "$waits")
        }

    /**
     * All phones share 5 kB/s: the relay cannot pass on as fast as it receives. Slow, but it ends, and others' texts go
     * on.
     */
    @Test
    fun oneAirForAllIsSlowerButTheNoteArrives() =
        runTest(timeout = 20.minutes) {
            for (hops in 1..3) cost(hops, seed = 71L + hops, oneAir = true, textEveryMs = 10_000)
        }
}
