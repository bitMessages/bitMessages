package com.yet1other.bit.transport.ble

import com.yet1other.bit.common.bytes.Decoded
import com.yet1other.bit.common.state.MonotonicClock
import com.yet1other.bit.common.state.RandomBytes
import com.yet1other.bit.transport.CapturedLog
import com.yet1other.bit.transport.Channel
import com.yet1other.bit.transport.InboundFrame
import com.yet1other.bit.transport.LinkUpEvent
import com.yet1other.bit.transport.LinkUpPhase
import com.yet1other.bit.transport.PeerId
import com.yet1other.bit.transport.TrafficClass
import com.yet1other.bit.transport.frame.ControlFrame
import com.yet1other.bit.transport.frame.SegmentReassembler
import com.yet1other.bit.transport.frame.Segments
import com.yet1other.bit.transport.link.DefaultLinkManager
import com.yet1other.bit.transport.radio.BleRadio
import com.yet1other.bit.transport.radio.RadioDeviceRef
import com.yet1other.bit.transport.radio.RadioEvent
import com.yet1other.bit.transport.radio.WriteResult
import dev.bluefalcon.core.BluetoothManagerState
import dev.bluefalcon.core.CharacteristicNotification
import dev.bluefalcon.peripheral.GattCharacteristicId
import dev.bluefalcon.peripheral.GattCharacteristicWriteRequest
import dev.bluefalcon.peripheral.GattServiceId
import dev.bluefalcon.peripheral.PeripheralManagerState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

