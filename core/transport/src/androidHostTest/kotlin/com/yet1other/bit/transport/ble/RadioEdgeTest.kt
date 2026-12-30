package com.yet1other.bit.transport.ble

import com.yet1other.bit.common.state.MonotonicClock
import com.yet1other.bit.transport.radio.RadioDeviceRef
import com.yet1other.bit.transport.radio.RadioEvent
import com.yet1other.bit.transport.radio.WriteResult
import dev.bluefalcon.core.BluetoothManagerState
import dev.bluefalcon.core.CharacteristicNotification
import dev.bluefalcon.core.CharacteristicWriteCapability
import dev.bluefalcon.core.CharacteristicWriteKey
import dev.bluefalcon.core.CharacteristicWriteType
import dev.bluefalcon.core.ConnectionPriority
import dev.bluefalcon.peripheral.GattCharacteristicId
import dev.bluefalcon.peripheral.NotificationReadinessState
import dev.bluefalcon.peripheral.PeripheralSessionId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

/**
 * BlueFalconRadio at the edge to the platform: how long one segment may wait (review 2026-12-09, finding 4) and the
 * connection priority of a central (finding 6). Same Blue Falcon 3.8.1 model as [RelaunchRecoveryTest].
 */
@OptIn(ExperimentalCoroutinesApi::class)
class RadioEdgeTest {

    private val remote = RadioDeviceRef.Remote(FakeEngine.REMOTE)
    private val writeKey = CharacteristicWriteKey(FakeEngine.REMOTE, CharacteristicWriteType.WithoutResponse)

    // --- finding 4: one segment waits at most the budget, not 20 x 5 s -------------------------------------

    @Test
    fun aBackpressuredCentralWriteGivesUpWithinTheBudget() = runTest {
        val phone = readyCentral()
        phone.engine.characteristicWriteCapabilities.value =
            mapOf(writeKey to CharacteristicWriteCapability(182, ready = false, supported = true))

        val startedAt = currentTime
        val result = phone.radio.write(remote, ByteArray(10))
        val waited = currentTime - startedAt
        advanceTimeBy(100)

        // Before: 20 waits of 5 s, so 100 s for one segment while the hop-ack and silence timers had long fired.
        assertEquals(WriteResult.Failed("backpressured"), result)
        assertTrue(waited in BUDGET_RANGE, "gave up after $waited ms")
        assertTrue(
            phone.events.any { it is RadioEvent.Disconnected && it.ref == remote },
            "the stuck connection is still up",
        )
    }

    @Test
    fun aCentralWriteThatGetsReadyInsideTheBudgetIsSent() = runTest {
        val phone = readyCentral()
        phone.engine.characteristicWriteCapabilities.value =
            mapOf(writeKey to CharacteristicWriteCapability(182, ready = false, supported = true))
        backgroundScope.launch {
            delay(3_000)
            phone.engine.characteristicWriteCapabilities.value =
                mapOf(writeKey to CharacteristicWriteCapability(182, ready = true, supported = true))
        }

        val result = phone.radio.write(remote, ByteArray(10))

        assertEquals(WriteResult.Sent, result)
        assertFalse(phone.events.any { it is RadioEvent.Disconnected }, "${phone.events}")
    }

    @Test
    fun aBusyNotifyGivesUpWithinTheBudget() = runTest {
        val (_, radio, session) = readyPeripheral()
        session.busy = true // readiness never changes

        val startedAt = currentTime
        val result = radio.write(RadioDeviceRef.Session(ADDRESS), ByteArray(10))
        val waited = currentTime - startedAt
        advanceTimeBy(100)

        // Before: 20 waits of 5 s, 100 s. Not before Blue Falcon's own 10 s deadline for a notification, which
        // ends a stuck lane in its own failure on this connection.
        assertEquals(WriteResult.Failed("busy"), result)
        assertTrue(waited in NOTIFY_BUDGET_RANGE, "gave up after $waited ms")
        assertFalse(session.connected, "the congested central is still connected")
    }

