package com.yet1other.bit.transport.ble

import dev.bluefalcon.core.BluetoothManagerState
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

    private fun TestScope.radio(
        server: FakeServer,
        engine: FakeEngine = FakeEngine(backgroundScope) { currentTime },
    ): BlueFalconRadio {
        val radio = BlueFalconRadio(engine, server, backgroundScope, clock = { currentTime })
        runCurrent()
        return radio
    }
}
