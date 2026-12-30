package com.yet1other.bit.transport.link

import com.yet1other.bit.transport.BulkSendResult
import com.yet1other.bit.transport.Channel
import com.yet1other.bit.transport.InboundFrame
import com.yet1other.bit.transport.LinkId
import com.yet1other.bit.transport.PeerId
import com.yet1other.bit.transport.SendResult
import com.yet1other.bit.transport.TrafficClass
import com.yet1other.bit.transport.frame.Segments
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

/** Bulk frames between two phones: credit, window and their place behind everything else (ADR-049, ADR-022). */
@OptIn(ExperimentalCoroutinesApi::class)
class BulkChannelTest {

    /**
     * A phone that sends and one that receives, linked. [order]: every frame [to] got, of both flows, by its number.
     */
    private class Pair(private val test: TestScope, collectBulk: Boolean = true) {
        val air = PairAir(test.backgroundScope) { test.currentTime }
        val from = air.Phone(air.central, PeerId(1))
        val to = air.Phone(air.peripheral, PeerId(2))
        val link: LinkId
        val back: LinkId
        val order = ArrayList<Int>()
        val bulk = ArrayList<InboundFrame>()

        init {
            test.backgroundScope.launch { to.links.inbound.collect { order += number(it.bytes) } }
            if (collectBulk) {
                test.backgroundScope.launch {
                    to.links.bulk.collect {
                        bulk += it
                        order += number(it.bytes)
                    }
                }
            }
            while (from.ready() == null || to.ready() == null) test.advanceTimeBy(10)
            link = from.ready()!!
            back = to.ready()!!
            test.advanceTimeBy(100)
        }

        fun send(n: Int, size: Int = 1_000) = from.links.sendBulk(link, PairAir.frame(n, size))

        fun mesh(n: Int, cls: TrafficClass, size: Int = 60) =
            assertEquals(SendResult.Queued, from.links.send(link, Channel.Mesh, PairAir.frame(n, size), cls))

        /** Keeps the queue of [from] full with frames of [size] bytes, numbered from [first]. */
        fun stream(first: Int, size: Int) {
            var n = first
            fun fill() {
                while (from.links.sendBulk(link, PairAir.frame(n, size), ::fill) == BulkSendResult.Queued) n++
            }
            fill()
        }
    }

    @Test
    fun framesWaitForCreditAndTheQueueHoldsFour() = runTest {
        val pair = Pair(this)
        assertEquals(List(4) { BulkSendResult.Queued } + BulkSendResult.QueueFull, List(5) { pair.send(it) })
        assertEquals(BulkSendResult.TooLarge, pair.send(9, Segments.MAX_FRAME + 1), "told apart from a full queue")
        assertEquals(BulkSendResult.LinkGone, pair.from.links.sendBulk(LinkId(99), ByteArray(10)))
        assertFailsWith<IllegalArgumentException> { pair.from.links.sendBulk(pair.link, ByteArray(0)) }
        assertFailsWith<IllegalArgumentException> {
            pair.from.links.send(pair.link, Channel.Bulk, ByteArray(1), TrafficClass.Directed)
        }
        advanceTimeBy(5_000)
        assertEquals(emptyList(), pair.order, "nobody asked for them")

        assertTrue(pair.to.links.grantBulk(pair.back, 2_999))
        advanceTimeBy(5_000)
        assertEquals(listOf(0, 1), pair.order, "the third is one byte too long for the credit")

        assertTrue(pair.to.links.grantBulk(pair.back, 1))
        advanceTimeBy(5_000)
        assertEquals(listOf(0, 1, 2), pair.order)
        assertEquals(0, pair.to.links.bulkFramesOverCredit)
        assertTrue(pair.bulk.all { it.link == pair.back && it.channel == Channel.Bulk })
        assertEquals(BulkSendResult.Queued, pair.send(4))
        assertEquals(BulkSendResult.Queued, pair.send(5, Segments.MAX_FRAME))
    }

