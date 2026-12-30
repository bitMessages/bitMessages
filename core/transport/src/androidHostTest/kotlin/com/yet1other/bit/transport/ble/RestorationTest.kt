package com.yet1other.bit.transport.ble

import com.yet1other.bit.common.state.MonotonicClock
import com.yet1other.bit.common.state.RandomBytes
import com.yet1other.bit.transport.Channel
import com.yet1other.bit.transport.PeerId
import com.yet1other.bit.transport.frame.ControlFrame
import com.yet1other.bit.transport.frame.Segments
import com.yet1other.bit.transport.link.DefaultLinkManager
import dev.bluefalcon.core.BluetoothManagerState
import dev.bluefalcon.peripheral.GattCharacteristicId
import dev.bluefalcon.peripheral.GattCharacteristicWriteRequest
import dev.bluefalcon.peripheral.GattServiceId
import dev.bluefalcon.peripheral.PeripheralManagerState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

/** iOS launched the app again and hands back the scan and the GATT server that it kept (ADR-059). */
@OptIn(ExperimentalCoroutinesApi::class)
class RestorationTest {

    @Test
    fun aRestoredScanIsReplacedByOneFreshScan() = runTest {
        val phone = Relaunched(this)
        phone.engine.restoreScan()
        phone.links.start()
        runCurrent()
        assertTrue(phone.engine.scans.isEmpty(), "Bluetooth is not on yet: the restored scan goes on")
        assertTrue(phone.engine.isScanning)

        phone.bluetoothComesOn()
        advanceTimeBy(60_000)

        assertEquals(1, phone.engine.scans.size)
        assertTrue(phone.engine.isScanning)
    }

    @Test
    fun aRestoredScanThatNobodyWantsEndsThoughBluetoothComesOnLater() = runTest {
        val phone = Relaunched(this)
        phone.engine.restoreScan()

        phone.radio.stopScan()
        advanceTimeBy(300)
        phone.bluetoothComesOn()
        advanceTimeBy(60_000)

        assertFalse(phone.engine.isScanning)
        assertTrue(phone.engine.scans.isEmpty())
    }

    @Test
    fun aKeptCentralGetsANewLinkOnTheServerMadeAtLaunch() = runTest {
        val phone = Relaunched(this)
        val central = phone.server.keep("A")
        phone.radio.startAdvertising() // at launch, before the mesh and before the engine knows that Bluetooth is on
        runCurrent()
        phone.helloFrom(central) // the write that iOS launched us for
        advanceTimeBy(300)

        phone.links.start()
        phone.bluetoothComesOn()
        advanceTimeBy(5_000)

        assertEquals(1, phone.server.starts, "a second start would drop the central")
        assertEquals(0, phone.server.stops)
        assertTrue(central.connected)
        assertEquals(1, phone.links.links.value.size)
        assertTrue(central.received.isNotEmpty(), "our LINK_HELLO: the neighbor learns that this is a new link")
    }

    @Test
    fun theServerKeepsItsNameThroughARestart() = runTest {
        val phone = Relaunched(this)
        phone.bluetoothComesOn()
        phone.links.start()
        advanceTimeBy(1_000)
        phone.engine.managerState.value = BluetoothManagerState.NotReady
        advanceTimeBy(1_000)
        phone.bluetoothComesOn()
        advanceTimeBy(1_000)

        assertEquals(PeripheralManagerState.Running, phone.server.state.value)
        assertEquals(listOf<String?>(NAME, NAME), phone.server.names)
    }

    private class Relaunched(test: TestScope) {
        private val clock = MonotonicClock { test.currentTime }
        val engine =
            FakeEngine(test.backgroundScope, clock::nowMs).apply {
                peripherals.value = emptySet()
                managerState.value = BluetoothManagerState.NotReady // CoreBluetooth answers a little later
            }
        val server = FakeServer().apply { canDisconnect = false }
        val radio =
            BlueFalconRadio(
                engine,
                server,
                test.backgroundScope,
                clock = clock,
                reportsOncePerScan = true,
                serverRestorationId = NAME,
            )
        val links =
            DefaultLinkManager(PeerId(1), radio, test.backgroundScope, clock, RandomBytes { ByteArray(it) { 0x40 } })

        init {
            test.runCurrent()
        }

        fun bluetoothComesOn() {
            engine.managerState.value = BluetoothManagerState.Ready
        }

        suspend fun helloFrom(session: FakeServer.Session) {
            val hello =
                ControlFrame.Hello(1, 1, PeerId(2), ByteArray(ControlFrame.NONCE_SIZE) { 1 }, 0, Segments.MAX_FRAME)
            Segments.split(Channel.Control, ControlFrame.encode(hello), 182, 0).forEach {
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
    }

    private companion object {
        const val NAME = "server"
    }
}
