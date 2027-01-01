package com.yet1other.bit.transport.ble

import com.yet1other.bit.transport.CapturedLog
import com.yet1other.bit.transport.radio.RadioDeviceRef
import dev.bluefalcon.core.BluetoothManagerState
import dev.bluefalcon.peripheral.GattCharacteristicId
import dev.bluefalcon.peripheral.PeripheralManagerState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

/**
 * A start of the GATT server that fails with Bluetooth on: on an iPhone, the first one after an emergency wipe. Nothing
 * else asks for the server again, so the radio does.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class StartRetryTest {

    @Test
    fun aFailedStartIsTriedAgain() = runTest {
        val server = FakeServer().apply { failStarts = 1 }
        val radio = radio(server)

        radio.startAdvertising()
        advanceTimeBy(1_000)

        assertEquals(PeripheralManagerState.Running, server.state.value)
        assertEquals(2, server.starts)
    }

    @Test
    fun theStartAfterTheMeshWasOffIsTriedAgainToo() = runTest {
        val server = FakeServer()
        val radio = radio(server)
        radio.startAdvertising()
        advanceTimeBy(1_000)
        radio.stopAdvertising()
        advanceTimeBy(1_000)

        server.failStarts = 2
        radio.startAdvertising()
        advanceTimeBy(10_000)

        assertEquals(PeripheralManagerState.Running, server.state.value)
        assertEquals(4, server.starts)
    }

    @Test
    fun theRetriesEndAfterFiveStarts() = runTest {
        val server = FakeServer().apply { failStarts = 100 }
        val radio = radio(server)

        radio.startAdvertising()
        advanceTimeBy(60_000)

        assertEquals(5, server.starts)
    }

    @Test
    fun aStopEndsTheRetries() = runTest {
        val server = FakeServer().apply { failStarts = 100 }
        val radio = radio(server)
        radio.startAdvertising()
        advanceTimeBy(100)

        radio.stopAdvertising()
        advanceTimeBy(60_000)

        assertEquals(1, server.starts)
        assertEquals(PeripheralManagerState.Stopped, server.state.value)
    }

    @Test
    fun aNewStartTakesTheRetriesOver() = runTest {
        val server = FakeServer().apply { failStarts = 100 }
        val radio = radio(server)
        radio.startAdvertising()
        advanceTimeBy(100)

        radio.startAdvertising()
        advanceTimeBy(60_000)

        assertEquals(6, server.starts, "one start of the first request, five of the second")
    }

    @Test
    fun noRetryWhileBluetoothIsOff() = runTest {
        val server = FakeServer().apply { failStarts = 100 }
        val engine = FakeEngine(backgroundScope) { currentTime }
        val radio = radio(server, engine)
        radio.startAdvertising()
        advanceTimeBy(100)

        engine.managerState.value = BluetoothManagerState.NotReady
        advanceTimeBy(60_000)

        assertEquals(1, server.starts)
    }

    @Test
    fun theFirstStartOfAProcessUsesTheName() = runTest {
        val server = FakeServer()
        val radio = radio(server, name = NAME)

        radio.startAdvertising()
        advanceTimeBy(1_000)

        assertEquals(listOf<String?>(NAME), server.names)
    }

    @Test
    fun aRefusedNameIsLeftOutOnTheNextTry() = runTest {
        val server = FakeServer().apply { refusesName = true }
        val radio = radio(server, name = NAME)

        radio.startAdvertising()
        runCurrent()

        assertEquals(PeripheralManagerState.Running, server.state.value, "no wait before the try without the name")
        assertEquals(listOf(NAME, null), server.names)
    }

    @Test
    fun afterBluetoothWentOffAndOnTheRefusedNameIsLeftOutToo() = runTest {
        val server = FakeServer()
        val engine = FakeEngine(backgroundScope) { currentTime }
        val radio = radio(server, engine, name = NAME)
        radio.startAdvertising()
        advanceTimeBy(100)

        server.refusesName = true
        engine.managerState.value = BluetoothManagerState.NotReady
        advanceTimeBy(100)
        engine.managerState.value = BluetoothManagerState.Ready
        radio.startAdvertising() // the link manager, on "Bluetooth is on"
        runCurrent()

        assertEquals(PeripheralManagerState.Running, server.state.value)
        assertEquals(listOf(NAME, NAME, null), server.names)
    }

    @Test
    fun theLogSaysWhichStartWorked() = runTest {
        val server = FakeServer()
        val radio = radio(server, name = NAME)
        val log = CapturedLog()

        log.capture {
            radio.startAdvertising()
            advanceTimeBy(100)
            radio.stopAdvertising()
            advanceTimeBy(1_000)
            server.refusesName = true
            radio.startAdvertising()
            advanceTimeBy(100)
        }

        assertEquals(
            listOf(
                "GATT server started with its restoration identifier",
                "GATT server started without its restoration identifier; iOS will not hand it back",
            ),
            log.lines.filter { it.startsWith("GATT server started") },
        )
    }

    @Test
    fun aLaterStartTriesTheNameAgain() = runTest {
        val server = FakeServer().apply { refusesName = true }
        val radio = radio(server, name = NAME)
        radio.startAdvertising()
        advanceTimeBy(1_000)
        radio.stopAdvertising()
        advanceTimeBy(1_000)

        radio.startAdvertising()
        advanceTimeBy(1_000)

        assertEquals(PeripheralManagerState.Running, server.state.value)
        assertEquals(listOf(NAME, null, NAME, null), server.names)
    }

    @Test
    fun theRestartForAStuckLaneLeavesARefusedNameOutToo() = runTest {
        val server = FakeServer()
        val radio = radio(server, name = NAME)
        radio.startAdvertising()
        advanceTimeBy(100)
        val session = server.accept(ADDRESS)
        session.subscriptions.value = setOf(GattCharacteristicId(GattProfile.TX))
        advanceTimeBy(100)

        server.refusesName = true
        server.failNextNotify = IllegalStateException("retire the ambiguous native callback lane")
        radio.write(RadioDeviceRef.Session(ADDRESS), ByteArray(10))
        runCurrent()

        assertEquals(PeripheralManagerState.Running, server.state.value)
        assertEquals(listOf(NAME, NAME, null), server.names)
    }

    private fun TestScope.radio(
        server: FakeServer,
        engine: FakeEngine = FakeEngine(backgroundScope) { currentTime },
        name: String? = null,
    ): BlueFalconRadio {
        val radio =
            BlueFalconRadio(
                engine,
                server,
                backgroundScope,
                clock = { currentTime },
                serverRestorationId = name,
            )
        runCurrent()
        return radio
    }

    private companion object {
        const val NAME = "server"
        const val ADDRESS = "42:2C:2E:34:23:6A"
    }
}
