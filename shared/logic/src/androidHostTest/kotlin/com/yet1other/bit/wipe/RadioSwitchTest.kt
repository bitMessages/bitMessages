package com.yet1other.bit.wipe

import com.yet1other.bit.transport.radio.BleRadio
import com.yet1other.bit.transport.radio.RadioDeviceRef
import com.yet1other.bit.transport.radio.RadioEvent
import com.yet1other.bit.transport.radio.WriteResult
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.consumeAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.plus
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class RadioSwitchTest {

    private val radio = RecordingRadio()
    private val remote = RadioDeviceRef.Remote("a")
    private val session = RadioDeviceRef.Session("b")

    @Test
    fun a_fence_stops_the_radio_disconnects_open_links_and_drops_what_comes_after() = runTest {
        val switch = RadioSwitch({ radio }, backgroundScope + UnconfinedTestDispatcher(testScheduler))
        val generation = switch.current()
        val seen = mutableListOf<RadioEvent>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { generation.events.collect { seen += it } }

        generation.startScan()
        generation.connect(remote)
        radio.emit(RadioEvent.CentralConnected(remote))
        radio.emit(RadioEvent.PeripheralReady(session, 180))
        radio.calls.clear()

        switch.fence()

        assertEquals(setOf("stopScan", "stopAdvertising", "disconnect a", "disconnect b"), radio.calls.toSet())
        radio.calls.clear()
        generation.startAdvertising()
        generation.connect(remote)
        assertEquals(WriteResult.Disconnected, generation.write(remote, byteArrayOf(1)))
        radio.emit(RadioEvent.SegmentReceived(session, byteArrayOf(2)))
        assertTrue(radio.calls.isEmpty())
        assertEquals(2, seen.size)
    }

    @Test
    fun the_next_generation_gets_the_events_and_the_commands() = runTest {
        val switch = RadioSwitch({ radio }, backgroundScope + UnconfinedTestDispatcher(testScheduler))
        val old = switch.current()
        val oldSeen = mutableListOf<RadioEvent>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { old.events.collect { oldSeen += it } }

        val fresh = switch.next()
        val seen = mutableListOf<RadioEvent>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { fresh.events.collect { seen += it } }
        radio.calls.clear()

        fresh.startScan()
        old.startScan()
        radio.emit(RadioEvent.AdapterChanged(true))

        assertEquals(listOf("startScan"), radio.calls)
        assertEquals(listOf<RadioEvent>(RadioEvent.AdapterChanged(true)), seen)
        assertTrue(oldSeen.isEmpty())
    }

    @Test
    fun no_platform_radio_is_made_until_the_graph_uses_one() {
        var made = 0
        val switch = RadioSwitch({ made++; radio }, kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Unconfined))
        switch.current()
        switch.fence()
        assertEquals(0, made)
    }
}

/** One collector, like Blue Falcon's radio. */
private class RecordingRadio : BleRadio {
    val calls = mutableListOf<String>()
    private val channel = Channel<RadioEvent>(Channel.UNLIMITED)

    fun emit(event: RadioEvent) {
        channel.trySend(event)
    }

    override val events = channel.consumeAsFlow()
    override fun startScan() { calls += "startScan" }
    override fun stopScan() { calls += "stopScan" }
    override fun startAdvertising() { calls += "startAdvertising" }
    override fun stopAdvertising() { calls += "stopAdvertising" }
    override fun connect(ref: RadioDeviceRef.Remote) { calls += "connect ${ref.id}" }
    override fun disconnect(ref: RadioDeviceRef) { calls += "disconnect ${ref.id}" }
    override suspend fun write(ref: RadioDeviceRef, segment: ByteArray): WriteResult {
        calls += "write"
        return WriteResult.Sent
    }
}
