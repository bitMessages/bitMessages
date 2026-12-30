package com.yet1other.bit.transport.link

import com.yet1other.bit.transport.CapturedLog
import com.yet1other.bit.transport.Channel
import com.yet1other.bit.transport.LinkId
import com.yet1other.bit.transport.LinkUpEvent
import com.yet1other.bit.transport.LinkUpPhase
import com.yet1other.bit.transport.PeerId
import com.yet1other.bit.transport.SendResult
import com.yet1other.bit.transport.TrafficClass
import com.yet1other.bit.transport.frame.ControlFrame
import com.yet1other.bit.transport.frame.Segments
import com.yet1other.bit.transport.radio.RadioDeviceRef
import com.yet1other.bit.transport.radio.RadioEvent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runTest

/** ADR-031 end to end: two link managers on one simulated GATT connection ([PairAir]). */
@OptIn(ExperimentalCoroutinesApi::class)
class LinkLivenessTest {

    private class Pair(test: TestScope) {
        val air = PairAir(test.backgroundScope) { test.currentTime }
        lateinit var central: PairAir.Phone
        lateinit var peripheral: PairAir.Phone

        fun start(centralId: PeerId, peripheralId: PeerId) {
            central = air.Phone(air.central, centralId)
            peripheral = air.Phone(air.peripheral, peripheralId)
        }
    }

    /** Advances in 50 ms steps until [done] or [limitMs]; the time it held, or null. */
    private fun TestScope.waitFor(limitMs: Long, done: () -> Boolean): Long? {
        val end = currentTime + limitMs
        while (currentTime < end) {
            if (done()) return currentTime
            advanceTimeBy(50)
        }
        return null
    }

    private fun TestScope.linkedPair(configure: PairAir.() -> Unit = {}): Pair {
        val pair = Pair(this)
        pair.air.configure()
        pair.start(IPHONE, PIXEL)
        assertNotNull(
            waitFor(5_000) { pair.central.ready() != null && pair.peripheral.ready() != null },
            "no link at start",
        )
        return pair
    }

    // --- decision item 1: the forced V2 D6 (Pixel as peripheral, the iPhone sending) -------------------------

    @Test
    fun aForcedStuckReopenIsRecoveredByTheReopenSideAloneWithinTenSeconds() = runTest {
        val pair = linkedPair { peripheral.hold = PairAir.Hold.Retrack }
        val iphone = pair.central
        val pixel = pair.peripheral
        pixel.links.debugForceStuckReopen(true)
        iphone.sendEvery(300)
        advanceTimeBy(2_000)

        // The Pixel drops the link; its hang-up does not take (another GATT server holds the connection).
        val droppedAt = currentTime
        pixel.links.disconnectAll()
        val recovered =
            waitFor(60_000) {
                iphone.ready() != null && pixel.ready() != null && pixel.inbound.any { it.first > droppedAt + 100 }
            }

        // The Pixel loses every LINK_HELLO the iPhone answers from its reopen. Before ADR-031 the iPhone's reopened
        // link was Ready at once, its mesh frames kept the Pixel's links from ever taking a HELLO, and only the
        // 45 s silence of B2 (before that: nothing) ended it. Now the reopened link gets no proof, its 5 s hello
        // timeout ends it, and a fresh connection links in the normal way.
        val at = assertNotNull(recovered, "no recovery in 60 s after the drop")
        assertTrue(at - droppedAt < 10_000, "recovered ${at - droppedAt} ms after the drop")
        assertEquals(2, pair.air.connects, "not recovered through the iPhone's hello timeout and a fresh connection")
    }

    @Test
    fun aForcedRunLogsItsDropsAndNoIdleLineForTheRecoveringConnection() = runTest {
        val log = CapturedLog()
        log.capture {
            val pair = linkedPair { peripheral.hold = PairAir.Hold.Retrack }
            pair.peripheral.links.debugForceStuckReopen(true)
            pair.central.sendEvery(300)
            advanceTimeBy(2_000)
            pair.peripheral.links.disconnectAll()
            assertNotNull(
                waitFor(60_000) {
                    pair.air.connects == 2 && pair.central.ready() != null && pair.peripheral.ready() != null
                },
            )
            advanceTimeBy(5_000)
        }

        // Before (review R6, finding 1): the fresh connection's LINK_HELLO, taken with no mesh frame first, logged the
        // "armed, but no mesh frame came first" line, and the device-run script voided this valid forced run.
        assertTrue(log.lines.any { "debug: stuck reopen forced" in it }, "no forced drop: ${log.lines}")
        assertTrue(
            log.lines.none { "debug: stuck reopen armed, but no mesh frame came first" in it },
            "${log.lines.filter { "debug:" in it }}",
        )
    }

