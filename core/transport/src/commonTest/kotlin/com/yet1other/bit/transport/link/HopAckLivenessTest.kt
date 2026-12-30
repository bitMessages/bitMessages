package com.yet1other.bit.transport.link

import com.yet1other.bit.transport.Channel
import com.yet1other.bit.transport.LinkId
import com.yet1other.bit.transport.PeerId
import com.yet1other.bit.transport.SendResult
import com.yet1other.bit.transport.TrafficClass
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest

/** §8.1: with a hop ack outstanding a link closes after 10 s without an inbound frame; every other link keeps 45 s. */
@OptIn(ExperimentalCoroutinesApi::class)
class HopAckLivenessTest {

    private class Pair(private val test: TestScope) {
        val air = PairAir(test.backgroundScope) { test.currentTime }
        val central = air.Phone(air.central, PeerId(1))
        val peripheral = air.Phone(air.peripheral, PeerId(2))

        fun run(ms: Long) = test.advanceTimeBy(ms)

        /** Advances in 10 ms steps until [done] holds; the time it did. */
        fun await(what: String, limitMs: Long, done: () -> Boolean): Long {
            val end = test.currentTime + limitMs
            while (test.currentTime < end) {
                if (done()) return test.currentTime
                test.advanceTimeBy(10)
            }
            throw AssertionError("not within $limitMs ms: $what")
        }

        fun linked() = await("linked", 20_000) { central.ready() != null && peripheral.ready() != null }

        /** Sends packet [n] on [from]'s link; the returned function gives the time its write ended, or null. */
        fun send(from: PairAir.Phone, n: Int, size: Int = 60): () -> Long? {
            var writtenAt: Long? = null
            val result =
                from.links.sendAwaitingHopAck(from.ready()!!, PairAir.frame(n, size), n.toLong()) {
                    writtenAt = test.currentTime
                }
            assertEquals(SendResult.Queued, result)
            return { writtenAt }
        }

        /** [by] acks every mesh frame it gets, [afterMs] later, by the number in it. */
        fun acks(by: PairAir.Phone, afterMs: Long = 50) {
            test.backgroundScope.launch {
                by.links.inbound.collect { frame ->
                    launch {
                        delay(afterMs)
                        by.links.sendHopAck(frame.link, listOf(number(frame.bytes).toLong()), epoch = 1)
                    }
                }
            }
        }
    }

    private fun TestScope.pair() = Pair(this).also { it.linked() }

    // --- a stalled link ----------------------------------------------------------------------------------------

    private fun TestScope.stalledLinkIsReplaced(sender: (Pair) -> PairAir.Phone, receiver: (Pair) -> PairAir.Phone) {
        val pair = pair()
        val (from, to) = sender(pair) to receiver(pair)
        pair.acks(to)
        val old = from.ready()!!
        pair.run(5_000)

        pair.air.stalled = true
        val written = pair.send(from, 1)
        val closedAt = pair.await("the stalled link closes", 15_000) { from.ready() != old }
        assertTrue(closedAt - written()!! in 9_900..10_050, "closed ${closedAt - written()!!} ms after the write")

        // The new connection works; the sender's delivery layer sends the packet again (ADR-028).
        pair.air.stalled = false
        pair.linked()
        assertNotEquals(old, from.ready())
        val again = from.ready()
        pair.send(from, 1)
        pair.run(60_000)
        assertEquals(1, to.inbound.size, "delivered once")
        assertEquals(again, from.ready(), "and the new link stays")
    }

    @Test
    fun aStalledLinkOfTheCentralClosesTenSecondsAfterTheWriteAndIsReplaced() = runTest {
        stalledLinkIsReplaced({ it.central }, { it.peripheral })
    }

    @Test
    fun aStalledLinkOfThePeripheralClosesTenSecondsAfterTheWriteAndIsReplaced() = runTest {
        stalledLinkIsReplaced({ it.peripheral }, { it.central })
    }

    @Test
    fun laterWritesDoNotPutOffTheClose() = runTest {
        val pair = pair()
        val old = pair.central.ready()!!
        pair.air.stalled = true
        val first = pair.send(pair.central, 1)
        repeat(3) {
            pair.run(3_000)
            pair.send(pair.central, 2 + it)
        }
        val closedAt = pair.await("the stalled link closes", 5_000) { pair.central.ready() != old }
        assertTrue(closedAt - first()!! <= 10_050, "counted from the oldest unacknowledged write")
    }

    // --- links that must stay ------------------------------------------------------------------------------------

    @Test
    fun theCountStartsAtTheEndOfAWriteThatWaitedForReadiness() = runTest {
        val pair = pair()
        val link = pair.central.ready()!!
        pair.air.central.writeMs = 10_400
        val written = pair.send(pair.central, 1)
        pair.await("written", 11_000) { written() != null }
        pair.run(9_000)
        assertEquals(link, pair.central.ready(), "19 s after queueing, 9 s after the write")

        pair.peripheral.links.sendHopAck(pair.peripheral.ready()!!, listOf(1), epoch = 1)
        pair.run(18_000)
        assertEquals(link, pair.central.ready(), "acked: an idle link again")
    }

