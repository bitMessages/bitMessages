package com.yet1other.bit.transport.link

import com.yet1other.bit.common.call.CallLimits
import com.yet1other.bit.transport.Channel
import com.yet1other.bit.transport.LinkId
import com.yet1other.bit.transport.PeerId
import com.yet1other.bit.transport.SendResult
import com.yet1other.bit.transport.SpeechSendResult
import com.yet1other.bit.transport.TrafficClass
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest

/** Sound between two phones: its place in the queue of a link, and what stands still for it. */
@OptIn(ExperimentalCoroutinesApi::class)
class SpeechChannelTest {

    private class Pair(private val test: TestScope) {
        val air = PairAir(test.backgroundScope) { test.currentTime }
        val from = air.Phone(air.central, PeerId(1))
        val to = air.Phone(air.peripheral, PeerId(2))

        /** The numbers of the frames [to] got, in order. */
        val got = ArrayList<Int>()

        init {
            test.backgroundScope.launch {
                to.links.inbound.collect { got += (it.bytes[0].toInt() and 0xFF) or (it.bytes[1].toInt() shl 8) }
            }
            test.backgroundScope.launch {
                to.links.bulk.collect { got += (it.bytes[0].toInt() and 0xFF) or (it.bytes[1].toInt() shl 8) }
            }
            while (from.ready() == null || to.ready() == null) test.advanceTimeBy(10)
            test.advanceTimeBy(100)
        }

        val link = from.ready()!!

        fun speech(n: Int, talk: Long = TALK) = from.links.sendSpeech(link, talk, PairAir.frame(n, SPEECH_BYTES))

        fun mesh(n: Int, cls: TrafficClass = TrafficClass.Directed, size: Int = 60) =
            assertEquals(SendResult.Queued, from.links.send(link, Channel.Mesh, PairAir.frame(n, size), cls))
    }

    @Test
    fun aFourthPacketOfATalkDropsItsOldestAndLeavesOtherTalksAlone() = runTest {
        val pair = Pair(this)

        assertEquals(SpeechSendResult.Queued, pair.speech(50, talk = OTHER))
        val results = (1..5).map { pair.speech(it) }
        advanceTimeBy(500)

        assertEquals(List(3) { SpeechSendResult.Queued } + List(2) { SpeechSendResult.DroppedOldest }, results)
        assertEquals(listOf(50, 3, 4, 5), pair.got)
    }

    @Test
    fun soundGoesBeforeTexts() = runTest {
        val pair = Pair(this)

        pair.mesh(99) // the writer waits for it and takes it at once
        pair.mesh(100)
        pair.mesh(101, TrafficClass.Relay)
        pair.speech(1)
        pair.speech(2)
        advanceTimeBy(500)

        assertEquals(listOf(99, 1, 2, 100, 101), pair.got)
    }

    @Test
    fun aTextGoesBeforeTheSoundAfterOneSecond() = runTest {
        val pair = Pair(this)
        // The link is just as fast as the sound: nothing is ever left for the text.
        pair.air.central.writeMs = CallLimits.PACKET_MS.toLong()
        var n = 0
        val talk = backgroundScope.launch {
            while (true) {
                pair.speech(n++)
                delay(CallLimits.PACKET_MS.toLong() - 1)
            }
        }
        advanceTimeBy(300)

        pair.mesh(1_000)
        val before = currentTime
        advanceTimeBy(CallLimits.TEXT_WAITS_MS - 100)
        assertTrue(1_000 !in pair.got)
        while (1_000 !in pair.got) advanceTimeBy(10)

        assertTrue(currentTime - before < CallLimits.TEXT_WAITS_MS + 200, "after ${currentTime - before} ms")
        talk.cancel()
    }

    @Test
    fun filesWaitUntilTheSoundIsOver() = runTest {
        val pair = Pair(this)
        pair.to.links.grantBulk(pair.to.ready()!!, 10_000)
        advanceTimeBy(100)
        pair.speech(1)
        pair.from.links.sendBulk(pair.link, PairAir.frame(200, 900))
        pair.mesh(201, TrafficClass.RelayedParts)
        advanceTimeBy(CallLimits.SPEECH_QUIET_MS - 10)
        assertEquals(listOf(1, 201), pair.got)

        advanceTimeBy(1_000)

        assertEquals(listOf(1, 201, 200), pair.got)
    }

    @Test
    fun aLinkThatOnlyCarriesSoundStaysAlive() = runTest {
        val pair = Pair(this)

        repeat(2_000) {
            assertEquals(SpeechSendResult.Queued, pair.speech(it))
            advanceTimeBy(CallLimits.PACKET_MS.toLong())
        }

        assertEquals(pair.link, pair.from.ready())
        assertTrue(pair.got.size >= 1_999)
    }

    @Test
    fun withoutTheLinkNothingIsQueued() = runTest {
        val pair = Pair(this)

        val gone = LinkId(999)

        assertEquals(SpeechSendResult.LinkGone, pair.from.links.sendSpeech(gone, TALK, ByteArray(10)))
    }

    private companion object {
        const val TALK = 7L
        const val OTHER = 8L
        const val SPEECH_BYTES = 158
    }
}