    @Test
    fun aGreedyGrantDoesNotGetMoreThanTheWindow() = runTest {
        val pair = Pair(this)
        pair.to.links.grantBulk(pair.back, 1_000_000)
        pair.stream(first = 0, size = 1_024)
        advanceTimeBy(15_000)
        assertEquals(16, pair.order.size, "16 KiB, then it waits for a credit")

        // Each new credit gives back as much as it adds.
        pair.to.links.grantBulk(pair.back, 1_024)
        advanceTimeBy(1_000)
        assertEquals(17, pair.order.size)
        pair.to.links.grantBulk(pair.back, 1_000_000)
        advanceTimeBy(5_000)
        assertEquals(17 + 16, pair.order.size)
        assertEquals((0 until 33).toList(), pair.order)
    }

    private fun isCredit(segment: ByteArray) =
        segment.size == 9 && segment[1].toInt() == Channel.Control.code && segment[4].toInt() == 0x03

    @Test
    fun aLostCreditIsHealedByTheNext() = runTest {
        val pair = Pair(this)
        repeat(3) { pair.send(it) }
        pair.air.peripheral.loses = ::isCredit
        pair.to.links.grantBulk(pair.back, 2_000)
        advanceTimeBy(1_000)
        assertEquals(emptyList(), pair.order)

        pair.air.peripheral.loses = { false }
        pair.to.links.grantBulk(pair.back, 1_000)
        advanceTimeBy(1_000)
        assertEquals(listOf(0, 1, 2), pair.order, "the total covers the lost one")
    }

    @Test
    fun theLastCreditGoesOutAgainOnAnIdleLink() = runTest {
        val pair = Pair(this)
        pair.send(0)
        pair.air.peripheral.loses = ::isCredit
        pair.to.links.grantBulk(pair.back, 1_000)
        advanceTimeBy(1_000)
        pair.air.peripheral.loses = { false }
        assertEquals(emptyList(), pair.order)
        advanceTimeBy(20_000)
        assertEquals(listOf(0), pair.order)
    }

    @Test
    fun grantsAreNeverLostToAFullControlQueue() = runTest {
        val pair = Pair(this)
        repeat(4) { pair.send(it) }
        repeat(40) { pair.to.links.sendHopAck(pair.back, listOf(it.toLong()), 0) } // the queue holds 16
        repeat(40) { pair.to.links.grantBulk(pair.back, 100) }
        advanceTimeBy(3_000)
        assertEquals(listOf(0, 1, 2, 3), pair.order)
    }

    @Test
    fun bulkGoesBehindEverythingElse() = runTest {
        val pair = Pair(this)
        pair.to.links.grantBulk(pair.back, 16_000)
        advanceTimeBy(1_000)
        repeat(3) { pair.send(it, 100) }
        repeat(3) { pair.mesh(10 + it, TrafficClass.RelayedParts) }
        pair.from.links.sendWhole(pair.link, List(3) { PairAir.frame(20 + it) }, awaitedPacketId = null) {}
        repeat(3) { pair.mesh(30 + it, TrafficClass.Relay) }
        repeat(3) { pair.mesh(40 + it, TrafficClass.Flooded) }
        repeat(3) { pair.mesh(50 + it, TrafficClass.Directed) }
        advanceTimeBy(3_000)
        assertEquals(18, pair.order.size)
        // The idle writer may have taken the first one before the others were there.
        assertEquals(listOf(1, 2), pair.order.takeLast(2), "${pair.order}")
        assertTrue(pair.order.indexOf(0) in listOf(0, 15), "${pair.order}")
    }

    @Test
    fun oneBulkFramePassesAfterEachFourKibOfRelayedTraffic() = runTest {
        for (cls in listOf(TrafficClass.Relay, TrafficClass.RelayedParts)) {
            val pair = Pair(this)
            pair.to.links.grantBulk(pair.back, 16_000)
            advanceTimeBy(1_000)
            // 1 024 B each: after every fourth one the relayed traffic has had its 4 KiB.
            repeat(17) { pair.mesh(100 + it, cls, 1_024) }
            advanceTimeBy(1) // the first is being written
            repeat(4) { pair.send(it, 100) }
            advanceTimeBy(5_000)
            val expected = (0 until 4).flatMap { n -> List(4) { 100 + 4 * n + it } + n } + 116
            assertEquals(expected, pair.order, "$cls")
        }
    }