    @Test
    fun aSlowFourKilobyteTransferIsWatchedFromItsLastFragmentOnly() = runTest {
        val pair = pair()
        val link = pair.central.ready()!!
        pair.air.central.writeMs = 500
        val started = currentTime
        // As the mesh sends five fragments: the neighbor acks them together once it has them all.
        (1..4).forEach { pair.central.links.send(link, Channel.Mesh, PairAir.frame(it, 1_024), TrafficClass.Directed) }
        val last = pair.send(pair.central, 5, size = 1_024)
        pair.await("all written", 30_000) { pair.peripheral.inbound.size == 5 && last() != null }
        assertTrue(currentTime - started > 12_000, "slower than the window, took ${currentTime - started} ms")
        assertEquals(link, pair.central.ready())

        pair.peripheral.links.sendHopAck(pair.peripheral.ready()!!, (1L..5L).toList(), epoch = 1)
        pair.run(15_000)
        assertEquals(link, pair.central.ready())
    }

    @Test
    fun aPeerThatIsSlowToAckButSendsFramesKeepsItsLink() = runTest {
        val pair = pair()
        val link = pair.central.ready()!!
        pair.send(pair.central, 1)
        repeat(5) {
            pair.run(8_000)
            pair.peripheral.links.send(
                pair.peripheral.ready()!!,
                Channel.Mesh,
                PairAir.frame(it),
                TrafficClass.Directed,
            )
        }
        pair.run(9_000)
        assertEquals(link, pair.central.ready(), "49 s without the ack, never 10 s without a frame")

        val closedAt = pair.await("then it falls silent", 2_000) { pair.central.ready() != link }
        assertTrue(closedAt > 0)
    }

    @Test
    fun anAckThatComesBeforeTheRadioReportsTheWriteEndsTheWait() = runTest {
        val pair = pair()
        pair.acks(pair.peripheral, afterMs = 1)
        val link = pair.central.ready()!!
        pair.run(1_000)
        pair.air.central.reportMs = 300
        pair.send(pair.central, 1)
        // The neighbor's next frame is its keepalive, 20 s after that ack.
        pair.run(19_000)
        assertEquals(link, pair.central.ready())
    }

    @Test
    fun anAckForALaterPacketEndsTheWaitForAnEarlierOne() = runTest {
        val pair = pair()
        val link = pair.central.ready()!!
        // Packet 1 is never acked (not opened, or its ack was dropped); its resend, packet 2, is.
        pair.send(pair.central, 1)
        pair.run(5_000)
        pair.send(pair.central, 2)
        pair.run(100)
        pair.peripheral.links.sendHopAck(pair.peripheral.ready()!!, listOf(2), epoch = 1)
        pair.run(18_000)
        assertEquals(link, pair.central.ready())
    }

    @Test
    fun framesThatWaitForASlowCollectorStillCount() = runTest {
        val pair = pair()
        val link = pair.central.ready()!!
        backgroundScope.launch { pair.central.links.inbound.collect { awaitCancellation() } }
        fun neighborSends(n: Int) =
            pair.peripheral.links.send(pair.peripheral.ready()!!, Channel.Mesh, PairAir.frame(n), TrafficClass.Directed)
        // More than the 256 frames the inbound flow holds: the central's reader now waits for the collector.
        repeat(300) {
            neighborSends(it)
            pair.run(10)
        }
        pair.send(pair.central, 1)
        repeat(15) {
            neighborSends(it)
            pair.run(1_000)
        }
        assertTrue(pair.central.inbound.size < 300, "the reader is held up")
        assertEquals(link, pair.central.ready())
    }

    @Test
    fun pastTheCapTheOldestStillCountsAndAnAckForTheNewestStillEndsTheWait() = runTest {
        val pair = pair()
        val link = pair.central.ready()!!
        fun sendMany() =
            repeat(300) {
                pair.send(pair.central, it)
                pair.run(20)
            }
        sendMany()
        pair.peripheral.links.sendHopAck(pair.peripheral.ready()!!, listOf(299), epoch = 1)
        pair.run(18_000)
        assertEquals(link, pair.central.ready(), "nothing outstanding")

        pair.air.stalled = true
        val from = currentTime
        sendMany()
        val closedAt = pair.await("the stalled link closes", 5_000) { pair.central.ready() != link }
        assertTrue(closedAt - from in 9_900..10_100, "closed ${closedAt - from} ms after the first write")
    }

    @Test
    fun aFrameThatExpectsNoAckLeavesTheFortyFiveSeconds() = runTest {
        val pair = pair()
        val link: LinkId = pair.central.ready()!!
        pair.run(1_000)
        pair.air.stalled = true
        pair.central.links.send(link, Channel.Mesh, PairAir.frame(1), TrafficClass.Broadcast)
        pair.run(40_000)
        assertEquals(link, pair.central.ready())
        assertNotNull(pair.await("the 45 s window", 6_000) { pair.central.ready() != link })
    }

    private companion object {
        fun number(frame: ByteArray) = (frame[0].toInt() and 0xFF) or ((frame[1].toInt() and 0xFF) shl 8)
    }
}