    // --- decision item 2: the roles inverted (a stuck Android central, an iPhone peripheral that reopens) -----

    @Test
    fun aStuckCentralAndAReopeningPeripheralRecoverAsOnTheRealRadio() = runTest {
        // Blue Falcon 3.8.1 reports Disconnected after our hang-up even when it cannot hang up (iOS: Unsupported),
        // and re-tracks the session on its next write: the radio's own PeripheralReady opens the new link.
        val pair = stuckCentralReopeningPeripheral(PairAir.Hold.Retrack)
        assertTrue(pair.peripheral.links.state.value.deadSessions.isEmpty(), "the fallback was used")
    }

    @Test
    fun aStuckCentralAndAReopeningPeripheralRecoverWithARadioThatReportsNothing() = runTest {
        // The fallback (decision item 2): our hang-up does nothing and the radio says nothing more, so only the
        // dead-session mark lets the central's next LINK_HELLO open a link.
        stuckCentralReopeningPeripheral(PairAir.Hold.Silent)
    }

    /**
     * A stuck Android central and an iPhone peripheral that reopens. [iphoneHold] is what the iPhone's radio does on
     * our hang-up. Returns the pair after the recovery.
     */
    private fun TestScope.stuckCentralReopeningPeripheral(iphoneHold: PairAir.Hold): Pair {
        val pair = linkedPair {
            central.hold = PairAir.Hold.Silent // the Android central's hang-up is held, and nothing says so
            peripheral.hold = iphoneHold
            peripheral.toldOfCentralDisconnect = false
        }
        val android = pair.central
        val iphone = pair.peripheral
        android.links.debugForceStuckReopen(true)
        iphone.sendEvery(20)
        advanceTimeBy(1_000)

        // The Android central's link ends while the connection stays; it reconnects over the same connection.
        val droppedAt = currentTime
        android.links.offer(LinkEvent.Disconnected(RadioDeviceRef.Remote("peripheral-address")))
        advanceTimeBy(4_000)
        assertNull(android.ready(), "the central is stuck: it lost the iPhone's HELLO from its reopen")
        val recovered =
            waitFor(60_000) {
                android.ready() != null &&
                    iphone.ready() != null &&
                    android.inbound.any { it.first > droppedAt + 4_000 }
            }

        // The iPhone's reopened link gets no proof, and its 5 s hello timeout ends it. The central's own hello
        // timeout and backoff bring a new LINK_HELLO over the same connection, which opens a new link on the iPhone
        // and is answered at once.
        val at = assertNotNull(recovered, "no recovery in 60 s after the drop")
        assertTrue(at - droppedAt < 15_000, "recovered ${at - droppedAt} ms after the drop")
        assertEquals(1, pair.air.connects, "recovered over the held connection")
        return pair
    }

    // --- false-close checks -----------------------------------------------------------------------------------

    /**
     * The iPhone peripheral is not told that the central left: the central reconnects, and its new LINK_HELLO reopens
     * the iPhone's link. Returns the iPhone's link-up events of that reopen (GattReady, Ready).
     */
    private fun TestScope.reopen(pair: Pair, afterReady: () -> Unit = {}): List<LinkUpEvent> {
        val ups = ArrayList<LinkUpEvent>()
        backgroundScope.launch { pair.peripheral.links.linkUps.collect { ups += it } }
        advanceTimeBy(1)
        ups.clear()
        val before = pair.peripheral.ready()
        val centralBefore = pair.central.ready()
        pair.central.links.disconnectAll()
        assertNotNull(
            waitFor(10_000) { pair.central.ready().let { it != null && it != centralBefore } },
            "the central did not link again",
        )
        afterReady()
        assertNotNull(waitFor(10_000) { pair.peripheral.ready().let { it != null && it != before } }, "no reopen: $ups")
        return ups.filter { it.link == pair.peripheral.ready() }
    }

