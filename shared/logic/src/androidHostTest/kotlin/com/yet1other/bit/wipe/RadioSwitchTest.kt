package com.yet1other.bit.wipe

import com.yet1other.bit.common.state.MonotonicClock
import com.yet1other.bit.common.state.RandomBytes
import com.yet1other.bit.transport.PeerId
import com.yet1other.bit.transport.link.DefaultLinkManager
import com.yet1other.bit.transport.radio.BleRadio
import com.yet1other.bit.transport.radio.RadioDeviceRef
import com.yet1other.bit.transport.radio.RadioEvent
import com.yet1other.bit.transport.radio.WriteResult
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.consumeAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.plus
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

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
    fun events_buffered_before_the_fence_never_reach_the_old_runtime() = runTest {
        val switch = RadioSwitch({ radio }, backgroundScope + UnconfinedTestDispatcher(testScheduler))
        val generation = switch.current()
        generation.startScan()
        // Received from the platform but not yet taken by the runtime, which is busy (or not collecting yet).
        radio.emit(RadioEvent.SegmentReceived(session, byteArrayOf(1)))
        radio.emit(RadioEvent.SegmentReceived(session, byteArrayOf(2)))

        switch.fence()

        val seen = mutableListOf<RadioEvent>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { generation.events.collect { seen += it } }
        assertTrue(seen.isEmpty())
    }

    @Test
    fun a_link_or_a_scan_that_a_racing_command_started_is_closed_after_the_fence() = runTest {
        val switch = RadioSwitch({ radio }, backgroundScope + UnconfinedTestDispatcher(testScheduler))
        val generation = switch.current()
        // The fence runs on another thread while the command is inside the platform call.
        radio.during = { switch.fence() }

        generation.connect(remote)
        assertEquals("disconnect a", radio.calls.last())

        radio.calls.clear()
        val next = switch.next()
        radio.during = { switch.fence() }
        next.startScan()
        assertEquals("stopScan", radio.calls.last())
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

    /** The platform radio says its state only when it changes, so the graph built after a wipe would never hear it. */
    @Test
    fun the_next_generation_gets_the_adapter_state_first_without_a_new_event() = runTest {
        for (on in listOf(true, false)) {
            val radio = RecordingRadio()
            val switch = RadioSwitch({ radio }, backgroundScope + UnconfinedTestDispatcher(testScheduler))
            switch.current().startScan()
            radio.emit(RadioEvent.AdapterChanged(!on))
            radio.emit(RadioEvent.AdapterChanged(on))

            val fresh = switch.next()
            val seen = mutableListOf<RadioEvent>()
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { fresh.events.collect { seen += it } }

            assertEquals(listOf<RadioEvent>(RadioEvent.AdapterChanged(on)), seen)
        }
    }

    @Test
    fun a_next_generation_with_no_adapter_state_yet_gets_nothing() = runTest {
        val switch = RadioSwitch({ radio }, backgroundScope + UnconfinedTestDispatcher(testScheduler))
        switch.current().startScan()

        val fresh = switch.next()
        val seen = mutableListOf<RadioEvent>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { fresh.events.collect { seen += it } }

        assertTrue(seen.isEmpty())
    }

    @Test
    fun the_links_and_sightings_of_a_generation_stay_with_it() = runTest {
        val switch = RadioSwitch({ radio }, backgroundScope + UnconfinedTestDispatcher(testScheduler))
        switch.current().startScan()
        radio.emit(RadioEvent.AdapterChanged(true))
        radio.emit(RadioEvent.Discovered(remote))
        radio.emit(RadioEvent.CentralConnected(remote))
        radio.emit(RadioEvent.PeripheralReady(session, 180))

        val fresh = switch.next()
        val seen = mutableListOf<RadioEvent>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { fresh.events.collect { seen += it } }

        assertEquals(listOf<RadioEvent>(RadioEvent.AdapterChanged(true)), seen)
    }

    @Test
    fun the_mesh_of_the_next_graph_scans_and_advertises() = runTest {
        val switch = RadioSwitch({ radio }, backgroundScope + UnconfinedTestDispatcher(testScheduler))
        switch.current().startScan()
        radio.emit(RadioEvent.AdapterChanged(true))
        val fresh = switch.next()
        radio.calls.clear()

        val links =
            DefaultLinkManager(
                PeerId(1),
                fresh,
                backgroundScope,
                MonotonicClock { currentTime },
                RandomBytes { ByteArray(it) },
            )
        links.start()
        runCurrent()

        assertEquals(setOf("startScan", "startAdvertising"), radio.calls.toSet())
    }

    @Test
    fun no_platform_radio_is_made_until_the_graph_uses_one() {
        var made = 0
        val switch =
            RadioSwitch(
                {
                    made++
                    radio
                },
                kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Unconfined),
            )
        switch.current()
        switch.fence()
        assertEquals(0, made)
    }

    @Test
    fun a_radio_prepared_at_launch_stays_the_only_one_through_a_wipe() = runTest {
        var made = 0
        val switch =
            RadioSwitch(
                {
                    made++
                    radio
                },
                backgroundScope + UnconfinedTestDispatcher(testScheduler),
            )

        switch.prepare(advertise = true)
        assertEquals(1, made)
        assertEquals(listOf("startAdvertising"), radio.calls)

        switch.current().startScan()
        val fresh = switch.next()
        fresh.startScan()
        radio.calls.clear()
        advanceTimeBy(10_000)

        assertEquals(1, made)
        assertTrue(radio.calls.isEmpty(), "the time of the old generation does not stop the new one")
    }

    @Test
    fun what_iOS_handed_back_is_switched_off_when_nobody_asks_for_it() = runTest {
        val switch = RadioSwitch({ radio }, backgroundScope + UnconfinedTestDispatcher(testScheduler))

        switch.prepare(advertise = false)
        assertTrue(radio.calls.isEmpty(), "no server is started that iOS did not keep")
        advanceTimeBy(10_000)

        assertEquals(listOf("stopScan", "stopAdvertising"), radio.calls)
    }

    @Test
    fun what_the_graph_asked_for_stays_on() = runTest {
        val switch = RadioSwitch({ radio }, backgroundScope + UnconfinedTestDispatcher(testScheduler))
        switch.prepare(advertise = true)
        switch.current().startScan()
        switch.current().startAdvertising()
        radio.calls.clear()

        advanceTimeBy(10_000)

        assertTrue(radio.calls.isEmpty())
    }

    @Test
    fun a_wipe_that_goes_on_at_launch_silences_a_prepared_radio_at_once() = runTest {
        val switch = RadioSwitch({ radio }, backgroundScope + UnconfinedTestDispatcher(testScheduler))
        switch.prepare(advertise = true)
        radio.calls.clear()

        switch.fence()

        assertEquals(listOf("stopScan", "stopAdvertising"), radio.calls)
    }
}

/** One collector, like Blue Falcon's radio. */
private class RecordingRadio : BleRadio {
    val calls = mutableListOf<String>()

    /** Runs inside the next start or connect, then is cleared: a fence that races the command. */
    var during: () -> Unit = {}
    private val channel = Channel<RadioEvent>(Channel.UNLIMITED)

    fun emit(event: RadioEvent) {
        channel.trySend(event)
    }

    override val events = channel.consumeAsFlow()

    override fun startScan() {
        race()
        calls += "startScan"
    }

    override fun stopScan() {
        calls += "stopScan"
    }

    override fun startAdvertising() {
        race()
        calls += "startAdvertising"
    }

    override fun stopAdvertising() {
        calls += "stopAdvertising"
    }

    override fun connect(ref: RadioDeviceRef.Remote) {
        race()
        calls += "connect ${ref.id}"
    }

    override fun disconnect(ref: RadioDeviceRef) {
        calls += "disconnect ${ref.id}"
    }

    override suspend fun write(ref: RadioDeviceRef, segment: ByteArray): WriteResult {
        calls += "write"
        return WriteResult.Sent
    }

    private fun race() {
        val fence = during
        during = {}
        fence()
    }
}