    @Test
    fun otherCentralsDoNotUseUpTheAttemptsOfABusyNotify() = runTest {
        val (server, radio, session) = readyPeripheral()
        session.busy = true
        backgroundScope.launch {
            // Other connected centrals: their notifications complete every 100 ms and change the readiness state.
            var epoch = 0L
            while (true) {
                delay(100)
                server.notificationReadinessState.value =
                    NotificationReadinessState(sessionEpochs = mapOf(OTHER to ++epoch))
            }
        }

        val startedAt = currentTime
        val result = radio.write(RadioDeviceRef.Session(ADDRESS), ByteArray(10))
        val waited = currentTime - startedAt

        // Before: every wake-up counted as one of the 20 attempts, so the link ended after about 2 s.
        assertEquals(WriteResult.Failed("busy"), result)
        assertTrue(waited in NOTIFY_BUDGET_RANGE, "gave up after $waited ms")
    }

    @Test
    fun aNotificationStuckPastBlueFalconsDeadlineEndsInItsOwnFailure() = runTest {
        val (server, radio, session) = readyPeripheral()
        session.busy = true
        backgroundScope.launch {
            // Blue Falcon gives the stuck notification up after its 10 s deadline: the lane stays stranded.
            delay(10_000)
            session.busy = false
            server.failNextNotify = strandedLaneFailure()
            server.notificationReadinessState.value = NotificationReadinessState(managerEpoch = 1)
        }

        val result = radio.write(RadioDeviceRef.Session(ADDRESS), ByteArray(10))
        advanceTimeBy(1_000)

        // Before (8 s for notifications too): Failed("busy") at 8 s, no server restart, and the central's next
        // connection found the lane still stranded.
        assertEquals(WriteResult.Disconnected, result)
        assertEquals(1, server.stops, "the stranded lane did not restart the GATT server")
    }

    // --- finding 6: HIGH while a burst runs, BALANCED when idle ----------------------------------------------

    @Test
    fun aBurstOfWritesRaisesThePriorityAndIdleLowersIt() = runTest {
        val phone = readyCentral()
        repeat(BURST) { assertEquals(WriteResult.Sent, phone.radio.write(remote, ByteArray(10))) }

        // Before: Android kept the connection at BALANCED (no request at all).
        assertEquals(listOf(ConnectionPriority.High), phone.priorities())
        advanceTimeBy(4_000)
        assertEquals(
            listOf(ConnectionPriority.High),
            phone.priorities(),
            "lowered while the link was busy a moment ago",
        )
        advanceTimeBy(2_000)
        assertEquals(listOf(ConnectionPriority.High, ConnectionPriority.Balanced), phone.priorities())
    }

    @Test
    fun aBurstOfNotificationsRaisesThePriority() = runTest {
        val phone = readyCentral()
        val tx = FakeCharacteristic(GattProfile.TX) { null }
        repeat(BURST) {
            phone.engine.characteristicNotifications.emit(
                CharacteristicNotification(FakeDevice(FakeEngine.REMOTE), tx, byteArrayOf(1)),
            )
        }
        advanceTimeBy(100)

        assertEquals(listOf(ConnectionPriority.High), phone.priorities())
    }

    @Test
    fun aLongTransferStaysAtHighUntilItEnds() = runTest {
        val phone = readyCentral()
        repeat(50) { // a segment every 200 ms for 10 s
            assertEquals(WriteResult.Sent, phone.radio.write(remote, ByteArray(10)))
            advanceTimeBy(200)
        }

        // One HIGH for the whole transfer: no BALANCED 5 s after it was raised, and no flapping back and forth.
        assertEquals(listOf(ConnectionPriority.High), phone.priorities())
        advanceTimeBy(6_000)
        assertEquals(listOf(ConnectionPriority.High, ConnectionPriority.Balanced), phone.priorities())
    }

    @Test
    fun aBurstSpreadOverNearlyASecondRaisesThePriority() = runTest {
        val phone = readyCentral()
        repeat(BURST) {
            assertEquals(WriteResult.Sent, phone.radio.write(remote, ByteArray(10)))
            advanceTimeBy(180) // the sixth segment 900 ms after the first
        }

        // Pins the window from below: a window much shorter than 1 s would miss this burst.
        assertEquals(listOf(ConnectionPriority.High), phone.priorities())
    }