    private fun TestScope.iosPair() = linkedPair { peripheral.toldOfCentralDisconnect = false }

    @Test
    fun aHealthyIdleReopenIsReadyWithinASecondAndStaysUp() = runTest {
        val pair = iosPair()

        val ups = reopen(pair)

        val gatt = ups.single { it.phase == LinkUpPhase.GattReady }.atMs
        val ready = ups.single { it.phase == LinkUpPhase.Ready }.atMs
        assertTrue(ready - gatt < 1_000, "Ready ${ready - gatt} ms after the reopen")
        val links = pair.central.ready() to pair.peripheral.ready()
        advanceTimeBy(60_000)
        assertEquals(links, pair.central.ready() to pair.peripheral.ready(), "a link closed in 60 s idle")
    }

    @Test
    fun aReopenWithTwoSecondsPerFrameStillGetsReady() = runTest {
        val pair = iosPair()
        pair.air.latencyMs = 2_000

        val ups = reopen(pair)

        val ready =
            ups.single { it.phase == LinkUpPhase.Ready }.atMs - ups.single { it.phase == LinkUpPhase.GattReady }.atMs
        assertTrue(ready < LinkTimeouts.HELLO_MS, "Ready $ready ms after the reopen")
        val links = pair.central.ready() to pair.peripheral.ready()
        advanceTimeBy(60_000)
        assertEquals(links, pair.central.ready() to pair.peripheral.ready(), "a link closed in 60 s")
    }

    @Test
    fun aBurstDuringAReopenLosesNothing() = runTest {
        val pair = iosPair()
        val central = pair.central
        var sent = 0

        reopen(pair) {
            // The central sends 100 frames the moment it is Ready again, while the iPhone's link waits for proof.
            backgroundScope.launch {
                val link: LinkId = central.ready()!!
                while (sent < 100) {
                    // Every tenth frame spans 4 segments of 182 bytes (review R5, finding 5).
                    val bytes = PairAir.frame(sent, size = if (sent % 10 == 9) 600 else 60)
                    if (central.links.send(link, Channel.Mesh, bytes, TrafficClass.Directed) == SendResult.Queued)
                        sent++
                    else delay(20)
                }
            }
        }
        val reopened = pair.peripheral.ready()
        advanceTimeBy(30_000)

        assertEquals(100, sent)
        val got = pair.peripheral.inbound.map { it.second }.filter { it.link == reopened }
        assertEquals(
            (0 until 100).toList(),
            got.map { (it.bytes[0].toInt() and 0xFF) or ((it.bytes[1].toInt() and 0xFF) shl 8) },
        )
        assertEquals(
            List(10) { 600 },
            got.filterIndexed { i, _ -> i % 10 == 9 }.map { it.bytes.size },
            "the long frames arrived whole",
        )
        assertEquals(reopened, pair.peripheral.ready(), "the reopened link closed")
    }

    @Test
    fun anIdleLinkStaysUpTenMinutesWithAndWithoutTenSecondsOfDelay() = runTest {
        for (latency in listOf(10L, 10_000L)) {
            val pair = linkedPair()
            pair.air.latencyMs = latency
            val links = pair.central.ready() to pair.peripheral.ready()

            advanceTimeBy(600_000)

            assertEquals(
                links,
                pair.central.ready() to pair.peripheral.ready(),
                "a link closed in 10 min idle, $latency ms delay",
            )
            assertEquals(1, pair.air.connects, "$latency ms delay")
        }
    }

    // --- review R5-6: one extra LINK_HELLO while traffic flows ------------------------------------------------

    /** A one-segment LINK_HELLO from [from] with a nonce no link of the pair used. */
    private fun extraHello(from: PeerId, nonce: Int): ByteArray {
        val hello =
            ControlFrame.Hello(1, 1, from, ByteArray(ControlFrame.NONCE_SIZE) { (0x70 + nonce).toByte() }, 0, 2048)
        return Segments.split(Channel.Control, ControlFrame.encode(hello), 182, 0).single()
    }

    private fun PairAir.Phone.readyEvents(test: TestScope): () -> Int {
        var n = 0
        test.backgroundScope.launch { links.linkUps.collect { if (it.phase == LinkUpPhase.Ready) n++ } }
        return { n }
    }