/**
 * The relaunch of the V1 K runs (device results 2026-12-08), on BlueFalconRadio over a Blue Falcon 3.8.1 model. The
 * other phone's app is killed and started again 10 s later; it keeps its Bluetooth address.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class RelaunchRecoveryTest {

    private val txId = GattCharacteristicId(GattProfile.TX)

    // --- K3: we are the GATT server, the relaunched app is the central -----------------------------------

    @Test
    fun aCentralRelaunchedOnTheAddressOfAStrandedNotificationGetsOurHello() = runTest {
        val pixel = ServerPhone(this)
        val old = pixel.server.accept(ADDRESS)
        connectAsCentral(pixel.server, old)
        advanceTimeBy(500)
        assertEquals(1, pixel.links.links.value.size, "the old link is up")

        // Killed in the middle of our notifications: the last one is accepted and never reported sent.
        pixel.server.strand(old)
        advanceTimeBy(10_000)

        val relaunchedAt = currentTime
        val helloAt = relaunchedCentral(pixel.server)
        advanceTimeBy(30_000)

        // Before the fix: no LINK_HELLO on any reconnect from that address (K3: 25 s, until the address rotated).
        val at = assertNotNull(helloAt(), "the relaunched central never got our LINK_HELLO")
        assertTrue(at - relaunchedAt < 3_000, "our LINK_HELLO came ${at - relaunchedAt} ms after the relaunch")
        assertEquals(1, pixel.links.links.value.size, "our side of the new link is Ready")
        // One link per connection (old, stranded, new): none opened by a write that raced our hang-up.
        assertEquals(3, pixel.linkUps.count { it.phase == LinkUpPhase.GattReady }, "${pixel.linkUps}")
        assertEquals(2, pixel.linkUps.count { it.phase == LinkUpPhase.Ready }, "${pixel.linkUps}")
        assertEquals(1, pixel.server.stops, "one GATT server restart")
        assertEquals(PeripheralManagerState.Running, pixel.server.state.value, "advertising again")
    }

    @Test
    fun aRelaunchedCentralWithNothingStrandedNeedsNoServerRestart() = runTest {
        val pixel = ServerPhone(this)
        val old = pixel.server.accept(ADDRESS)
        connectAsCentral(pixel.server, old)
        advanceTimeBy(500)
        pixel.server.drop(old)
        advanceTimeBy(10_000)

        val relaunchedAt = currentTime
        val helloAt = relaunchedCentral(pixel.server)
        advanceTimeBy(10_000)

        val at = assertNotNull(helloAt())
        assertTrue(at - relaunchedAt < 1_000, "${at - relaunchedAt} ms")
        assertEquals(0, pixel.server.stops)
    }

    // --- K2b, K7, K8: we are the central, the killed app's phone still answers at its address ---------------

    @Test
    fun aConnectToAPhoneWhoseAppIsNotRunningIsReleasedAtOnce() = runTest {
        val phone = CentralPhone(this)
        phone.radio.connect(RadioDeviceRef.Remote(FakeEngine.REMOTE))
        advanceTimeBy(20_000)

        // Before the fix: held in GATT setup until the 15 s setup timeout.
        val (failedAt, _) = phone.events.first { it.second is RadioEvent.GattFailed }
        assertTrue(failedAt < 1_000, "setup failed after $failedAt ms")
        val (opened, closed) = phone.engine.connections.single()
        assertTrue(closed != null && closed - opened < 1_000, "connection held from $opened to $closed ms")
    }

    @Test
    fun aConnectToARunningAppStillComesUp() = runTest {
        val phone = CentralPhone(this)
        phone.engine.appRunning = true
        phone.radio.connect(RadioDeviceRef.Remote(FakeEngine.REMOTE))
        advanceTimeBy(5_000)

        assertTrue(phone.events.any { it.second is RadioEvent.CentralReady }, "${phone.events}")
        assertTrue(phone.events.none { it.second is RadioEvent.GattFailed }, "${phone.events}")
    }

    // --- review R2: the restart, the session tracking, and the other notify failures --------------------

    @Test
    fun theRestartHangsUpEveryOtherCentralSoItReconnects() = runTest {
        val pixel = ServerPhone(this)
        val other = pixel.server.accept(ADDRESS_2)
        connectAsCentral(pixel.server, other, peer = IPAD)
        val old = pixel.server.accept(ADDRESS)
        connectAsCentral(pixel.server, old, nonce = 9)
        advanceTimeBy(500)
        assertEquals(2, pixel.links.links.value.size)
        pixel.server.strand(old)
        advanceTimeBy(10_000)

        val relaunchedAt = currentTime
        relaunchedCentral(pixel.server)
        advanceTimeBy(1_500)

        // Before: stop() ends our sessions but not the connections, so the other central kept a dead Ready link
        // until its 45 s silence timeout.
        assertEquals(1, pixel.server.stops, "restarted ${currentTime - relaunchedAt} ms after the relaunch")
        assertFalse(other.connected, "the other central is still connected to the old server")
    }

    @Test
    fun aNewSessionInTheSameEmissionAsTheEndOfTheOldOneGetsItsOwnLink() = runTest {
        val pixel = ServerPhone(this)
        val first = pixel.server.accept(ADDRESS)
        connectAsCentral(pixel.server, first)
        advanceTimeBy(500)
        assertEquals(1, pixel.links.links.value.size)

        // One conflated update: the old session (still Active in Blue Falcon's eyes) out, the new one in.
        val second = pixel.server.pending(ADDRESS)
        pixel.server.replace(first, second)
        connectAsCentral(pixel.server, second, nonce = 2)
        advanceTimeBy(1_000)
        first.closed()
        advanceTimeBy(1_000)

        val ref = RadioDeviceRef.Session(ADDRESS)
        val own =
            pixel.radioEvents.filter {
                (it is RadioEvent.Disconnected && it.ref == ref) || (it is RadioEvent.PeripheralReady && it.ref == ref)
            }
        assertEquals(
            listOf("ready", "gone", "ready"),
            own.map { if (it is RadioEvent.Disconnected) "gone" else "ready" },
            "$own",
        )
        assertTrue(gotHello(second), "the new session got no LINK_HELLO")
        assertEquals(1, pixel.links.links.value.size)
    }

    @Test
    fun aWriteFromTheNewSessionBeforeTheListUpdateIsNotUndoneByTheOldSession() = runTest {
        val pixel = ServerPhone(this)
        val first = pixel.server.accept(ADDRESS)
        connectAsCentral(pixel.server, first)
        advanceTimeBy(500)
        val unexpectedBefore = pixel.links.state.value.unexpectedEvents

        // The new session's HELLO arrives while the old entry is still tracked, then the list update, then the
        // old session's own end.
        val second = pixel.server.pending(ADDRESS)
        connectAsCentral(pixel.server, second, nonce = 2)
        advanceTimeBy(200)
        pixel.server.replace(first, second)
        advanceTimeBy(200)
        first.closed()
        advanceTimeBy(25_000)

        assertTrue(gotHello(second), "the new session got no LINK_HELLO")
        assertEquals(1, pixel.links.links.value.size, "the new link is not Ready")
        // A keepalive after 20 s idle: the link writer still writes to the new session.
        assertTrue(second.received.size > 1, "nothing after the LINK_HELLO: ${second.received.size}")
        val ref = RadioDeviceRef.Session(ADDRESS)
        val last = pixel.radioEvents.indexOfLast { it is RadioEvent.PeripheralReady && it.ref == ref }
        assertTrue(
            pixel.radioEvents.drop(last).none { it is RadioEvent.Disconnected && it.ref == ref },
            "${pixel.radioEvents}",
        )
        assertEquals(unexpectedBefore, pixel.links.state.value.unexpectedEvents)
    }

    @Test
    fun anOtherNotifyFailureHangsUpWithoutARestart() = runTest {
        val pixel = ServerPhone(this)
        pixel.server.failNextNotify = IllegalStateException("gatt error")

        val startedAt = currentTime
        val helloAt = relaunchedCentral(pixel.server)
        advanceTimeBy(10_000)

        // Before: the session stayed up, the central waited out its 5 s hello timeout before it tried again.
        val at = assertNotNull(helloAt())
        assertTrue(at - startedAt < 3_000, "LINK_HELLO after ${at - startedAt} ms")
        assertEquals(0, pixel.server.stops)
    }

    @Test
    fun strandedLanesTogetherRestartOnceAndOnlyOncePerWindow() = runTest {
        val pixel = ServerPhone(this)
        val a = pixel.server.accept(ADDRESS)
        connectAsCentral(pixel.server, a)
        val b = pixel.server.accept(ADDRESS_2)
        connectAsCentral(pixel.server, b, nonce = 9, peer = IPAD)
        advanceTimeBy(500)
        pixel.server.strand(a)
        pixel.server.strand(b)
        advanceTimeBy(10_000)

        val relaunchedAt = currentTime
        val helloA = relaunchedCentral(pixel.server, ADDRESS)
        val helloB = relaunchedCentral(pixel.server, ADDRESS_2, IPAD)
        advanceTimeBy(1_000)
        assertEquals(1, pixel.server.stops, "two stuck lanes at once")

        // Blue Falcon reports the same failure for a live notification past its deadline: inside the window,
        // only that central is hung up.
        advanceTimeBy(relaunchedAt + 2_000 - currentTime)
        pixel.server.failNextNotify = strandedLaneFailure()
        val c = pixel.server.accept(ADDRESS_3)
        connectAsCentral(pixel.server, c, peer = PeerId(0x1000_0000_0000_0003))
        advanceTimeBy(500)
        assertFalse(c.connected, "the stuck central is still connected")
        assertEquals(1, pixel.server.stops, "a second restart inside the window")
        assertNotNull(helloA())
        assertNotNull(helloB())

        // After the window a stuck lane restarts the server again.
        advanceTimeBy(relaunchedAt + 12_000 - currentTime)
        pixel.server.failNextNotify = strandedLaneFailure()
        val d = pixel.server.accept(ADDRESS_4)
        connectAsCentral(pixel.server, d, peer = PeerId(0x1000_0000_0000_0004))
        advanceTimeBy(500)
        assertEquals(2, pixel.server.stops)
        assertEquals(PeripheralManagerState.Running, pixel.server.state.value)
    }

    @Test
    fun aFailedStopDuringTheRestartIsRetried() = runTest {
        val pixel = ServerPhone(this)
        val old = pixel.server.accept(ADDRESS)
        connectAsCentral(pixel.server, old)
        advanceTimeBy(500)
        pixel.server.strand(old)
        advanceTimeBy(10_000)

        pixel.server.failNextStop = true
        val helloAt = relaunchedCentral(pixel.server)
        advanceTimeBy(10_000)

        // Before: Blue Falcon stays Failed after a failed stop(), start() refuses, and nothing tried again.
        assertEquals(PeripheralManagerState.Running, pixel.server.state.value)
        assertEquals(2, pixel.server.stops)
        assertEquals(2, pixel.server.starts)
        assertNotNull(helloAt(), "the relaunched central never got our LINK_HELLO")
    }

    @Test
    fun aStuckLaneInsideTheWindowGetsOneRestartAtItsEnd() = runTest {
        val pixel = ServerPhone(this)
        val old = pixel.server.accept(ADDRESS)
        connectAsCentral(pixel.server, old)
        advanceTimeBy(500)
        pixel.server.strand(old)
        advanceTimeBy(10_000)
        val relaunchedAt = currentTime
        relaunchedCentral(pixel.server)
        advanceTimeBy(1_000)
        assertEquals(1, pixel.server.stops)

        // 2 s after the restart a central's lane is stuck; that central backs off 8 s before it tries again.
        advanceTimeBy(relaunchedAt + 2_000 - currentTime)
        pixel.server.failNextNotify = strandedLaneFailure()
        val stuck = pixel.server.accept(ADDRESS_3)
        connectAsCentral(pixel.server, stuck, peer = PeerId(0x1000_0000_0000_0003))
        advanceTimeBy(relaunchedAt + 9_500 - currentTime)
        assertFalse(stuck.connected)
        assertEquals(1, pixel.server.stops, "restarted inside the window")

        // Before: no restart until that central's next attempt hit the stuck lane again (after its backoff).
        advanceTimeBy(relaunchedAt + 11_000 - currentTime)
        assertEquals(2, pixel.server.stops, "no restart at the end of the window")
        assertEquals(PeripheralManagerState.Running, pixel.server.state.value)
    }

    // --- R3: a notify that cannot go out ends the connection, not only the link -------------------------------

    @Test
    fun aCentralThatWritesBeforeItSubscribesIsHungUp() = runTest {
        val pixel = ServerPhone(this)
        val session = pixel.server.accept(ADDRESS)
        connectAsCentral(pixel.server, session, subscribe = false)
        advanceTimeBy(2_000) // the HELLO write, then 1 s for a subscription that never comes

        // Before: our LINK_HELLO got Unsupported, the link was dropped and the session stayed up; a later
        // subscribe on it would not open a link again.
        assertFalse(session.connected, "the unsubscribed central is still connected")
        assertTrue(pixel.links.links.value.isEmpty())
    }

    @Test
    fun aNotifyBusyUntilTheRetriesRunOutHangsUp() = runTest {
        val clock = MonotonicClock { currentTime }
        val server = FakeServer()
        val engine = FakeEngine(backgroundScope, clock::nowMs).apply { peripherals.value = emptySet() }
        val radio = BlueFalconRadio(engine, server, backgroundScope, engineDiscoversOnConnect = true, clock = clock)
        val events = ArrayList<RadioEvent>()
        backgroundScope.launch { radio.events.collect { events += it } }
        radio.startAdvertising()
        advanceTimeBy(100)
        val session = server.accept(ADDRESS)
        session.subscriptions.value = setOf(txId)
        advanceTimeBy(100)
        assertTrue(events.any { it is RadioEvent.PeripheralReady }, "$events")

        // Busy with a readiness that never changes: the wait budget runs out (10.5 s, in virtual time).
        session.busy = true
        val result = radio.write(RadioDeviceRef.Session(ADDRESS), ByteArray(10))

        // Before: Failed("busy") with the session still up.
        assertEquals(WriteResult.Failed("busy"), result)
        advanceTimeBy(100)
        assertFalse(session.connected, "the congested central is still connected")
    }

    // --- R5: the link layer cancels a writer (a reopen drops the stale link's writer) --------------------------

    @Test
    fun aCentralWriteCancelledInFlightDoesNotHangUp() = runTest {
        val phone = CentralPhone(this)
        phone.engine.appRunning = true
        val ref = RadioDeviceRef.Remote(FakeEngine.REMOTE)
        phone.radio.connect(ref)
        advanceTimeBy(2_000)
        assertTrue(phone.events.any { it.second is RadioEvent.CentralReady }, "${phone.events}")
        phone.engine.writeInFlightMs = 30

        val writer = backgroundScope.launch { phone.radio.write(ref, ByteArray(10)) }
        advanceTimeBy(10) // the write is in flight
        writer.cancel()
        advanceTimeBy(1_000)

        // Before: runCatching turned the cancellation into Failed, and a failed write hangs the connection up.
        assertTrue(phone.events.none { it.second is RadioEvent.Disconnected }, "${phone.events}")
        assertEquals(null, phone.engine.connections.last().second, "the connection was hung up")
    }

    @Test
    fun aCentralWriteThatFailsWithACancelNotOursIsAFailedWrite() = runTest {
        val phone = CentralPhone(this)
        phone.engine.appRunning = true
        val ref = RadioDeviceRef.Remote(FakeEngine.REMOTE)
        phone.radio.connect(ref)
        advanceTimeBy(2_000)
        phone.engine.writeThrows = CancellationException("not ours")

        // Before the hardening: the exception left the writer, which died silently on a Ready link.
        assertEquals(WriteResult.Failed("CancellationException"), phone.radio.write(ref, ByteArray(10)))
    }

    // --- review R5-8: a reopen drops the old writer while its write is in flight ------------------------------

    // --- review R5-9: a notify that throws ends the connection too, not only the link ------------------------

    @Test
    fun aNotifyThatThrowsHangsUpSoTheCentralLinksAgain() = runTest {
        val pixel = ServerPhone(this)
        val session = pixel.server.accept(ADDRESS)
        connectAsCentral(pixel.server, session)
        advanceTimeBy(500)
        val first = assertNotNull(pixel.links.links.value.keys.singleOrNull(), "no link")
        session.notifyThrows = IllegalStateException("library error")
        pixel.links.send(first, Channel.Mesh, ByteArray(20), TrafficClass.Directed)
        advanceTimeBy(100)

        // The central as its link machine drives it: a hang-up makes it connect again and send its LINK_HELLO;
        // otherwise it still counts its link Ready and writes its next mesh frame on the old session.
        if (session.connected) {
            centralSends(pixel.server, session, Channel.Mesh, ByteArray(20) { 9 })
        } else {
            connectAsCentral(pixel.server, pixel.server.accept(ADDRESS), nonce = 2)
        }
        val start = currentTime
        while (currentTime < start + 2_000 && pixel.links.links.value.isEmpty()) advanceTimeBy(50)

        // Before: the writer ended our link but the connection stayed, so the central's frames found no link
        // until its 45 s silence check.
        assertFalse(session.connected, "not hung up")
        assertTrue(pixel.links.links.value.isNotEmpty(), "no new link within 2 s of the central's next write")
    }

    @Test
    fun aReopenWhileANotifyIsInFlightKeepsTheReopenedLink() = runTest {
        val pixel = ServerPhone(this)
        val session = pixel.server.accept(ADDRESS)
        connectAsCentral(pixel.server, session)
        advanceTimeBy(500)
        val first = assertNotNull(pixel.links.links.value.keys.singleOrNull(), "no link")
        session.notifyInFlightMs = 300
        pixel.links.send(first, Channel.Mesh, ByteArray(20), TrafficClass.Directed)
        advanceTimeBy(50) // our notify is in flight

        // The central reconnected (an iPhone peripheral is not told): its new LINK_HELLO reopens our link, which
        // drops the old writer in the middle of its notify; its KEEPALIVE is the proof.
        centralSends(pixel.server, session, Channel.Control, ControlFrame.encode(hello(IPHONE, nonce = 2)))
        advanceTimeBy(50)
        centralSends(pixel.server, session, Channel.Control, ControlFrame.encode(ControlFrame.KeepAlive))
        advanceTimeBy(1_000)

        // Before: the cancelled notify returned Failed, the dropped writer offered Disconnected for the session,
        // and that ended the reopened link.
        val reopened =
            assertNotNull(
                pixel.links.links.value.keys.singleOrNull(),
                "no link 1 s after the reopen: ${pixel.radioEvents}",
            )
        assertTrue(reopened != first)
        assertTrue(session.connected)
    }

    @Test
    fun aReopenWhileACentralWriteIsInFlightKeepsTheReopenedLink() = runTest {
        val pixel = CentralLinkPhone(this)
        pixel.engine.appRunning = true
        pixel.engine.advertise()
        advanceTimeBy(2_000)
        val first = assertNotNull(pixel.links.links.value.keys.singleOrNull(), "no link")
        pixel.engine.writeInFlightMs = 300
        pixel.links.send(first, Channel.Mesh, ByteArray(20), TrafficClass.Directed)
        advanceTimeBy(50) // our write is in flight

        val tx = FakeCharacteristic(GattProfile.TX) { null }
        suspend fun peerSends(frame: ByteArray) =
            Segments.split(Channel.Control, frame, 182, 0).forEach {
                pixel.engine.characteristicNotifications.emit(
                    CharacteristicNotification(FakeDevice(FakeEngine.REMOTE), tx, it),
                )
            }
        peerSends(ControlFrame.encode(hello(IPHONE, nonce = 8)))
        advanceTimeBy(50)
        peerSends(ControlFrame.encode(ControlFrame.KeepAlive))
        advanceTimeBy(1_000)

        // Before: the cancelled write returned Failed, the radio hung the connection up, and the dropped writer's
        // Disconnected ended the reopened link.
        val reopened = assertNotNull(pixel.links.links.value.keys.singleOrNull(), "no link 1 s after the reopen")
        assertTrue(reopened != first)
        assertEquals(1, pixel.engine.connections.size, "the connection was hung up")
    }

    // --- review R6, finding 6: an exception's text can carry the device address ------------------------------

    @Test
    fun aFailedCentralSetupLogsNoDeviceAddress() = runTest {
        for (thrown in listOf(false, true)) {
            val log = CapturedLog()
            log.capture {
                val phone = CentralPhone(this)
                phone.engine.appRunning = true
                phone.engine.subscriptionFailure = IllegalStateException("GATT error 133 for $MAC")
                phone.engine.subscriptionThrows = thrown
                phone.radio.connect(RadioDeviceRef.Remote(FakeEngine.REMOTE))
                advanceTimeBy(10_000)
                assertTrue(phone.events.any { it.second is RadioEvent.GattFailed }, "${phone.events}")
            }

            // Before: "retrying the subscription: subscription failed: IllegalStateException GATT error 133 for ..."
            // and "central setup failed: <the exception's text>".
            assertTrue(log.lines.any { "central setup failed" in it }, "${log.lines}")
            assertTrue(log.lines.none { MAC in it }, "thrown=$thrown: ${log.lines.filter { MAC in it }}")
        }
    }

    // --- R3 (V1 B4): the peer's LINK_HELLO comes before our central setup ends -------------------------------

    @Test
    fun aPeerHelloBeforeOurSetupEndsOpensTheLink() = runTest {
        val pixel = CentralLinkPhone(this)
        pixel.engine.appRunning = true
        pixel.engine.helloOnSubscribe = true
        pixel.engine.advertise()
        var readyAt: Long? = null
        while (currentTime < 10_000 && readyAt == null) {
            advanceTimeBy(50)
            if (pixel.links.links.value.isNotEmpty()) readyAt = currentTime
        }

        // Before: the reducer, still in GattSetup, dropped the hello as unexpected; the link waited out its 5 s
        // hello timeout and every reconnect did the same.
        val at = assertNotNull(readyAt, "no link: ${pixel.links.state.value.unexpectedEvents} unexpected events")
        assertTrue(at < 1_500, "Ready after $at ms")
        assertEquals(0L, pixel.links.state.value.unexpectedEvents)
    }

    @Test
    fun aSubscriptionThatLagsTheHelloWriteKeepsTheLink() = runTest {
        val pixel = ServerPhone(this)
        val session = pixel.server.accept(ADDRESS)
        connectAsCentral(pixel.server, session, subscribe = false)
        advanceTimeBy(200) // the subscription shows up 200 ms after the HELLO write (iOS after a quick reconnect)
        session.subscriptions.value = setOf(txId)
        advanceTimeBy(1_000)

        // Before: our LINK_HELLO got Unsupported once, and the link was dropped.
        assertTrue(gotHello(session), "no LINK_HELLO")
        assertTrue(session.connected)
        assertEquals(1, pixel.links.links.value.size)
    }

    @Test
    fun onIosASubscriptionAfterTheHangUpOpensANewLink() = runTest {
        val pixel = ServerPhone(this)
        pixel.server.canDisconnect = false
        val session = pixel.server.accept(ADDRESS)
        connectAsCentral(pixel.server, session, subscribe = false)
        advanceTimeBy(2_000) // no subscription within the wait: we hang up, which iOS cannot do
        assertTrue(session.connected)
        session.subscriptions.value = setOf(txId)
        advanceTimeBy(500)

        // Before: the hang-up dropped our entry and its watch, so the late subscription went unseen and the central
        // waited out its hello timeout.
        val ref = RadioDeviceRef.Session(ADDRESS)
        assertEquals(
            2,
            pixel.radioEvents.count { it is RadioEvent.PeripheralReady && it.ref == ref },
            "${pixel.radioEvents}",
        )
        assertTrue(gotHello(session), "no LINK_HELLO after the subscription")
    }

    @Test
    fun onIosOurHelloTimeoutKeepsWatchingTheSession() = runTest {
        val pixel = ServerPhone(this)
        pixel.server.canDisconnect = false
        val session = pixel.server.accept(ADDRESS)
        session.subscriptions.value = setOf(txId) // subscribed, but its LINK_HELLO never comes
        advanceTimeBy(7_000) // our 5 s hello timeout: we disconnect, which iOS cannot do
        assertTrue(session.connected)
        assertTrue(pixel.links.links.value.isEmpty())
        val before = session.received.size

        // The central subscribes again on the same session.
        session.subscriptions.value = emptySet()
        advanceTimeBy(100)
        session.subscriptions.value = setOf(txId)
        advanceTimeBy(500)

        // Before: disconnect(Session) dropped our entry and its watch, so the new subscription went unseen.
        val ref = RadioDeviceRef.Session(ADDRESS)
        assertEquals(
            2,
            pixel.radioEvents.count { it is RadioEvent.PeripheralReady && it.ref == ref },
            "${pixel.radioEvents}",
        )
        val reassembler = SegmentReassembler()
        val frame = session.received.drop(before).firstNotNullOfOrNull { reassembler.add(it) }
        assertTrue(
            frame != null &&
                ControlFrame.decode(frame.bytes).let { it is Decoded.Ok && it.value is ControlFrame.Hello },
            "no new LINK_HELLO",
        )
    }

    @Test
    fun aDeferredRestartIsSkippedWhileBluetoothIsOff() = runTest {
        val pixel = ServerPhone(this)
        val old = pixel.server.accept(ADDRESS)
        connectAsCentral(pixel.server, old)
        advanceTimeBy(500)
        pixel.server.strand(old)
        advanceTimeBy(10_000)
        val relaunchedAt = currentTime
        relaunchedCentral(pixel.server)
        advanceTimeBy(1_000)
        advanceTimeBy(relaunchedAt + 2_000 - currentTime)
        pixel.server.failNextNotify = strandedLaneFailure()
        val stuck = pixel.server.accept(ADDRESS_3)
        connectAsCentral(pixel.server, stuck, peer = PeerId(0x1000_0000_0000_0003))
        advanceTimeBy(1_000)
        pixel.engine.managerState.value = BluetoothManagerState.NotReady
        advanceTimeBy(relaunchedAt + 11_000 - currentTime)

        assertEquals(1, pixel.server.stops, "restarted with Bluetooth off")
    }

    // --- R3 review: a central's notifications and its CentralReady ------------------------------------------

    @Test
    fun aNotificationOfNoCentralConnectionIsNotEmitted() = runTest {
        val phone = CentralPhone(this)
        val tx = FakeCharacteristic(GattProfile.TX) { null }
        phone.engine.characteristicNotifications.emit(
            CharacteristicNotification(FakeDevice(FakeEngine.REMOTE), tx, byteArrayOf(1)),
        )
        phone.engine.appRunning = true
        phone.radio.connect(RadioDeviceRef.Remote(FakeEngine.REMOTE))
        advanceTimeBy(2_000)
        phone.engine.killApp()
        advanceTimeBy(100)
        phone.engine.characteristicNotifications.emit(
            CharacteristicNotification(FakeDevice(FakeEngine.REMOTE), tx, byteArrayOf(2)),
        )
        advanceTimeBy(100)

        // The link manager would open a reader for it that nothing closes (a Silent every 45 s).
        assertTrue(phone.events.none { it.second is RadioEvent.SegmentReceived }, "${phone.events}")
    }

    @Test
    fun aSetupThatEndsAfterItsConnectionWasReplacedReportsNothing() = runTest {
        val phone = CentralPhone(this)
        phone.engine.appRunning = true
        phone.engine.helloOnSubscribe = true
        phone.engine.subscribeResultMs = 1_000
        phone.engine.remoteHello = listOf(byteArrayOf(1))
        val ref = RadioDeviceRef.Remote(FakeEngine.REMOTE)
        phone.radio.connect(ref)
        advanceTimeBy(600) // the first setup is inside its subscribe until about 1350 ms
        phone.radio.connect(ref)
        advanceTimeBy(5_000)

        // Without the identity check the first setup's CentralReady would open the link of the second connection
        // before its own setup ended.
        val ready = phone.events.filter { it.second is RadioEvent.CentralReady }
        assertEquals(1, ready.size, "${phone.events}")
        assertTrue(ready.single().first > 1_500, "CentralReady at ${ready.single().first} ms, from the first setup")
    }

    @Test
    fun notificationsBeforeOurSetupEndsFollowCentralReadyInOrder() = runTest {
        val phone = CentralPhone(this)
        phone.engine.appRunning = true
        phone.engine.helloOnSubscribe = true
        phone.engine.remoteHello = listOf(byteArrayOf(1), byteArrayOf(2), byteArrayOf(3))
        phone.radio.connect(RadioDeviceRef.Remote(FakeEngine.REMOTE))
        advanceTimeBy(5_000)

        // The link manager's reader is asynchronous, so only the radio's own order shows this.
        val order =
            phone.events.map { it.second }.filter { it is RadioEvent.CentralReady || it is RadioEvent.SegmentReceived }
        assertEquals(
            listOf("ready", "1", "2", "3"),
            order.map { if (it is RadioEvent.SegmentReceived) it.bytes.single().toString() else "ready" },
        )
    }

    @Test
    fun notificationsHeldDuringSetupAreDroppedWhenTheConnectionEnds() = runTest {
        val phone = CentralPhone(this)
        phone.engine.appRunning = true
        phone.engine.helloOnSubscribe = true
        phone.engine.subscribeResultMs = 1_000
        phone.engine.remoteHello = listOf(byteArrayOf(1, 2, 3))
        phone.radio.connect(RadioDeviceRef.Remote(FakeEngine.REMOTE))
        advanceTimeBy(800) // the hello is in, our subscription call has not returned
        phone.engine.killApp()
        advanceTimeBy(5_000)

        // Before: the notification went straight out as a SegmentReceived of a link that never got Ready.
        assertTrue(phone.events.none { it.second is RadioEvent.SegmentReceived }, "${phone.events}")
        assertTrue(phone.events.none { it.second is RadioEvent.CentralReady }, "${phone.events}")
    }

    // --- R4 (V2 D6): our hang-up does not end the connection, and the central keeps sending -------------------

    @Test
    fun aCentralStillSendingAfterAHangUpThatDidNotTakeIsLinkedAgain() = runTest {
        val pixel = ServerPhone(this)
        pixel.server.cancelConnectionHolds = true
        val session = pixel.server.accept(ADDRESS)
        connectAsCentral(pixel.server, session)
        advanceTimeBy(500)
        assertEquals(1, pixel.links.links.value.size)
        sendingCentral(pixel.server, session)
        advanceTimeBy(2_000)

        // We drop the link; the connection stays (another GATT server holds it), the central notices nothing.
        val droppedAt = currentTime
        val old = pixel.links.links.value.keys.single()
        pixel.links.disconnectAll()
        var goneAt: Long? = null
        var readyAt: Long? = null
        while (currentTime < droppedAt + 30_000 && readyAt == null) {
            advanceTimeBy(100)
            if (goneAt == null && old !in pixel.links.links.value) goneAt = currentTime
            if (goneAt != null && pixel.links.links.value.isNotEmpty()) readyAt = currentTime
        }
        advanceTimeBy(20_000)

        // Before: each write opened a link on our side, the central's mesh frames held our reader for 5 s with its
        // LINK_HELLO queued behind them, and our hello timeout ended the link first (V2 D6: 15 times, 102 s).
        // Review R7: with Blue Falcon 3.8.2 the held hang-up answers only after 5 s; our side must not wait for it.
        val gone = assertNotNull(goneAt, "the old link stayed")
        assertTrue(gone - droppedAt <= 200, "the old link went ${gone - droppedAt} ms after the drop")
        val at =
            assertNotNull(
                readyAt,
                "no link in 30 s after the drop: ${pixel.linkUps.count { it.phase == LinkUpPhase.GattReady }} attempts",
            )
        assertTrue(at - droppedAt < 2_000, "Ready ${at - droppedAt} ms after the drop")
        assertEquals(1, pixel.links.links.value.size, "the new link did not stay")
        assertTrue(session.connected)
    }

    // --- review R7: Blue Falcon 3.8.2 (#351) answers a held hang-up Failed after 5 s ------------------------------

    /** A link that ended in Hello (no LINK_HELLO from the central) while GMS holds the connection; returns when. */
    private fun TestScope.heldHangUpInHello(pixel: ServerPhone): Pair<FakeServer.Session, Long> {
        pixel.server.cancelConnectionHolds = true
        val session = pixel.server.accept(ADDRESS)
        advanceTimeBy(100)
        session.subscriptions.value = setOf(txId) // PeripheralReady: our LINK_HELLO goes out, the central stays silent
        val openedAt = currentTime
        while (currentTime < openedAt + 10_000 && session.disconnectRequests == 0) advanceTimeBy(50)
        assertEquals(1, session.disconnectRequests, "no hang-up in 10 s")
        assertTrue(session.connected)
        return session to currentTime
    }

    @Test
    fun aHeldHangUpDoesNotHoldBackTheNextLink() = runTest {
        val pixel = ServerPhone(this)
        val (session, hungUpAt) = heldHangUpInHello(pixel)
        sendingCentral(pixel.server, session) // mesh frames, and a LINK_HELLO for each new one of ours

        var readyAt: Long? = null
        while (currentTime < hungUpAt + 12_000 && readyAt == null) {
            advanceTimeBy(100)
            if (pixel.links.links.value.isNotEmpty()) readyAt = currentTime
        }
        val link = pixel.links.links.value.keys.firstOrNull()
        advanceTimeBy(hungUpAt + 12_000 - currentTime)

        // Before: our side stayed "open" until Blue Falcon's Failed at 5 s, so the central's writes opened nothing,
        // and that late answer then ended the link again.
        val at = assertNotNull(readyAt, "no link in 12 s")
        assertTrue(at - hungUpAt < 2_000, "Ready ${at - hungUpAt} ms after the hang-up")
        assertEquals(setOf(link), pixel.links.links.value.keys, "the next link did not stay")
    }

    @Test
    fun aFailedNotifyUnderAHeldHangUpReturnsAtOnce() = runTest {
        val server = FakeServer().apply { cancelConnectionHolds = true }
        val clock = MonotonicClock { currentTime }
        val engine = FakeEngine(backgroundScope, clock::nowMs).apply { peripherals.value = emptySet() }
        val radio = BlueFalconRadio(engine, server, backgroundScope, engineDiscoversOnConnect = true, clock = clock)
        val events = ArrayList<RadioEvent>()
        backgroundScope.launch { radio.events.collect { events += it } }
        runCurrent()
        val session = server.accept(ADDRESS)
        advanceTimeBy(100)
        session.subscriptions.value = setOf(txId)
        advanceTimeBy(100)
        assertTrue(events.any { it is RadioEvent.PeripheralReady }, "$events")

        server.failNextNotify = IllegalStateException("GATT error")
        val start = currentTime
        val result = radio.write(RadioDeviceRef.Session(ADDRESS), byteArrayOf(1, 2, 3))
        val took = currentTime - start
        runCurrent()

        // Before: the writer waited for Blue Falcon's answer to the hang-up, 5 s under a hold.
        assertEquals(WriteResult.Disconnected, result)
        assertTrue(took < 100, "the write returned after $took ms")
        assertTrue(events.any { it is RadioEvent.Disconnected }, "our side did not end: $events")
        assertTrue(session.connected)
    }

    @Test
    fun aLateHangUpAnswerLeavesTheNewLinkToTheSameDeviceAlone() = runTest {
        lateAnswerLeavesTheNewLinkAlone(stale = false)
    }

    /** The late answer AlreadyDisconnected (a stale Blue Falcon token) must not end the newer link either. */
    @Test
    fun aLateStaleHangUpAnswerLeavesTheNewLinkToTheSameDeviceAlone() = runTest {
        lateAnswerLeavesTheNewLinkAlone(stale = true)
    }

    private fun TestScope.lateAnswerLeavesTheNewLinkAlone(stale: Boolean) {
        val pixel = ServerPhone(this)
        pixel.server.heldAnswerIsStale = stale
        val inbound = ArrayList<Pair<Long, InboundFrame>>()
        backgroundScope.launch { pixel.links.inbound.collect { inbound += currentTime to it } }
        val (session, hungUpAt) = heldHangUpInHello(pixel)

        // The central reopens on the same connection before Blue Falcon's answer: its LINK_HELLO, then mesh frames.
        advanceTimeBy(500)
        backgroundScope.launch {
            centralSends(pixel.server, session, Channel.Control, ControlFrame.encode(hello(IPHONE, 21)))
        }
        sendingCentral(pixel.server, session, firstSeq = 1, answerHellos = false)
        advanceTimeBy(1_000)
        val link = pixel.links.links.value.keys.singleOrNull()
        assertNotNull(link, "no new link before the late answer")
        advanceTimeBy(hungUpAt + 12_000 - currentTime) // the late answer came at 5 s

        // Before: the late answer ended "the session's link", which by then was the new one.
        assertEquals(setOf(link), pixel.links.links.value.keys, "the new link did not survive the late answer")
        val late = inbound.count { (at, frame) ->
            at > hungUpAt + 5_500 && frame.link == link && frame.channel == Channel.Mesh
        }
        assertTrue(late > 0, "no mesh frame on the new link after the late answer")
        assertTrue(session.connected)
    }

    @Test
    fun aGattServerRestartWaitsAtMostFiveSecondsForItsHeldHangUps() = runTest {
        val server = FakeServer().apply { cancelConnectionHolds = true }
        val clock = MonotonicClock { currentTime }
        val engine = FakeEngine(backgroundScope, clock::nowMs).apply { peripherals.value = emptySet() }
        val radio = BlueFalconRadio(engine, server, backgroundScope, engineDiscoversOnConnect = true, clock = clock)
        backgroundScope.launch { radio.events.collect {} }
        runCurrent()
        radio.startAdvertising()
        advanceTimeBy(100)
        val first = server.accept(ADDRESS)
        val second = server.accept(ADDRESS_2)
        advanceTimeBy(100)
        first.subscriptions.value = setOf(txId)
        second.subscriptions.value = setOf(txId)
        advanceTimeBy(100)

        // A stranded lane on the first central restarts the server; both centrals are held (GMS).
        server.failNextNotify = strandedLaneFailure()
        radio.write(RadioDeviceRef.Session(ADDRESS), byteArrayOf(1))
        advanceTimeBy(5_500)

        // Without the cap the restart waited for each held hang-up in turn: 5 s per central.
        assertEquals(1, server.stops, "the GATT server did not stop within 5.5 s")
        advanceTimeBy(1_000)
        assertEquals(PeripheralManagerState.Running, server.state.value)
    }

    // --- review R9 (device run V3 K8): a planned restart fired on a session that had recovered ----------------

    @Test
    fun aRestartPlannedDuringARestartDoesNotEndTheSessionThatRecoveredThroughIt() = runTest {
        val server = FakeServer().apply { cancelConnectionHolds = true }
        val clock = MonotonicClock { currentTime }
        val engine = FakeEngine(backgroundScope, clock::nowMs).apply { peripherals.value = emptySet() }
        val radio = BlueFalconRadio(engine, server, backgroundScope, engineDiscoversOnConnect = true, clock = clock)
        val events = ArrayList<Pair<Long, RadioEvent>>()
        backgroundScope.launch { radio.events.collect { events += currentTime to it } }
        runCurrent()
        radio.startAdvertising()
        advanceTimeBy(100)
        val stuck = server.accept(ADDRESS)
        advanceTimeBy(100)
        stuck.subscriptions.value = setOf(txId)
        advanceTimeBy(100)

        // The lane is stuck: a restart now, which first waits 5 s for its held hang-up. A second notify on the same
        // lane fails 50 ms later, inside the 10 s spacing: before, a second restart was planned for the window's end.
        server.failNextNotify = strandedLaneFailure()
        radio.write(RadioDeviceRef.Session(ADDRESS), byteArrayOf(1))
        advanceTimeBy(50)
        server.failNextNotify = strandedLaneFailure()
        radio.write(RadioDeviceRef.Session(ADDRESS), byteArrayOf(2))
        advanceTimeBy(5_500)
        assertEquals(1, server.stops, "the first restart did not stop the server")

        // The central reconnects to the new server and its link recovers.
        val recovered = server.accept(ADDRESS)
        advanceTimeBy(100)
        recovered.subscriptions.value = setOf(txId)
        advanceTimeBy(100)
        val recoveredAt = currentTime
        assertTrue(events.any { (at, e) -> at >= recoveredAt - 100 && e is RadioEvent.PeripheralReady }, "$events")
        advanceTimeBy(20_000)

        // Before: the planned restart fired at the window's end, hung up the recovered session and stopped the server.
        assertEquals(1, server.stops, "a second restart ran")
        assertTrue(recovered.open, "the recovered session was ended")
        assertTrue(events.none { (at, e) -> at > recoveredAt && e is RadioEvent.Disconnected }, "$events")
    }

    @Test
    fun aLaneStuckAgainOnTheNewServerStillGetsThePlannedRestart() = runTest {
        val server = FakeServer().apply { cancelConnectionHolds = true }
        val clock = MonotonicClock { currentTime }
        val engine = FakeEngine(backgroundScope, clock::nowMs).apply { peripherals.value = emptySet() }
        val radio = BlueFalconRadio(engine, server, backgroundScope, engineDiscoversOnConnect = true, clock = clock)
        backgroundScope.launch { radio.events.collect {} }
        runCurrent()
        radio.startAdvertising()
        advanceTimeBy(100)
        val first = server.accept(ADDRESS)
        advanceTimeBy(100)
        first.subscriptions.value = setOf(txId)
        advanceTimeBy(100)
        server.failNextNotify = strandedLaneFailure()
        radio.write(RadioDeviceRef.Session(ADDRESS), byteArrayOf(1))
        advanceTimeBy(50)
        server.failNextNotify = strandedLaneFailure()
        radio.write(RadioDeviceRef.Session(ADDRESS), byteArrayOf(2)) // planned for the window's end
        advanceTimeBy(5_500)
        assertEquals(1, server.stops)

        // On the new server the lane is stuck again before the window ends: the planned restart must still run.
        val again = server.accept(ADDRESS)
        advanceTimeBy(100)
        again.subscriptions.value = setOf(txId)
        advanceTimeBy(100)
        server.failNextNotify = strandedLaneFailure()
        radio.write(RadioDeviceRef.Session(ADDRESS), byteArrayOf(3))
        advanceTimeBy(12_000)

        assertEquals(2, server.stops, "the lane stuck on the new server got no restart")
    }

    @Test
    fun aLaneReportedStuckOnlyAfterTheRestartsStopPlansNoSecondRestart() = runTest {
        // Review R9, finding 2: a notify that began before the restart's stop and fails with the stranded cause only
        // after it. That stop already retired its lane; before, the report set the baseline anew and planned a restart.
        val server = FakeServer().apply { cancelConnectionHolds = true }
        val clock = MonotonicClock { currentTime }
        val engine = FakeEngine(backgroundScope, clock::nowMs).apply { peripherals.value = emptySet() }
        val radio = BlueFalconRadio(engine, server, backgroundScope, engineDiscoversOnConnect = true, clock = clock)
        val events = ArrayList<Pair<Long, RadioEvent>>()
        backgroundScope.launch { radio.events.collect { events += currentTime to it } }
        runCurrent()
        radio.startAdvertising()
        advanceTimeBy(100)
        val stuck = server.accept(ADDRESS)
        val late = server.accept(ADDRESS_2)
        advanceTimeBy(100)
        stuck.subscriptions.value = setOf(txId)
        late.subscriptions.value = setOf(txId)
        advanceTimeBy(100)

        // The late lane's notify is in flight for 8 s and then fails stranded: after the restart's stop at about 5 s.
        late.notifyInFlightMs = 8_000
        late.failAfterInFlight = strandedLaneFailure()
        backgroundScope.launch { radio.write(RadioDeviceRef.Session(ADDRESS_2), byteArrayOf(9)) }
        runCurrent()
        server.failNextNotify = strandedLaneFailure()
        radio.write(RadioDeviceRef.Session(ADDRESS), byteArrayOf(1))
        advanceTimeBy(5_500)
        assertEquals(1, server.stops, "the first restart did not stop the server")

        val recovered = server.accept(ADDRESS)
        advanceTimeBy(100)
        recovered.subscriptions.value = setOf(txId)
        advanceTimeBy(100)
        val recoveredAt = currentTime
        advanceTimeBy(20_000)

        assertEquals(1, server.stops, "a second restart ran for a lane the first one retired")
        assertTrue(recovered.open, "the recovered session was ended")
        assertTrue(
            events.none { (at, e) ->
                at > recoveredAt && e is RadioEvent.Disconnected && e.ref == RadioDeviceRef.Session(ADDRESS)
            },
            "$events",
        )
    }

    @Test
    fun aMeshFrameRightBehindThePeersHelloIsDelivered() = runTest {
        val pixel = ServerPhone(this)
        val inbound = ArrayList<InboundFrame>()
        backgroundScope.launch { pixel.links.inbound.collect { inbound += it } }
        val session = pixel.server.accept(ADDRESS)
        // The central's HELLO and its first mesh frame in one burst: the reader sees the mesh frame before the
        // reducer has taken the HELLO, so it must wait for Ready behind that HELLO, not drop the frame.
        connectAsCentral(pixel.server, session)
        for (segment in Segments.split(Channel.Mesh, ByteArray(40) { 9 }, 182, 1)) {
            pixel.server.requests.emit(
                GattCharacteristicWriteRequest(
                    session,
                    GattServiceId(GattProfile.SERVICE),
                    GattCharacteristicId(GattProfile.RX),
                    0,
                    segment,
                    false,
                    null,
                ),
            )
        }
        advanceTimeBy(1_000)

        assertEquals(1, pixel.links.links.value.size)
        assertEquals(1, inbound.count { it.channel == Channel.Mesh }, "$inbound")
    }

    // --- review R2 finding 3: our central link to a phone whose app is killed and relaunched ---------------

    @Test
    fun aRelaunchedAppOnTheSameAddressIsLinkedSoonAfterItsFirstAdvertisement() = runTest {
        val pixel = CentralLinkPhone(this)
        pixel.engine.appRunning = true
        pixel.engine.advertise()
        advanceTimeBy(3_000)
        assertEquals(1, pixel.links.links.value.size, "the first link is up")

        val killedAt = currentTime
        pixel.engine.killApp()
        advanceTimeBy(10_000)
        val deadAttempts = pixel.engine.connections.count { it.first > killedAt }
        pixel.engine.appRunning = true // relaunched, same address; it advertises again
        val relaunchedAt = currentTime
        var readyAt: Long? = null
        while (currentTime < relaunchedAt + 10_000 && readyAt == null) {
            advanceTimeBy(100)
            if (pixel.links.links.value.isNotEmpty()) readyAt = currentTime
        }

        // Before: the fast failures on the dead app escalated the backoff of its address (1, 2, 4, 8 s) and the
        // fresh advertisement waited it out (about 17 s after the kill).
        val at = assertNotNull(readyAt, "no link to the relaunched app")
        assertTrue(at - killedAt < 13_000, "Ready ${at - killedAt} ms after the kill")
        assertTrue(deadAttempts <= 2, "$deadAttempts connections to the dead app")
    }

    // --- core phone check A4: Bluetooth off and on ------------------------------------------------------------

    @Test
    fun theGattServerComesBackAfterBluetoothOffAndOn() = runTest {
        val pixel = ServerPhone(this)
        assertEquals(1, pixel.server.starts)
        // Blue Falcon on Android does not follow the adapter: its state stays Running, the server is gone.
        pixel.engine.managerState.value = BluetoothManagerState.NotReady
        advanceTimeBy(20_000)
        pixel.engine.managerState.value = BluetoothManagerState.Ready
        advanceTimeBy(1_000)

        assertEquals(2, pixel.server.starts, "no GATT server after Bluetooth came back")
        assertEquals(PeripheralManagerState.Running, pixel.server.state.value)
    }

    @Test
    fun aStartWhileBluetoothIsOffStillLeavesTheServerToStartAgain() = runTest {
        // A mesh stop and start, or a start at boot, while Bluetooth is off (review 2026-12-18, finding 1).
        val pixel = ServerPhone(this)
        pixel.engine.managerState.value = BluetoothManagerState.NotReady
        advanceTimeBy(1_000)
        pixel.radio.stopAdvertising()
        pixel.radio.startAdvertising()
        advanceTimeBy(1_000)
        val before = pixel.server.starts
        pixel.engine.managerState.value = BluetoothManagerState.Ready
        advanceTimeBy(1_000)

        assertEquals(before + 1, pixel.server.starts, "no GATT server start after Bluetooth came back")
        assertEquals(PeripheralManagerState.Running, pixel.server.state.value)
    }

    // --- the phones ------------------------------------------------------------------------------------------

    /** Our phone with only its GATT server in use (it sees no advertisements), under a link manager. */
    private class ServerPhone(test: TestScope) {
        val server = FakeServer()
        private val clock = MonotonicClock { test.currentTime }
        val engine = FakeEngine(test.backgroundScope, clock::nowMs).apply { peripherals.value = emptySet() }
        val radio =
            BlueFalconRadio(engine, server, test.backgroundScope, engineDiscoversOnConnect = true, clock = clock)
        private val random = RandomBytes { size -> ByteArray(size) { 0x40 } }
        val radioEvents = ArrayList<RadioEvent>()
        val links = DefaultLinkManager(PIXEL, Recording(radio, radioEvents), test.backgroundScope, clock, random)
        val linkUps = ArrayList<LinkUpEvent>()

        init {
            test.backgroundScope.launch { links.linkUps.collect { linkUps += it } }
            test.runCurrent()
            links.start()
            test.advanceTimeBy(100)
            check(server.state.value == PeripheralManagerState.Running)
        }
    }

    /** Our phone as a central: the radio alone, its events with their virtual time. */
    private class CentralPhone(test: TestScope) {
        private val clock = MonotonicClock { test.currentTime }
        val engine = FakeEngine(test.backgroundScope, clock::nowMs)
        val radio =
            BlueFalconRadio(engine, FakeServer(), test.backgroundScope, engineDiscoversOnConnect = true, clock = clock)
        val events = ArrayList<Pair<Long, RadioEvent>>()

        init {
            test.backgroundScope.launch { radio.events.collect { events += clock.nowMs() to it } }
            test.runCurrent()
        }
    }

    /** Our phone as a central under a link manager; the remote app answers our LINK_HELLO with its own. */
    private class CentralLinkPhone(test: TestScope) {
        private val clock = MonotonicClock { test.currentTime }
        val engine =
            FakeEngine(test.backgroundScope, clock::nowMs).apply {
                val hello =
                    ControlFrame.Hello(1, 1, IPHONE, ByteArray(ControlFrame.NONCE_SIZE) { 7 }, 0, Segments.MAX_FRAME)
                remoteHello = Segments.split(Channel.Control, ControlFrame.encode(hello), 182, 0)
            }
        private val radio =
            BlueFalconRadio(engine, FakeServer(), test.backgroundScope, engineDiscoversOnConnect = true, clock = clock)
        private val random = RandomBytes { size -> ByteArray(size) { 0x40 } }
        val links = DefaultLinkManager(PIXEL, radio, test.backgroundScope, clock, random)

        init {
            test.runCurrent()
            links.start()
            test.runCurrent()
        }
    }

    /** [inner] with every event it emits recorded in [log]. */
    private class Recording(private val inner: BleRadio, private val log: MutableList<RadioEvent>) : BleRadio by inner {
        override val events: Flow<RadioEvent> = inner.events.onEach { log += it }
    }

    /** The other phone's central on [session]: it subscribes to `tx`, then writes its LINK_HELLO to `rx`. */
    private suspend fun connectAsCentral(
        server: FakeServer,
        session: FakeServer.Session,
        nonce: Byte = 1,
        peer: PeerId = IPHONE,
        subscribe: Boolean = true,
    ) {
        delay(100)
        if (subscribe) session.subscriptions.value = setOf(txId)
        delay(30)
        val hello = ControlFrame.Hello(1, 1, peer, ByteArray(ControlFrame.NONCE_SIZE) { nonce }, 0, Segments.MAX_FRAME)
        for (segment in Segments.split(Channel.Control, ControlFrame.encode(hello), 182, 0)) {
            server.requests.emit(
                GattCharacteristicWriteRequest(
                    session,
                    GattServiceId(GattProfile.SERVICE),
                    GattCharacteristicId(GattProfile.RX),
                    0,
                    segment,
                    false,
                    null,
                ),
            )
        }
    }

    /** The other phone's central on [session] writes [frame] to `rx` (one segment frames: sequence 0). */
    private suspend fun centralSends(
        server: FakeServer,
        session: FakeServer.Session,
        channel: Channel,
        frame: ByteArray,
    ) {
        for (segment in Segments.split(channel, frame, 182, 0)) {
            server.requests.emit(
                GattCharacteristicWriteRequest(
                    session,
                    GattServiceId(GattProfile.SERVICE),
                    GattCharacteristicId(GattProfile.RX),
                    0,
                    segment,
                    false,
                    null,
                ),
            )
        }
    }

    private fun hello(peer: PeerId, nonce: Byte) =
        ControlFrame.Hello(1, 1, peer, ByteArray(ControlFrame.NONCE_SIZE) { nonce }, 0, Segments.MAX_FRAME)

    /**
     * The relaunched app as a central, as the link machine drives it: connect from [ADDRESS], wait 5 s for a LINK_HELLO
     * (hello timeout), hang up, back off 1 s, again. Returns when it got one (null: not yet).
     */
    private fun TestScope.relaunchedCentral(
        server: FakeServer,
        address: String = ADDRESS,
        peer: PeerId = IPHONE,
    ): () -> Long? {
        var helloAt: Long? = null
        backgroundScope.launch {
            var attempt = 0
            while (true) {
                val session = server.accept(address)
                connectAsCentral(server, session, nonce = (++attempt + 1).toByte(), peer = peer)
                val deadline = currentTime + 5_000
                while (currentTime < deadline && session.connected && !gotHello(session)) delay(10)
                if (gotHello(session)) {
                    helloAt = currentTime
                    return@launch
                }
                if (session.connected) server.drop(session)
                delay(1_000)
            }
        }
        return { helloAt }
    }

    /**
     * The iPhone of V2 D6 as central on [session]: it believes its link is Ready and writes a mesh frame every 300 ms.
     * A LINK_HELLO from us with a new nonce reopens its link (its reducer), and it answers with its own LINK_HELLO
     * after the mesh frame of that round.
     */
    private fun TestScope.sendingCentral(
        server: FakeServer,
        session: FakeServer.Session,
        firstSeq: Int = 0,
        answerHellos: Boolean = true,
    ) {
        backgroundScope.launch {
            var seq = firstSeq
            var answered = hellos(session)
            suspend fun write(channel: Channel, frame: ByteArray) {
                val segments = Segments.split(channel, frame, 182, seq)
                seq += segments.size
                segments.forEach {
                    server.requests.emit(
                        GattCharacteristicWriteRequest(
                            session,
                            GattServiceId(GattProfile.SERVICE),
                            GattCharacteristicId(GattProfile.RX),
                            0,
                            it,
                            false,
                            null,
                        ),
                    )
                }
            }
            while (session.connected) {
                write(Channel.Mesh, ByteArray(300) { 7 })
                val seen = hellos(session)
                if (answerHellos && seen > answered) {
                    answered = seen
                    val hello =
                        ControlFrame.Hello(
                            1,
                            1,
                            IPHONE,
                            ByteArray(ControlFrame.NONCE_SIZE) { (10 + seen).toByte() },
                            0,
                            Segments.MAX_FRAME,
                        )
                    write(Channel.Control, ControlFrame.encode(hello))
                }
                delay(300)
            }
        }
    }

    /** LINK_HELLOs from us in what [session] received. */
    private fun hellos(session: FakeServer.Session): Int {
        val reassembler = SegmentReassembler()
        return session.received
            .toList()
            .mapNotNull { reassembler.add(it) }
            .count { frame ->
                frame.channel == Channel.Control &&
                    ControlFrame.decode(frame.bytes).let { it is Decoded.Ok && it.value is ControlFrame.Hello }
            }
    }

    private fun gotHello(session: FakeServer.Session): Boolean {
        val reassembler = SegmentReassembler()
        val frame = session.received.toList().firstNotNullOfOrNull { reassembler.add(it) } ?: return false
        val decoded = ControlFrame.decode(frame.bytes)
        return frame.channel == Channel.Control && decoded is Decoded.Ok && decoded.value is ControlFrame.Hello
    }

    private companion object {
        const val ADDRESS = "42:2C:2E:34:23:6A"
        const val MAC = "42:2C:2E:34:23:6A" // the example from review R6, finding 6
        const val ADDRESS_2 = "5A:11:0C:7E:01:02"
        const val ADDRESS_3 = "5A:11:0C:7E:01:03"
        const val ADDRESS_4 = "5A:11:0C:7E:01:04"
        val PIXEL = PeerId(0x7000_0000_0000_0002)
        val IPHONE = PeerId(0x1000_0000_0000_0001)
        val IPAD = PeerId(0x1000_0000_0000_0002)
    }
}