    @Test
    fun aSteadyTrickleBelowTheBurstRateNeverRaisesThePriority() = runTest {
        val phone = readyCentral()
        repeat(20) { // a segment every 300 ms for 6 s: at most 4 within any 1 s window
            assertEquals(WriteResult.Sent, phone.radio.write(remote, ByteArray(10)))
            advanceTimeBy(300)
        }

        // Pins the window from above: a 15 s window would count all 20 and ask for HIGH.
        assertEquals(emptyList<ConnectionPriority>(), phone.priorities())
    }

    @Test
    fun notificationsDuringSetupLeaveThePriorityAlone() = runTest {
        val phone = Central(this)
        // The peer's frames come while our setup is still in its subscribe (device run V1 B4); they are held.
        phone.engine.helloOnSubscribe = true
        phone.engine.subscribeResultMs = 1_000
        phone.engine.remoteHello = List(BURST + 2) { byteArrayOf(it.toByte()) }
        phone.radio.connect(remote)
        advanceTimeBy(3_000)

        assertTrue(phone.events.any { it is RadioEvent.CentralReady }, "${phone.events}")
        assertEquals(BURST + 2, phone.events.count { it is RadioEvent.SegmentReceived }, "${phone.events}")
        // All GATT work ends before the first frame (architecture §8.1): no request while the setup runs, and the
        // held frames are no burst once they go out after CentralReady.
        assertEquals(emptyList<ConnectionPriority>(), phone.priorities())
    }

    @Test
    fun aLinkUpAloneLeavesThePriorityAlone() = runTest {
        val phone = readyCentral()
        // What a link-up sends within its first second (LINK_HELLO, a keepalive, the first acks), one short of a burst.
        repeat(BURST - 1) { assertEquals(WriteResult.Sent, phone.radio.write(remote, ByteArray(10))) }
        advanceTimeBy(10_000)

        // Before (3 segments within 1 s): every link-up and reconnect went to HIGH and back 5 s later.
        assertEquals(emptyList<ConnectionPriority>(), phone.priorities())
    }

    @Test
    fun keepalivesAloneLeaveThePriorityAlone() = runTest {
        val phone = readyCentral()
        repeat(3) {
            phone.radio.write(remote, ByteArray(10)) // one LINK_KEEPALIVE segment after 20 s idle
            advanceTimeBy(20_000)
        }

        assertEquals(emptyList<ConnectionPriority>(), phone.priorities())
    }

    @Test
    fun aConnectionThatEndsAtHighIsNotLoweredAfterwards() = runTest {
        val phone = readyCentral()
        repeat(BURST) { phone.radio.write(remote, ByteArray(10)) }
        phone.engine.killApp()
        advanceTimeBy(10_000)

        // The BALANCED request would go to a connection that no longer exists (or to the next one on that address).
        assertEquals(listOf(ConnectionPriority.High), phone.priorities())
    }

    // --- the log line the device-run scripts count (report.py) ------------------------------------------------

    @Test
    fun aPriorityRequestLogsOneLineInTheScriptsFormat() {
        assertEquals(
            "priority request HIGH call=ok",
            priorityRequestLine(ConnectionPriority.High, failure = null),
        )
        assertEquals(
            "priority request BALANCED call=threw error=IllegalStateException",
            priorityRequestLine(ConnectionPriority.Balanced, IllegalStateException("refused")),
        )
        // The pattern the scripts match; a change here is a change to report.py too. No device address: device
        // identifiers are never logged.
        val scripts = Regex("""priority request (HIGH|BALANCED|LOW) call=(ok|threw)( error=\S+)?""")
        ConnectionPriority.entries.forEach { priority ->
            assertTrue(scripts.matches(priorityRequestLine(priority, null)), "$priority")
            assertTrue(scripts.matches(priorityRequestLine(priority, RuntimeException())), "$priority")
        }
    }

    // --- Bluetooth on or off -----------------------------------------------------------------------------------