    /**
     * A linked pair with mesh frames every 100 ms both ways gets one or more extra LINK_HELLOs from [inject]. Each
     * side's answer is a new nonce on a link the other side counts as Ready: without damping the two sides reopen each
     * other for ever, each reopen proved at once by the other side's traffic (2 501 reopens per side in 90 s). Expects
     * a stable Ready pair within 10 s and at most 3 Ready events per side, for every phase of the HELLO in the 100 ms
     * traffic period (whether a frame of the other side is in flight decides how the exchange runs).
     */
    private fun TestScope.extraHelloUnderTraffic(
        configure: PairAir.() -> Unit = {},
        stableWithinMs: Long = 10_000,
        maxConnects: Int? = null,
        maxReady: Int = 3,
        inject: (Pair) -> Unit,
    ) {
        for (phase in 0L until 100L step 10L) extraHelloUnderTraffic(
            phase,
            configure,
            stableWithinMs,
            maxConnects,
            maxReady,
            inject,
        )
    }

    private fun TestScope.extraHelloUnderTraffic(
        phase: Long,
        configure: PairAir.() -> Unit,
        stableWithinMs: Long,
        maxConnects: Int?,
        maxReady: Int,
        inject: (Pair) -> Unit,
    ) {
        val pair = linkedPair(configure)
        pair.central.sendEvery(100)
        pair.peripheral.sendEvery(100)
        advanceTimeBy(1_000 + phase)
        val centralReady = pair.central.readyEvents(this)
        val peripheralReady = pair.peripheral.readyEvents(this)
        advanceTimeBy(1)

        val injectedAt = currentTime
        inject(pair)
        var links: kotlin.Pair<LinkId?, LinkId?> = null to null
        var stableSince = currentTime
        val stable =
            waitFor(10_000) {
                val now = pair.central.ready() to pair.peripheral.ready()
                if (now != links) {
                    links = now
                    stableSince = currentTime
                }
                now.first != null && now.second != null && currentTime - stableSince >= 1_000
            }
        val ready = "phase $phase ms: Ready events central ${centralReady()}, peripheral ${peripheralReady()}"
        assertNotNull(stable, "no stable Ready pair within 10 s of the extra HELLO; $ready")
        advanceTimeBy(20_000)
        assertEquals(links, pair.central.ready() to pair.peripheral.ready(), "the pair changed again; $ready")
        assertTrue(
            centralReady() <= maxReady && peripheralReady() <= maxReady,
            "more than $maxReady Ready events per side; $ready",
        )
        assertTrue(
            stableSince - injectedAt <= stableWithinMs,
            "stable ${stableSince - injectedAt} ms after the HELLO; $ready",
        )
        maxConnects?.let { assertTrue(pair.air.connects <= it, "${pair.air.connects} connections; $ready") }
        val delivered = pair.peripheral.inbound.count { it.first > stableSince + 1_000 }
        assertTrue(delivered > 150, "traffic did not flow after the recovery: $delivered frames in 20 s")
        println(
            "R5-6 recovery: stable ${stableSince - injectedAt} ms after the HELLO, connections ${pair.air.connects}; $ready",
        )
        // The pair lives in backgroundScope: stop it, or every later phase also runs the earlier pairs (on iOS the
        // sweep then outran runTest's 60 s wall-clock limit).
        pair.central.links.stop()
        pair.peripheral.links.stop()
    }

    @Test
    fun anExtraHelloToThePeripheralUnderTrafficEndsInAStablePair() = runTest {
        extraHelloUnderTraffic { pair ->
            pair.air.peripheral.deliver(
                RadioEvent.SegmentReceived(RadioDeviceRef.Session("central-session"), extraHello(IPHONE, 1)),
            )
        }
    }

    @Test
    fun anExtraHelloToTheCentralUnderTrafficEndsInAStablePair() = runTest {
        extraHelloUnderTraffic { pair ->
            pair.air.central.deliver(
                RadioEvent.SegmentReceived(RadioDeviceRef.Remote("peripheral-address"), extraHello(PIXEL, 2)),
            )
        }
    }

