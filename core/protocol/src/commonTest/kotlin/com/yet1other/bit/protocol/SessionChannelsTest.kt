@file:OptIn(ExperimentalCoroutinesApi::class, InternalCoroutinesApi::class)

package com.yet1other.bit.protocol

import com.yet1other.bit.mesh.Reachability
import com.yet1other.bit.mesh.wire.PacketType
import com.yet1other.bit.transport.LinkId
import com.yet1other.bit.transport.PeerId
import kotlin.coroutines.CoroutineContext
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Delay
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.InternalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.Runnable
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

/** Runs nothing while [paused]; then everything in the order it came. The owner is behind, the world goes on. */
internal class PausingDispatcher(private val test: TestDispatcher) : CoroutineDispatcher(), Delay by (test as Delay) {
    private val waiting = ArrayDeque<Pair<CoroutineContext, Runnable>>()
    var paused = false

    override fun dispatch(context: CoroutineContext, block: Runnable) {
        if (paused) waiting += context to block else test.dispatch(context, block)
    }

    fun runAllButFirst() {
        while (waiting.size > 1) waiting.removeLast().second.run()
    }

    fun resume() {
        paused = false
        while (waiting.isNotEmpty()) waiting.removeFirst().let { (context, block) -> test.dispatch(context, block) }
    }
}

/** What each queue of [SessionManager] does when it is full: the table in its KDoc. */
class SessionChannelsTest {

    /** Nobody: a send to it changes nothing. */
    private val nobody = PeerId(77)

    /** A's owner stands still until `pause.resume()`; both know each other over hops only. */
    private fun TestScope.behind(linked: Boolean = false): Pair<SessionPair, PausingDispatcher> {
        val pause = PausingDispatcher(StandardTestDispatcher(testScheduler))
        val pair =
            sessionPair(linked = linked, contextA = pause) { ma, _ -> ma.heardOf(nobody, Reachability.OutOfRange(0)) }
        runCurrent()
        return pair to pause
    }

    /** Until A takes no more. Every caller waits for its answer. */
    private fun TestScope.fill(a: SessionManager): List<Deferred<SessionSendResult>> = buildList {
        do {
            add(backgroundScope.async(start = CoroutineStart.UNDISPATCHED) { a.send(nobody, byteArrayOf(1)) })
        } while (!last().isCompleted)
        assertEquals(SessionSendResult.Backpressure, last().getCompleted())
    }

    private suspend fun TestScope.establish(p: SessionPair) {
        p.a.send(p.mb.self, byteArrayOf(1))
        runCurrent()
        assertEquals(setOf(p.mb.self), p.a.established.value)
    }

    @Test
    fun aTimerIsNotLostInAFullQueue() = runTest {
        val (p, pause) = behind()
        p.ma.drop = { _, _ -> true }
        p.a.send(p.mb.self, byteArrayOf(1))
        runCurrent()
        assertEquals(1, p.ma.handshakes(1).size)

        pause.paused = true
        advanceTimeBy(SessionManager.MESSAGE_1_REPEATS_MS.first() + 1) // the timer fires before the queue is read again
        fill(p.a)
        pause.resume()
        runCurrent()

        assertEquals(2, p.ma.handshakes(1).size, "message 1 went again")
    }

    @Test
    fun aDoubtIsNotLostInAFullQueue() = runTest {
        val (p, pause) = behind()
        establish(p)
        advanceTimeBy(SessionManager.HEARD_LATELY_MS + 1)
        runCurrent()
        val before = p.a.counters.value.handshakesStarted

        pause.paused = true
        fill(p.a)
        p.a.doubt(p.mb.self)
        pause.resume()
        runCurrent()

        assertEquals(before + 1, p.a.counters.value.handshakesStarted)
        assertEquals(0, p.a.counters.value.doubtsDropped)
    }

    @Test
    fun doubtsArePerPeerAndPastTheBoundCounted() = runTest {
        val (p, pause) = behind()
        pause.paused = true
        repeat(3) { for (n in 1L..SessionManager.MAX_DOUBTS) p.a.doubt(PeerId(1_000 + n)) }
        assertEquals(0, p.a.counters.value.doubtsDropped)
        p.a.doubt(PeerId(1))
        assertEquals(1, p.a.counters.value.doubtsDropped)

        pause.resume()
        runCurrent()
        p.a.doubt(PeerId(1))
        assertEquals(1, p.a.counters.value.doubtsDropped, "there is room again")
    }

    /** Only the last one matters: a lost one would leave the peer without a session for as long as nothing changes. */
    @Test
    fun theNewestLinksAreNotLostInAFullQueue() = runTest {
        val (p, pause) = behind()
        pause.paused = true
        fill(p.a)
        p.ma.links.value = mapOf(p.mb.self to LinkId(1))
        pause.runAllButFirst() // all but the owner, which has the oldest place
        pause.resume()
        runCurrent()
        advanceTimeBy(SessionManager.FALLBACK_MS + 1)
        runCurrent()

        assertEquals(1, p.a.counters.value.handshakesStarted, "over hops nothing starts by itself, on a link it does")
    }

