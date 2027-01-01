package com.yet1other.bit.transport.link

import com.yet1other.bit.common.bytes.Decoded
import com.yet1other.bit.common.state.MonotonicClock
import com.yet1other.bit.common.state.RandomBytes
import com.yet1other.bit.transport.AnnounceRequest
import com.yet1other.bit.transport.BulkSendResult
import com.yet1other.bit.transport.Channel
import com.yet1other.bit.transport.InboundFrame
import com.yet1other.bit.transport.LinkId
import com.yet1other.bit.transport.PeerId
import com.yet1other.bit.transport.SendResult
import com.yet1other.bit.transport.TrafficClass
import com.yet1other.bit.transport.frame.CloseReason
import com.yet1other.bit.transport.frame.ControlFrame
import com.yet1other.bit.transport.frame.SegmentReassembler
import com.yet1other.bit.transport.frame.Segments
import com.yet1other.bit.transport.radio.BleRadio
import com.yet1other.bit.transport.radio.RadioDeviceRef
import com.yet1other.bit.transport.radio.RadioEvent
import com.yet1other.bit.transport.radio.WriteResult
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel as KChannel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

/**
 * The link manager's reader (one per radio ref) over a radio the test scripts frame by frame. Its `disconnect` does
 * nothing, so a reader lives on until the test sends the radio's `Disconnected`.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class LinkReaderTest {

    private val remote = RadioDeviceRef.Remote("remote")
    private val session = RadioDeviceRef.Session("session")

    private class ScriptedRadio : BleRadio {
        val channel = KChannel<RadioEvent>(KChannel.UNLIMITED)
        override val events: Flow<RadioEvent> = channel.receiveAsFlow()

        override fun startScan() = Unit

        override fun stopScan() = Unit

        override fun startAdvertising() = Unit

        override fun stopAdvertising() = Unit

        override fun connect(ref: RadioDeviceRef.Remote) = Unit

        override fun disconnect(ref: RadioDeviceRef) = Unit

        /** Our writes, per ref, in order. Writes to a ref in [blocked] wait until it leaves the set. */
        val written = HashMap<RadioDeviceRef, MutableList<ByteArray>>()
        val blocked = MutableStateFlow(emptySet<RadioDeviceRef>())

        override suspend fun write(ref: RadioDeviceRef, segment: ByteArray): WriteResult {
            blocked.first { ref !in it }
            written.getOrPut(ref) { ArrayList() } += segment
            return WriteResult.Sent
        }
    }

    private class Phone(private val test: TestScope) {
        /** Test time when this phone started: [on] and [frames] count from it. */
        private val t0 = test.currentTime

        val radio = ScriptedRadio()
        private val seq = HashMap<RadioDeviceRef, Int>()
        val links =
            DefaultLinkManager(
                SELF,
                radio,
                test.backgroundScope,
                MonotonicClock { test.currentTime },
                RandomBytes { ByteArray(it) { 0x40 } },
            )
        val inbound = ArrayList<InboundFrame>()

        init {
            test.backgroundScope.launch { links.inbound.collect { inbound += it } }
            test.runCurrent()
            links.start()
            on(0, RadioEvent.AdapterChanged(true))
        }

        fun on(timeMs: Long, vararg events: RadioEvent) {
            test.advanceTimeBy(t0 + timeMs - test.currentTime)
            events.forEach { radio.channel.trySend(it) }
            test.runCurrent()
        }

        /** One frame of the neighbor on [ref], in segments of [maxSegment] bytes, numbered on from its last frame. */
        fun split(ref: RadioDeviceRef, frame: Pair<Channel, ByteArray>, maxSegment: Int): List<ByteArray> {
            val start = seq[ref] ?: 0
            return Segments.split(frame.first, frame.second, maxSegment, start).also {
                seq[ref] = (start + it.size) and 0x3F
            }
        }

        /** The neighbor's frames on [ref], back to back, at [timeMs]. */
        fun frames(timeMs: Long, ref: RadioDeviceRef, vararg frames: Pair<Channel, ByteArray>) =
            on(
                timeMs,
                *frames
                    .flatMap { (channel, bytes) ->
                        val start = seq[ref] ?: 0
                        Segments.split(channel, bytes, 100, start).also { seq[ref] = (start + it.size) and 0x3F }
                    }
                    .map { RadioEvent.SegmentReceived(ref, it) }
                    .toTypedArray(),
            )

        fun phase(ref: RadioDeviceRef) = links.state.value.linkFor(ref)?.phase

        fun link(ref: RadioDeviceRef) = links.state.value.linkFor(ref)?.id

        /** The frames we wrote to [ref], by kind: "hello", "keepalive", "close", "ack", "mesh". */
        fun sent(ref: RadioDeviceRef): List<String> {
            val reassembler = SegmentReassembler()
            return radio.written[ref]
                .orEmpty()
                .mapNotNull { reassembler.add(it) }
                .map { frame ->
                    if (frame.channel != Channel.Control) {
                        frame.channel.name.lowercase()
                    } else {
                        when ((ControlFrame.decode(frame.bytes) as Decoded.Ok).value) {
                            is ControlFrame.Hello -> "hello"
                            ControlFrame.KeepAlive -> "keepalive"
                            is ControlFrame.Close -> "close"
                            is ControlFrame.Ack -> "ack"
                            is ControlFrame.AnnounceRequest -> "announce request"
                            is ControlFrame.SpeechWant -> "speech want"
                            is ControlFrame.Credit ->
                                "credit ${(ControlFrame.decode(frame.bytes) as Decoded.Ok).value.let { (it as ControlFrame.Credit).totalBytes }}"
                        }
                    }
                }
        }
    }

    private fun hello(nonce: Int) =
        Channel.Control to
            ControlFrame.encode(
                ControlFrame.Hello(1, 1, NEIGHBOR, ByteArray(ControlFrame.NONCE_SIZE) { nonce.toByte() }, 0, 2048),
            )

    private fun mesh() = Channel.Mesh to ByteArray(40) { 7 }

    // --- review R4, finding 2 ---------------------------------------------------------------------------------

    @Test
    fun aNewLinkOnTheSameRefDoesNotWaitBehindAHelloAlreadyUsed() = runTest {
        val phone = Phone(this)
        phone.on(1_000, RadioEvent.PeripheralReady(session, 100))
        phone.frames(1_100, session, hello(1))
        phone.frames(1_200, session, mesh()) // traffic on the Ready link
        assertEquals(LinkPhase.Ready, phone.phase(session))

        // The link machine drops the link on its own: no radio Disconnected, so the reader stays.
        phone.links.offer(LinkEvent.Disconnected(session))
        phone.on(2_000)
        assertEquals(null, phone.phase(session))

        // A new link on the same ref; the neighbor still counts its old one Ready: a mesh frame, then its HELLO.
        phone.on(3_000, RadioEvent.PeripheralReady(session, 100))
        phone.frames(3_100, session, mesh(), hello(2))
        phone.on(4_100)

        // Before: the HELLO of the first link still counted, so the mesh frame waited 5 s with the new HELLO behind
        // it, and our hello timeout ended the new link first (the V2 D6 stall).
        assertEquals(LinkPhase.Ready, phone.phase(session), "no Ready link 1 s after the neighbor's HELLO")
    }

    // --- review R4, finding 3 ---------------------------------------------------------------------------------

    @Test
    fun framesBehindARefusedHelloDoNotWait() = runTest {
        val phone = Phone(this)
        // Our central link to the neighbor. We have the lower PeerId, so this link wins every duplicate tie-break.
        phone.on(0, RadioEvent.Discovered(remote))
        phone.on(100, RadioEvent.CentralConnected(remote), RadioEvent.CentralReady(remote, 100))
        phone.frames(200, remote, hello(1))
        assertEquals(LinkPhase.Ready, phone.phase(remote))

        // The neighbor connects to us as well: its HELLO loses the tie-break, and our side closes that link.
        phone.on(1_000, RadioEvent.PeripheralReady(session, 100))
        phone.frames(1_100, session, hello(2))
        assertEquals(null, phone.phase(session), "the duplicate link is closed")
        val unexpected = phone.links.state.value.unexpectedEvents

        // Its mesh frames and its LINK_CLOSE were already on the way.
        phone.frames(
            1_200,
            session,
            mesh(),
            mesh(),
            mesh(),
            Channel.Control to ControlFrame.encode(ControlFrame.Close(CloseReason.Duplicate)),
        )
        phone.on(2_200)

        // The LINK_CLOSE reaches the link machine (a close for a link already gone counts as unexpected). Before,
        // each mesh frame waited 5 s for a Ready that never came, so the LINK_CLOSE came 15 s late.
        assertEquals(
            unexpected + 1,
            phone.links.state.value.unexpectedEvents,
            "the LINK_CLOSE did not reach the link machine in 1 s",
        )
        assertEquals(LinkPhase.Ready, phone.phase(remote))
    }

    private fun keepAlive() = Channel.Control to ControlFrame.encode(ControlFrame.KeepAlive)

    private fun Phone.readyPeripheral(atMs: Long = 1_000) {
        on(atMs, RadioEvent.PeripheralReady(session, 100))
        frames(atMs + 100, session, hello(1))
        assertEquals(LinkPhase.Ready, phase(session))
    }

    // --- ADR-031, B1: one KEEPALIVE at Ready ------------------------------------------------------------------

    @Test
    fun oneKeepAliveGoesOutAtReadyBeforeTheFirstMeshFrameOnBothPaths() = runTest {
        val phone = Phone(this)
        phone.readyPeripheral()
        phone.links.send(phone.link(session)!!, Channel.Mesh, ByteArray(30), TrafficClass.Directed)
        phone.on(1_200)
        assertEquals(listOf("hello", "keepalive", "mesh"), phone.sent(session), "normal path")

        // The neighbor reopens; its KEEPALIVE proves it took our HELLO, and our link sends its own.
        phone.frames(2_000, session, hello(2), keepAlive())
        assertEquals(LinkPhase.Ready, phone.phase(session))
        phone.links.send(phone.link(session)!!, Channel.Mesh, ByteArray(30), TrafficClass.Directed)
        phone.on(2_100)
        assertEquals(
            listOf("hello", "keepalive", "mesh", "hello", "keepalive", "mesh"),
            phone.sent(session),
            "reopen path",
        )
    }

    @Test
    fun aChainOfReopensWithoutProofEndsWithinTenSeconds() = runTest {
        val phone = Phone(this)
        phone.on(0, RadioEvent.Discovered(remote))
        phone.on(100, RadioEvent.CentralConnected(remote), RadioEvent.CentralReady(remote, 100))
        phone.frames(200, remote, hello(1))
        assertEquals(LinkPhase.Ready, phone.phase(remote))

        // From 1 s on, a new LINK_HELLO every 4 s and nothing else: each opens yet another link on the neighbor's side.
        var lostAt: Long? = null
        var nonce = 2
        for (t in 1_000L..30_000L step 100L) {
            if ((t - 1_000L) % 4_000L == 0L) phone.frames(t, remote, hello(nonce++)) else phone.on(t)
            if (phone.phase(remote) == null) {
                lostAt = t
                break
            }
        }

        // Before: every new nonce restarted the 5 s wait, and the link stayed in Hello for as long as the HELLOs came.
        val at = assertNotNull(lostAt, "still waiting for proof 29 s after the first reopen")
        assertTrue(at - 1_000L <= 10_000L, "lost ${at - 1_000L} ms after the first reopen")
    }

    @Test
    fun aHopAckIsProofForAReopenedLinkToo() = runTest {
        val phone = Phone(this)
        phone.readyPeripheral()

        phone.frames(2_000, session, hello(2), Channel.Control to ControlFrame.encode(ControlFrame.Ack(1, listOf(42L))))

        assertEquals(
            LinkPhase.Ready,
            phone.phase(session),
            "a hop ack (it bypasses the link machine) did not count as proof",
        )
    }

    // --- ADR-033 §6-7: ANNOUNCE_REQUEST -----------------------------------------------------------------------

    @Test
    fun anAnnounceRequestSurfacesWithItsLink() = runTest {
        val phone = Phone(this)
        val requests = ArrayList<AnnounceRequest>()
        backgroundScope.launch { phone.links.announceRequests.collect { requests += it } }
        phone.readyPeripheral()

        phone.frames(2_000, session, Channel.Control to ControlFrame.encode(ControlFrame.AnnounceRequest(SELF)))

        assertEquals(listOf(AnnounceRequest(phone.link(session)!!, SELF)), requests)
    }

    @Test
    fun anAnnounceRequestIsProofForAReopenedLink() = runTest {
        val phone = Phone(this)
        phone.readyPeripheral()

        // Behind a reopening HELLO the link is not Ready yet when the request is read: the request is proof (as a
        // hop ack is) but is not surfaced; the asker's held message times out or a later request is answered.
        phone.frames(
            2_000,
            session,
            hello(2),
            Channel.Control to ControlFrame.encode(ControlFrame.AnnounceRequest(SELF)),
        )

        assertEquals(LinkPhase.Ready, phone.phase(session), "an announce request did not count as proof")
    }

    @Test
    fun anAnnounceRequestGoesOutOnAReadyLinkOnly() = runTest {
        val phone = Phone(this)
        assertEquals(SendResult.LinkGone, phone.links.sendAnnounceRequest(LinkId(99), NEIGHBOR))
        phone.readyPeripheral()

        assertEquals(SendResult.Queued, phone.links.sendAnnounceRequest(phone.link(session)!!, NEIGHBOR))
        phone.on(1_500)

        assertEquals("announce request", phone.sent(session).last())
    }

    // --- review R4 / ADR-031 decision item 4: a burst behind a reopening LINK_HELLO --------------------------

    @Test
    fun aBurstBehindAReopeningHelloIsDeliveredOnTheNewLink() = runTest {
        val phone = Phone(this)
        phone.readyPeripheral()
        val stale = phone.link(session)

        // The neighbor reopened and sends at once: its HELLO and 5 mesh frames arrive in one burst, before the link
        // machine has taken the HELLO. The first mesh frame is the proof the reopened link waits for.
        phone.frames(2_000, session, hello(2), mesh(), mesh(), mesh(), mesh(), mesh())
        phone.on(2_100)

        val fresh = phone.link(session)
        assertNotEquals(stale, fresh)
        assertEquals(LinkPhase.Ready, phone.phase(session), "the reopened link did not take the mesh frame as proof")
        assertEquals(List(5) { fresh }, phone.inbound.map { it.link }, "the burst, by link (the old link was $stale)")
    }

    // --- review R4 / ADR-031 decision item 4: the wait ends on a Closing link that stays Closing --------------

    @Test
    fun framesBehindARefusedHelloDoNotWaitWhileItsLinkStaysClosing() = runTest {
        val phone = Phone(this)
        phone.on(0, RadioEvent.Discovered(remote))
        phone.on(100, RadioEvent.CentralConnected(remote), RadioEvent.CentralReady(remote, 100))
        phone.frames(200, remote, hello(1))
        // Our writes to the neighbor's central hang, so the duplicate link we close never drains: it stays Closing.
        phone.radio.blocked.value = setOf(session)
        phone.on(1_000, RadioEvent.PeripheralReady(session, 100))
        phone.frames(1_100, session, hello(2))
        assertEquals(LinkPhase.Closing, phone.phase(session), "the duplicate link is Closing")
        val unexpected = phone.links.state.value.unexpectedEvents

        // Its mesh frames, its LINK_CLOSE and a LINK_HELLO of its next attempt were already on the way.
        val close = Channel.Control to ControlFrame.encode(ControlFrame.Close(CloseReason.Duplicate))
        phone.frames(1_200, session, mesh(), mesh(), mesh(), close, hello(3))
        phone.on(2_200)

        // The HELLO on a Closing link counts as unexpected: it reached the link machine, the LINK_CLOSE before it too.
        assertEquals(LinkPhase.Closing, phone.phase(session), "the link left Closing")
        assertEquals(
            unexpected + 1,
            phone.links.state.value.unexpectedEvents,
            "the frames behind the mesh frames did not reach the link machine in 1 s",
        )
    }

    // --- ADR-031, B2: LINK_HELLO does not count for the silence window ---------------------------------------

    @Test
    fun helloOnlyTrafficDoesNotKeepAReadyLinkAlive() = runTest {
        val phone = Phone(this)
        phone.readyPeripheral()
        // The neighbor sends its LINK_HELLO again every 5 s and nothing else (V2 D6: one per reconnect attempt).
        for (t in 6_100L..41_100L step 5_000L) phone.frames(t, session, hello(1))
        phone.on(46_000)
        assertEquals(LinkPhase.Ready, phone.phase(session))

        phone.on(46_200)

        assertNull(phone.phase(session), "no Silent 45 s after the last frame other than LINK_HELLO")
    }

    @Test
    fun helloOnlyTrafficDoesNotPutOffTheCloseOfALinkThatAwaitsAHopAck() = runTest {
        val phone = Phone(this)
        phone.readyPeripheral()
        assertEquals(
            SendResult.Queued,
            phone.links.sendAwaitingHopAck(phone.link(session)!!, ByteArray(40), packetId = 9),
        )
        for (at in 2_000L..11_000L step 3_000L) phone.frames(at, session, hello(1))
        phone.on(11_000)
        assertEquals(LinkPhase.Ready, phone.phase(session))
        phone.on(11_200)
        assertNull(phone.phase(session), "10 s after the write at 1.1 s")
    }

    @Test
    fun aHopAckThatAReplacedLinkWaitedForDoesNotEndTheNewLinkOnItsRef() = runTest {
        val phone = Phone(this)
        phone.readyPeripheral()
        val old = phone.link(session)!!
        phone.links.sendAwaitingHopAck(old, ByteArray(40), packetId = 9)
        phone.frames(6_000, session, hello(2), keepAlive())
        val fresh = phone.link(session)
        assertNotEquals(old, fresh)
        phone.on(45_000)
        assertEquals(LinkPhase.Ready, phone.phase(session), "39 s of silence, nothing outstanding on this link")
        assertEquals(fresh, phone.link(session))
    }

    @Test
    fun aKeepAliveMovesTheSilenceWindow() = runTest {
        val phone = Phone(this)
        phone.readyPeripheral()
        phone.frames(41_100, session, keepAlive())

        phone.on(86_000)
        assertEquals(LinkPhase.Ready, phone.phase(session), "Silent before 45 s after the KEEPALIVE")
        phone.on(86_200)
        assertNull(phone.phase(session), "no Silent 45 s after the KEEPALIVE")
    }

    @Test
    fun aLongMeshFrameTricklingInOverFiftySecondsIsNotSilence() = runTest {
        val phone = Phone(this)
        phone.readyPeripheral()
        val segments = phone.split(session, Channel.Mesh to ByteArray(2_000) { 3 }, 100)
        assertEquals(21, segments.size)

        segments.forEachIndexed { i, segment ->
            phone.on(2_000L + i * 2_500L, RadioEvent.SegmentReceived(session, segment))
        }
        phone.on(52_100)

        assertEquals(LinkPhase.Ready, phone.phase(session), "Silent while a long frame was arriving")
        assertEquals(1, phone.inbound.size)
    }

    // --- ADR-031, compatibility: a peer on an older build sends no KEEPALIVE at Ready ------------------------

    @Test
    fun anOldBuildPeerCostsAnIdleReopenOneReconnectAndABusyOneNothing() = runTest {
        val idle = Phone(this)
        idle.on(0, RadioEvent.Discovered(remote))
        idle.on(100, RadioEvent.CentralConnected(remote), RadioEvent.CentralReady(remote, 100))
        idle.frames(200, remote, hello(1))
        idle.frames(10_000, remote, hello(2)) // the old peer reopens, then has nothing to send
        idle.on(14_900)
        assertEquals(LinkPhase.Hello, idle.phase(remote))
        idle.on(15_100)
        assertNull(idle.phase(remote), "an idle reopen with an old peer ends in 5 s")
        assertTrue(idle.links.state.value.backoff.isNotEmpty(), "and reconnects after a backoff")

        val busy = Phone(this)
        busy.readyPeripheral()
        busy.frames(10_000, session, hello(2))
        busy.frames(10_050, session, mesh()) // its first mesh frame, 50 ms later
        assertEquals(LinkPhase.Ready, busy.phase(session), "a busy reopen with an old peer is Ready on its first frame")
        assertEquals(1, busy.inbound.size)
    }

    // --- ADR-031, decision item 1: the debug toggle ---------------------------------------------------------

    @Test
    fun theStuckReopenToggleLosesOnlyAHelloThatFollowsTheNeighborsMeshFrames() = runTest {
        for (enabled in listOf(false, true)) {
            val phone = Phone(this)
            phone.links.debugForceStuckReopen(enabled)
            phone.on(1_000, RadioEvent.PeripheralReady(session, 100))
            // The neighbor still counts an old link Ready: a mesh frame, then its HELLO from its reopen.
            phone.frames(1_100, session, mesh(), hello(1))
            phone.on(1_200)
            assertEquals(if (enabled) LinkPhase.Hello else LinkPhase.Ready, phone.phase(session), "toggle on: $enabled")
        }
        // A fresh connection (the HELLO first) links as usual with the toggle on.
        val phone = Phone(this)
        phone.links.debugForceStuckReopen(true)
        phone.readyPeripheral()
    }

    // --- ADR-031, decision item 2: a peripheral whose radio says nothing after the hang-up ------------------

    @Test
    fun aPeripheralLinkThatTimedOutIsOpenedAgainByTheConnectionsNextFrame() = runTest {
        val phone = Phone(this)
        phone.on(1_000, RadioEvent.PeripheralReady(session, 100))
        phone.on(6_100) // no HELLO: our hello timeout; the radio's hang-up does nothing and reports nothing
        assertNull(phone.phase(session))

        phone.frames(8_000, session, hello(1))

        assertEquals(LinkPhase.Ready, phone.phase(session), "the connection's next LINK_HELLO did not open a link")
        assertEquals(listOf("hello", "hello", "keepalive"), phone.sent(session))
    }

    // --- ADR-049: Bulk and its credit -------------------------------------------------------------------------

    private fun bulk(size: Int, n: Int = 0) = Channel.Bulk to ByteArray(size) { n.toByte() }

    private fun credit(total: Long) = Channel.Control to ControlFrame.encode(ControlFrame.Credit(total))

    private fun TestScope.bulkOf(phone: Phone) =
        ArrayList<InboundFrame>().also { got ->
            backgroundScope.launch { phone.links.bulk.collect { got += it } }
            runCurrent()
        }

    @Test
    fun bulkFramesBeyondTheGrantAreDroppedAndCountedAndTheLinkStays() = runTest {
        val phone = Phone(this)
        val got = bulkOf(phone)
        phone.readyPeripheral()
        phone.frames(1_200, session, bulk(10))
        assertEquals(0, got.size, "nothing was granted")
        assertTrue(phone.links.grantBulk(phone.link(session)!!, 100))

        phone.frames(1_300, session, bulk(60, 1), bulk(60, 2), bulk(0), bulk(40, 3), bulk(1, 4), mesh())

        assertEquals(listOf(1, 3), got.map { it.bytes[0].toInt() }, "to the last byte of the grant")
        assertEquals(4, phone.links.bulkFramesOverCredit)
        assertEquals(LinkPhase.Ready, phone.phase(session))
        assertEquals(1, phone.inbound.size, "Bulk frames are not in inbound")
    }

    @Test
    fun aReopenedLinkStartsBothCountersAtZero() = runTest {
        val phone = Phone(this)
        val got = bulkOf(phone)
        phone.readyPeripheral()
        val old = phone.link(session)!!
        phone.links.grantBulk(old, 1_000)
        phone.frames(1_200, session, credit(1_000), bulk(900))
        repeat(2) { phone.links.sendBulk(old, ByteArray(400)) }
        phone.on(1_300)
        assertEquals(listOf("hello", "keepalive", "credit 1000", "bulk", "bulk"), phone.sent(session))
        phone.radio.written.clear()

        // The last frames of the old session, then the new one in one go: a frame that nobody granted on the new link.
        phone.frames(2_000, session, bulk(50), hello(2), keepAlive(), bulk(50))
        val new = phone.link(session)!!
        assertNotEquals(old, new)
        assertEquals(listOf(old, old), got.map { it.link })
        assertEquals(1, phone.links.bulkFramesOverCredit, "the rest of the old grant is gone")
        assertEquals(BulkSendResult.LinkGone, phone.links.sendBulk(old, ByteArray(10)))
        assertEquals(false, phone.links.grantBulk(old, 10))

        // The rest of the old credit is gone as well.
        assertEquals(BulkSendResult.Queued, phone.links.sendBulk(new, ByteArray(100)))
        phone.on(2_100)
        assertEquals(listOf("hello", "keepalive"), phone.sent(session))
        assertTrue(phone.links.grantBulk(new, 70))
        phone.frames(2_200, session, credit(100), bulk(70))
        assertEquals(listOf("hello", "keepalive", "credit 70", "bulk"), phone.sent(session), "the totals start anew")
        assertEquals(new, got.last().link)
    }

    @Test
    fun aCreditOfTheOldSessionIsNotCountedAndOneBehindTheNewHelloIs() = runTest {
        val phone = Phone(this)
        phone.on(1_000, RadioEvent.PeripheralReady(session, 100))
        // The neighbor still counted an old link Ready. Its LINK_HELLO, LINK_KEEPALIVE and first credit come in one go.
        phone.frames(1_100, session, credit(5_000), hello(1), keepAlive(), credit(300))
        val link = phone.link(session)!!
        repeat(4) { phone.links.sendBulk(link, ByteArray(100)) }
        phone.on(1_200)
        assertEquals(listOf("hello", "keepalive", "bulk", "bulk", "bulk"), phone.sent(session))
    }

    @Test
    fun aCreditThatIsNotHigherThanTheLastOneChangesNothing() = runTest {
        val phone = Phone(this)
        phone.readyPeripheral()
        val link = phone.link(session)!!
        repeat(4) { phone.links.sendBulk(link, ByteArray(100)) }
        phone.frames(1_200, session, credit(200), credit(200), credit(200))
        assertEquals(2, phone.sent(session).count { it == "bulk" }, "a repeated one adds nothing")
        phone.frames(1_300, session, credit(500), credit(100), credit(0))
        phone.links.sendBulk(link, ByteArray(100))
        phone.on(1_400)
        assertEquals(5, phone.sent(session).count { it == "bulk" }, "a lower one takes nothing back")
    }

    @Test
    fun aCreditProvesAReopenedLinkAndIsCountedOnIt() = runTest {
        val phone = Phone(this)
        phone.readyPeripheral()
        phone.frames(2_000, session, hello(2), credit(100))
        assertEquals(LinkPhase.Ready, phone.phase(session))
        phone.links.sendBulk(phone.link(session)!!, ByteArray(100))
        phone.on(2_100)
        assertEquals("bulk", phone.sent(session).last())
    }

    @Test
    fun aCreditCountsForTheSilenceWindow() = runTest {
        val phone = Phone(this)
        phone.readyPeripheral()
        for (t in 21_000L..201_000L step 20_000L) phone.frames(t, session, credit(1))
        assertEquals(LinkPhase.Ready, phone.phase(session))
        phone.on(201_000 + 46_000)
        assertEquals(null, phone.phase(session))
    }

    @Test
    fun bulkFramesThatWaitForCreditDoNotPutTheKeepAliveOff() = runTest {
        val phone = Phone(this)
        phone.readyPeripheral()
        val link = phone.link(session)!!
        for (t in 6_000L..18_000L step 6_000L) {
            phone.on(t)
            phone.links.sendBulk(link, ByteArray(100))
        }
        phone.on(21_200)
        assertEquals(listOf("hello", "keepalive", "keepalive"), phone.sent(session))
    }

    @Test
    fun oneLinkWithoutCreditOrWithAStuckWriteDoesNotHoldUpTheOther() = runTest {
        val phone = Phone(this)
        val got = bulkOf(phone)
        val other = RadioDeviceRef.Session("other")
        val otherHello = ControlFrame.Hello(1, 1, PeerId(77), ByteArray(ControlFrame.NONCE_SIZE) { 9 }, 0, 2048)
        phone.readyPeripheral()
        phone.on(1_200, RadioEvent.PeripheralReady(other, 100))
        phone.frames(1_300, other, Channel.Control to ControlFrame.encode(otherHello))
        val a = phone.link(session)!!
        val b = phone.link(other)!!

        // Credit and grant of one link are nothing to the other.
        phone.links.grantBulk(b, 200)
        phone.frames(1_400, other, credit(200))
        repeat(2) { phone.links.sendBulk(a, ByteArray(100)) }
        repeat(2) { phone.links.sendBulk(b, ByteArray(100)) }
        phone.frames(1_500, session, bulk(100))
        phone.frames(1_600, other, bulk(100), bulk(100))
        assertEquals(listOf("hello", "keepalive"), phone.sent(session))
        assertEquals(listOf("hello", "keepalive", "credit 200", "bulk", "bulk"), phone.sent(other))
        assertEquals(listOf(b, b), got.map { it.link })

        // A write that does not end.
        phone.radio.blocked.value = setOf(session)
        phone.frames(1_700, session, credit(1_000))
        phone.frames(1_800, other, credit(300))
        assertEquals(BulkSendResult.Queued, phone.links.sendBulk(b, ByteArray(100)))
        phone.on(1_900)
        assertEquals(listOf("hello", "keepalive"), phone.sent(session))
        assertEquals(3, phone.sent(other).count { it == "bulk" })
    }

    private companion object {
        val SELF = PeerId(1)
        val NEIGHBOR = PeerId(2)
    }
}