    @Test
    fun crossingHellosOnAReconnectUnderTrafficEndInAStablePair() = runTest {
        // An iPhone peripheral is not told its central left: the central's reconnect and the peripheral's view of
        // the old link cross, so each side gets a new nonce at the same moment.
        extraHelloUnderTraffic({ peripheral.toldOfCentralDisconnect = false }) { pair ->
            pair.air.peripheral.deliver(
                RadioEvent.SegmentReceived(RadioDeviceRef.Session("central-session"), extraHello(IPHONE, 3)),
            )
            pair.air.central.deliver(
                RadioEvent.SegmentReceived(RadioDeviceRef.Remote("peripheral-address"), extraHello(PIXEL, 4)),
            )
        }
    }

    /**
     * Review R5-7: an iPhone peripheral is not told that the central left after a damped end, so its own damping window
     * is still open when the central's fresh LINK_HELLO comes, and it damps that once too. The central then waits out
     * its 5 s hello timeout and a backoff. Accepted for M2 (ADR-031): bounded at 8 s and 3 connections.
     */
    private fun TestScope.iosPeripheralAfterADampedEnd(hold: PairAir.Hold, intoPeripheral: Boolean) =
        extraHelloUnderTraffic(
            configure = {
                peripheral.toldOfCentralDisconnect = false
                peripheral.hold = hold
            },
            stableWithinMs = 8_000,
            maxConnects = 3,
            maxReady = 99, // R5-7 bounds time and connections; the Ready events are printed
        ) { pair ->
            if (intoPeripheral) {
                pair.air.peripheral.deliver(
                    RadioEvent.SegmentReceived(RadioDeviceRef.Session("central-session"), extraHello(IPHONE, 5)),
                )
            } else {
                pair.air.central.deliver(
                    RadioEvent.SegmentReceived(RadioDeviceRef.Remote("peripheral-address"), extraHello(PIXEL, 6)),
                )
            }
        }

    @Test
    fun anIosPeripheralThatRetracksIsStableWithinEightSecondsOfADampedEnd() = runTest {
        iosPeripheralAfterADampedEnd(PairAir.Hold.Retrack, intoPeripheral = true)
        iosPeripheralAfterADampedEnd(PairAir.Hold.Retrack, intoPeripheral = false)
    }

    @Test
    fun anIosPeripheralWithASilentRadioIsStableWithinEightSecondsOfADampedEnd() = runTest {
        iosPeripheralAfterADampedEnd(PairAir.Hold.Silent, intoPeripheral = true)
        iosPeripheralAfterADampedEnd(PairAir.Hold.Silent, intoPeripheral = false)
    }

    @Test
    fun genuineReopensFiveSecondsApartAreEachAnsweredWithoutAHangUp() = runTest {
        // V2 D6's genuine reopens came 5-11 s apart: the damping window (2 s) must not end the second one.
        val pair = iosPair()
        pair.central.sendEvery(100)
        pair.peripheral.sendEvery(100)
        val first = reopen(pair)
        // The second reconnect takes longer than the first (its backoff is the second step), so 3.5 s here puts the
        // second reopen just over 5 s after the first: the near end of D6's 5-11 s.
        advanceTimeBy(3_500)
        val second = reopen(pair)

        val gap = second.first().atMs - first.first().atMs
        assertTrue(gap in 5_000..5_600, "the reopens came $gap ms apart")
        assertEquals(listOf(LinkUpPhase.GattReady, LinkUpPhase.Ready), first.map { it.phase })
        assertEquals(listOf(LinkUpPhase.GattReady, LinkUpPhase.Ready), second.map { it.phase }, "the second reopen")
        assertEquals(3, pair.air.connects, "one connection per reconnect of the central, none from a hang-up")
    }

    @Test
    fun theCloseLinkLineNamesTheLocalLinkId() = runTest {
        // Review R9, finding 1: a device run must show which of two links to a neighbor a duplicate close ended. The
        // local link id is a counter, never on the wire and not a device identifier (same `L<id>` as the timeline).
        val pair = linkedPair()
        val link = assertNotNull(pair.central.ready())
        val log = CapturedLog()
        log.capture {
            pair.central.links.stop()
            advanceTimeBy(1_000)
        }
        assertTrue(
            "close link: Shutdown on L${link.value}" in log.lines,
            "logged: ${log.lines.filter { "close link" in it }}",
        )
    }

    private companion object {
        val IPHONE = PeerId(0x1000_0000_0000_0001)
        val PIXEL = PeerId(0x7000_0000_0000_0002)
    }
}