    @Test
    fun theExceptionForRelayedTrafficDoesNotPassOurOwnParts() = runTest {
        val pair = Pair(this)
        pair.to.links.grantBulk(pair.back, 16_000)
        advanceTimeBy(1_000)
        repeat(20) { pair.mesh(100 + it, TrafficClass.RelayedParts, 1_024) }
        pair.from.links.sendWhole(pair.link, List(10) { PairAir.frame(200 + it, 1_024) }, awaitedPacketId = null) {}
        advanceTimeBy(1)
        pair.send(0, 100)
        advanceTimeBy(8_000)
        assertEquals(31, pair.order.size)
        assertTrue(pair.order.indexOf(209) < pair.order.indexOf(0), "ours first: ${pair.order}")
        assertTrue(
            pair.order.indexOf(0) < pair.order.indexOf(119),
            "then the file, before the rest of the relayed: ${pair.order}",
        )
    }

    @Test
    fun aTextWaitsForAtMostOneBulkFrame() = runTest {
        val pair = Pair(this)
        pair.to.links.grantBulk(pair.back, 1_000_000)
        pair.stream(first = 1_000, size = Segments.MAX_FRAME)
        // One frame of 2 KiB is 12 segments of 8 ms. Every phase of it.
        val oneFrame = 12 * 8L
        for (n in 0 until 12) {
            pair.to.links.grantBulk(pair.back, 16_384)
            advanceTimeBy(300 + n * 8L)
            val at = currentTime
            pair.mesh(n, TrafficClass.Directed)
            advanceTimeBy(oneFrame + 8 + pair.air.latencyMs + 1)
            assertTrue(n in pair.order, "text $n not there ${currentTime - at} ms after it was sent")
        }
        assertTrue(pair.bulk.size > 20, "the file went on: ${pair.bulk.size}")
    }

    @Test
    fun aCollectorOfBulkThatStandsStillHoldsUpNoText() = runTest {
        val pair = Pair(this, collectBulk = false)
        var taken = 0
        val slow = backgroundScope.launch {
            pair.to.links.bulk.collect {
                taken++
                awaitCancellation()
            }
        }
        pair.to.links.grantBulk(pair.back, 1_000_000)
        pair.stream(first = 1_000, size = 60)
        advanceTimeBy(5_000)
        assertEquals(1, taken)
        // Far more frames than the buffer of a shared flow, and texts both ways.
        repeat(50) {
            pair.mesh(it, TrafficClass.Directed)
            pair.to.links.send(pair.back, Channel.Mesh, PairAir.frame(it), TrafficClass.Directed)
        }
        advanceTimeBy(2_000)
        assertEquals((0 until 50).toList(), pair.order)
        assertEquals(50, pair.from.inbound.size)

        // What it did not take waits for the next collector, up to the credit.
        slow.cancel()
        runCurrent()
        var rest = 0
        backgroundScope.launch { pair.to.links.bulk.collect { rest++ } }
        runCurrent()
        assertEquals(BULK_CREDIT_WINDOW_BYTES / 60 - 1, rest)
    }

    @Test
    fun aClosingLinkSendsNoMoreBulk() = runTest {
        val pair = Pair(this)
        pair.air.latencyMs = 0 // the hang-up must not overtake what was written
        pair.to.links.grantBulk(pair.back, 1_000_000)
        advanceTimeBy(1_000)
        repeat(4) { pair.send(it) }
        pair.mesh(50, TrafficClass.Directed)
        pair.from.links.stop()
        advanceTimeBy(3_000)
        assertTrue(50 in pair.order, "our message is drained")
        assertTrue(pair.bulk.size <= 1, "at most the one being written: ${pair.order}")
        assertEquals(BulkSendResult.LinkGone, pair.send(9))
    }
}

private fun number(bytes: ByteArray) = (bytes[0].toInt() and 0xFF) or ((bytes[1].toInt() and 0xFF) shl 8)