    /** No hop ack goes for it, so the sender sends it again. */
    @Test
    fun aPacketForAFullQueueIsDroppedAndCounted() = runTest {
        val (p, pause) = behind()
        establish(p)
        val got = mutableListOf<String>()
        backgroundScope.launch { p.a.received.collect { got += it.inner.decodeToString() } }
        runCurrent()
        val acked = p.ma.acked.size

        pause.paused = true
        p.b.send(p.ma.self, "lost".encodeToByteArray())
        runCurrent()
        fill(p.a)
        pause.resume()
        runCurrent()
        assertEquals(emptyList(), got)
        assertEquals(1, p.a.counters.value.packetsDropped)
        assertEquals(acked, p.ma.acked.size)

        p.b.send(p.ma.self, "again".encodeToByteArray())
        runCurrent()
        assertEquals(listOf("again"), got)
        assertEquals(acked + 1, p.ma.acked.size)
    }

    /** The sender counts a hop ack as "it has the packet": only what the inbox really gets may have one. */
    @Test
    fun aPayloadTheInboxHasNoRoomForIsNotAcked() = runTest {
        val (p, _) = behind()
        establish(p)
        val slow = CompletableDeferred<Unit>()
        val got = mutableListOf<Int>()
        backgroundScope.launch {
            p.a.received.collect {
                got += it.inner[0].toInt() shl 8 or (it.inner[1].toInt() and 0xFF)
                slow.await()
            }
        }
        runCurrent()
        val acked = p.ma.acked.size

        repeat(300) {
            p.b.send(p.ma.self, byteArrayOf((it shr 8).toByte(), it.toByte()))
            runCurrent()
        }
        val refused = p.a.counters.value.payloadsRefused.toInt()
        assertTrue(refused in 1..299, "$refused")
        assertEquals(300 - refused, p.ma.acked.size - acked)

        slow.complete(Unit)
        runCurrent()
        assertEquals((0 until 300 - refused).toList(), got, "all that was acked, in order")
        p.b.send(p.ma.self, byteArrayOf(9, 9))
        runCurrent()
        assertEquals(9 shl 8 or 9, got.last())
    }

    /** The peer's row and its owed acks wait for this: a session that is never told leaves them for good. */
    @Test
    fun theNewestSessionOfAPeerIsToldHoweverSlowTheReader() = runTest {
        val (p, _) = behind(linked = true)
        advanceTimeBy(SessionManager.FALLBACK_MS + 1)
        val slow = CompletableDeferred<Unit>()
        val told = mutableListOf<Int>()
        backgroundScope.launch {
            p.a.peers.collect {
                told += it.epoch
                slow.await()
            }
        }
        runCurrent()
        repeat(70) {
            p.restartB()
            runCurrent()
            p.mb.links.value = emptyMap()
            runCurrent()
            p.mb.links.value = mapOf(p.ma.self to LinkId(1))
            advanceTimeBy(SessionManager.FALLBACK_MS + 1)
            runCurrent()
        }
        assertTrue(p.a.counters.value.handshakesCompleted > 66, "more sessions than the buffer has places")

        slow.complete(Unit)
        runCurrent()

        assertEquals(p.a.establishedPeer(p.mb.self)?.epoch, told.last())
        assertEquals(0, p.a.counters.value.peersDropped)
    }

    /**
     * Everything at once with a full queue, and the mesh calls back from inside the owner. If the owner ever waited for
     * room in a queue that it empties itself, nothing here would end.
     */
    @Test
    fun theOwnerNeverWaitsForItself() = runTest {
        lateinit var a: SessionManager
        val (p, pause) = behind()
        a = p.a
        establish(p)
        p.ma.drop = { type, _ -> false.also { if (type == PacketType.NoiseTransport) a.doubt(p.mb.self) } }

        pause.paused = true
        val waiting = fill(a)
        repeat(200) {
            p.mb.sendDirected(p.ma.self, PacketType.NoiseTransport, ByteArray(200) { i -> (it + i).toByte() }, false)
        }
        p.ma.links.value = mapOf(p.mb.self to LinkId(1))
        pause.resume()
        runCurrent()

        assertTrue(waiting.all { it.isCompleted }, "every caller has its answer")
        assertEquals(1, a.counters.value.sendsRefused)
        assertIs<SessionSendResult.Sent>(a.send(p.mb.self, byteArrayOf(1)))
    }

    @Test
    fun aStopAnswersThoseWhoWait() = runTest {
        val job = Job(backgroundScope.coroutineContext[Job])
        val pause = PausingDispatcher(StandardTestDispatcher(testScheduler))
        val p =
            sessionPair(linked = false, contextA = pause + job) { ma, _ ->
                ma.heardOf(nobody, Reachability.OutOfRange(0))
            }
        runCurrent()
        pause.paused = true
        val before = backgroundScope.async(start = CoroutineStart.UNDISPATCHED) { p.a.send(nobody, byteArrayOf(1)) }
        val second = backgroundScope.async(start = CoroutineStart.UNDISPATCHED) { p.a.send(nobody, byteArrayOf(1)) }
        job.cancel()
        pause.resume()
        runCurrent()
        val after = backgroundScope.async { p.a.send(nobody, byteArrayOf(1)) }
        runCurrent()

        assertTrue(before.isCompleted && second.isCompleted && after.isCompleted)
    }
}