    /** Blue Falcon starts with NotReady on both platforms, and on iOS the true state comes a little later. */
    @Test
    fun offIsSaidOnlyWhenItStays() = runTest {
        suspend fun said(change: suspend (FakeEngine) -> Unit): List<Pair<Long, Boolean>> {
            val start = currentTime
            val engine =
                FakeEngine(backgroundScope, { currentTime }).apply {
                    managerState.value = BluetoothManagerState.NotReady
                }
            val radio =
                BlueFalconRadio(
                    engine,
                    FakeServer(),
                    backgroundScope,
                    engineDiscoversOnConnect = true,
                    clock = { currentTime },
                )
            val said = ArrayList<Pair<Long, Boolean>>()
            backgroundScope.launch {
                radio.events.collect { if (it is RadioEvent.AdapterChanged) said += currentTime - start to it.on }
            }
            change(engine)
            delay(5_000)
            return said
        }

        assertEquals(listOf(1_000L to false), said {}, "off at the start is said")
        assertEquals(
            listOf(50L to true),
            said {
                delay(50)
                it.managerState.value = BluetoothManagerState.Ready
            },
        )
        assertEquals(
            listOf(1_000L to false, 1_500L to true, 1_600L to false),
            said {
                delay(1_500)
                it.managerState.value = BluetoothManagerState.Ready
                delay(100)
                it.managerState.value = BluetoothManagerState.NotReady
            },
            "later it is said at once",
        )
    }

    // --- the phone ---------------------------------------------------------------------------------------------

    private class Central(test: TestScope) {
        private val clock = MonotonicClock { test.currentTime }
        val engine = FakeEngine(test.backgroundScope, clock::nowMs).apply { appRunning = true }
        val radio =
            BlueFalconRadio(engine, FakeServer(), test.backgroundScope, engineDiscoversOnConnect = true, clock = clock)
        val events = ArrayList<RadioEvent>()

        init {
            test.backgroundScope.launch { radio.events.collect { events += it } }
            test.runCurrent()
        }

        fun priorities(): List<ConnectionPriority> = engine.priorityRequests.map { it.second }
    }

    /** Our phone as a central with its connection to [FakeEngine.REMOTE] set up (CentralReady out). */
    private fun TestScope.readyCentral(): Central {
        val phone = Central(this)
        phone.radio.connect(remote)
        advanceTimeBy(2_000)
        check(phone.events.any { it is RadioEvent.CentralReady }) { "${phone.events}" }
        return phone
    }

    private data class Peripheral(val server: FakeServer, val radio: BlueFalconRadio, val session: FakeServer.Session)

    /** Our phone as a peripheral, advertising, with one subscribed central at [ADDRESS] (PeripheralReady out). */
    private fun TestScope.readyPeripheral(): Peripheral {
        val clock = MonotonicClock { currentTime }
        val server = FakeServer()
        val engine = FakeEngine(backgroundScope, clock::nowMs).apply { peripherals.value = emptySet() }
        val radio = BlueFalconRadio(engine, server, backgroundScope, engineDiscoversOnConnect = true, clock = clock)
        val events = ArrayList<RadioEvent>()
        backgroundScope.launch { radio.events.collect { events += it } }
        radio.startAdvertising()
        advanceTimeBy(100)
        val session = server.accept(ADDRESS)
        session.subscriptions.value = setOf(GattCharacteristicId(GattProfile.TX))
        advanceTimeBy(100)
        check(events.any { it is RadioEvent.PeripheralReady }) { "$events" }
        return Peripheral(server, radio, session)
    }

    private companion object {
        const val ADDRESS = "42:2C:2E:34:23:6A"
        val OTHER = PeripheralSessionId("5D:11:0A:7E:42:01")

        /** Segments within 1 s that make a burst; BlueFalconRadio.PRIORITY_BURST_SEGMENTS. */
        const val BURST = 6

        /** The review's 5-10 s; BlueFalconRadio.WRITE_WAIT_BUDGET_MS is 8 s. */
        val BUDGET_RANGE = 5_000L..10_000L

        /** Past Blue Falcon's 10 s notification deadline, not much later; NOTIFY_WAIT_BUDGET_MS is 10.5 s. */
        val NOTIFY_BUDGET_RANGE = 10_001L..12_000L
    }
}
