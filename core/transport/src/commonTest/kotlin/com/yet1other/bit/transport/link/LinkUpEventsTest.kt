package com.yet1other.bit.transport.link

import com.yet1other.bit.common.state.MonotonicClock
import com.yet1other.bit.common.state.RandomBytes
import com.yet1other.bit.transport.Channel
import com.yet1other.bit.transport.LinkId
import com.yet1other.bit.transport.LinkRole
import com.yet1other.bit.transport.LinkUpEvent
import com.yet1other.bit.transport.LinkUpPhase
import com.yet1other.bit.transport.LinkUpPhase.AdvertisementSeen
import com.yet1other.bit.transport.LinkUpPhase.ConnectStarted
import com.yet1other.bit.transport.LinkUpPhase.GattReady
import com.yet1other.bit.transport.LinkUpPhase.Ready
import com.yet1other.bit.transport.PeerId
import com.yet1other.bit.transport.frame.CloseReason
import com.yet1other.bit.transport.frame.ControlFrame
import com.yet1other.bit.transport.frame.Segments
import com.yet1other.bit.transport.radio.BleRadio
import com.yet1other.bit.transport.radio.RadioDeviceRef
import com.yet1other.bit.transport.radio.RadioEvent
import com.yet1other.bit.transport.radio.WriteResult
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.channels.Channel as KChannel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.currentTime
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

/** The link manager over a radio the test scripts event by event. */
@OptIn(ExperimentalCoroutinesApi::class)
class LinkUpEventsTest {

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

        override suspend fun write(ref: RadioDeviceRef, segment: ByteArray) = WriteResult.Sent
    }

    private inner class Phone(private val test: TestScope) {
        private val radio = ScriptedRadio()
        private val seen = mutableListOf<LinkUpEvent>()

        init {
            // Backoff jitter: 0x80 is the middle, so the first backoff is 1 s (and 1 ms of rounding at most).
            val random = RandomBytes { size -> ByteArray(size).also { it[0] = 0x80.toByte() } }
            val clock = MonotonicClock { test.currentTime }
            val links = DefaultLinkManager(PeerId(1), radio, test.backgroundScope, clock, random)
            test.backgroundScope.launch { links.linkUps.collect { seen += it } }
            test.runCurrent()
            links.start()
            on(0, RadioEvent.AdapterChanged(true))
        }

        /** The link manager gets [events] at [timeMs]. */
        fun on(timeMs: Long, vararg events: RadioEvent) {
            test.advanceTimeBy(timeMs - test.currentTime)
            events.forEach { radio.channel.trySend(it) }
            test.runCurrent()
        }

        fun control(timeMs: Long, ref: RadioDeviceRef, frame: ControlFrame) =
            on(
                timeMs,
                *Segments.split(Channel.Control, ControlFrame.encode(frame), 100, 0)
                    .map { RadioEvent.SegmentReceived(ref, it) }
                    .toTypedArray(),
            )

        fun hello(timeMs: Long, ref: RadioDeviceRef, from: PeerId = PeerId(2)) =
            control(timeMs, ref, ControlFrame.Hello(1, 1, from, ByteArray(ControlFrame.NONCE_SIZE), 0, 2048))

        fun linkUpAsCentral() {
            on(0, RadioEvent.Advertised(remote, 0), RadioEvent.Discovered(remote))
            on(100, RadioEvent.CentralConnected(remote), RadioEvent.CentralReady(remote, 100, atMs = 100))
            hello(200, remote)
        }

        fun take(): List<LinkUpEvent> = seen.toList().also { seen.clear() }
    }

    private fun central(link: Long, phase: LinkUpPhase, atMs: Long) =
        LinkUpEvent(LinkId(link), phase, LinkRole.Central, atMs)

    private fun peripheral(link: Long, phase: LinkUpPhase, atMs: Long) =
        LinkUpEvent(LinkId(link), phase, LinkRole.Peripheral, atMs)

    @Test
    fun aCentralReconnectHasEveryPhaseAtTheTimeItHappened() = runTest {
        val phone = Phone(this)
        phone.linkUpAsCentral()
        assertEquals(
            listOf(
                central(1, AdvertisementSeen, 0),
                central(1, ConnectStarted, 0),
                central(1, GattReady, 100),
                central(1, Ready, 200),
            ),
            phone.take(),
        )

        phone.on(9_000, RadioEvent.Discovered(remote)) // the neighbor advertises while linked, too
        phone.on(10_000, RadioEvent.Disconnected(remote))
        // Seen at 10 050; the throttled Discovered comes at 10 600. The backoff ends at 11 000.
        phone.on(10_060, RadioEvent.Advertised(remote, atMs = 10_050))
        phone.on(10_600, RadioEvent.Discovered(remote))
        phone.on(11_200, RadioEvent.CentralConnected(remote))
        // The radio was ready at 11 400 and the link manager hears of it 30 ms later.
        phone.on(11_430, RadioEvent.CentralReady(remote, 100, atMs = 11_400))
        phone.hello(11_500, remote)

        assertEquals(
            listOf(
                central(2, AdvertisementSeen, 10_050),
                central(2, ConnectStarted, 11_000),
                central(2, GattReady, 11_400),
                central(2, Ready, 11_500),
            ),
            phone.take(),
        )
    }

    @Test
    fun aReconnectAfterBackoffWithoutANewAdvertisementHasNoAdvertisementPhase() = runTest {
        val phone = Phone(this)
        phone.linkUpAsCentral()
        phone.on(9_000, RadioEvent.Discovered(remote)) // the sighting the backoff reconnects on
        phone.take()

        phone.on(10_000, RadioEvent.Disconnected(remote))
        phone.on(11_200, RadioEvent.CentralConnected(remote), RadioEvent.CentralReady(remote, 100, atMs = 11_200))
        phone.hello(11_300, remote)

        assertEquals(
            listOf(central(2, ConnectStarted, 11_000), central(2, GattReady, 11_200), central(2, Ready, 11_300)),
            phone.take(),
        )
    }

    @Test
    fun anAdvertisementCountsForOneConnectAttemptOnly() = runTest {
        val phone = Phone(this)
        phone.on(0, RadioEvent.Discovered(remote))
        phone.on(500, RadioEvent.GattFailed(remote, "test"))
        phone.on(2_000)

        assertEquals(
            listOf(central(1, AdvertisementSeen, 0), central(1, ConnectStarted, 0), central(2, ConnectStarted, 1_500)),
            phone.take(),
        )
    }

    @Test
    fun anAdvertisementFromBeforeACloseOnPurposeIsNotUsedForTheNextLink() = runTest {
        val phone = Phone(this)
        phone.linkUpAsCentral()
        phone.on(5_000, RadioEvent.Discovered(remote))
        phone.take()

        phone.control(6_000, remote, ControlFrame.Close(CloseReason.Shutdown))
        phone.on(30_000, RadioEvent.Disconnected(remote))
        phone.on(31_000, RadioEvent.Discovered(remote))

        assertEquals(listOf(central(2, AdvertisementSeen, 31_000), central(2, ConnectStarted, 31_000)), phone.take())
    }

    @Test
    fun thePeripheralSideHasOnlyThePhasesItCanSee() = runTest {
        val phone = Phone(this)
        phone.on(1_000, RadioEvent.PeripheralReady(session, 100, atMs = 990))
        phone.hello(1_100, session)

        phone.on(5_000, RadioEvent.Disconnected(session))
        phone.on(7_000, RadioEvent.PeripheralReady(session, 100)) // a radio that takes no times
        phone.hello(7_100, session)

        assertEquals(
            listOf(
                peripheral(1, GattReady, 990),
                peripheral(1, Ready, 1_100),
                peripheral(2, GattReady, 7_000),
                peripheral(2, Ready, 7_100),
            ),
            phone.take(),
        )
    }

    @Test
    fun aFailedConnectToTheOldAddressKeepsTheFirstSightingOfTheNewOne() = runTest {
        val phone = Phone(this)
        phone.linkUpAsCentral()
        phone.take()
        val newAddress = RadioDeviceRef.Remote("new address")

        phone.on(3_000, RadioEvent.Disconnected(remote)) // the connect to the old address starts at 4 000
        phone.on(5_000, RadioEvent.Advertised(newAddress, atMs = 5_000), RadioEvent.Discovered(newAddress))
        phone.on(13_900, RadioEvent.GattFailed(remote, "timeout"))
        phone.on(14_000, RadioEvent.Advertised(newAddress, atMs = 14_000))
        phone.on(14_500, RadioEvent.Discovered(newAddress))

        assertEquals(
            listOf(
                central(2, ConnectStarted, 4_000),
                central(3, AdvertisementSeen, 5_000),
                central(3, ConnectStarted, 14_500),
            ),
            phone.take(),
        )
    }

    @Test
    fun anUnrelatedPeerThatLeavesDuringABackoffKeepsTheSighting() = runTest {
        val phone = Phone(this)
        phone.linkUpAsCentral()
        phone.on(300, RadioEvent.PeripheralReady(session, 100))
        phone.hello(400, session, from = PeerId(3))
        phone.take()

        phone.on(1_000, RadioEvent.Disconnected(remote))
        phone.on(1_200, RadioEvent.Advertised(remote, atMs = 1_200))
        phone.on(1_500, RadioEvent.Disconnected(session))
        phone.on(3_000)

        assertEquals(listOf(central(3, AdvertisementSeen, 1_200), central(3, ConnectStarted, 2_000)), phone.take())
    }

    @Test
    fun aLostPeripheralLinkForgetsTheSightingsOfTheSameNeighbor() = runTest {
        val phone = Phone(this)
        phone.linkUpAsCentral()
        phone.on(1_000, RadioEvent.Disconnected(remote))
        phone.on(1_100, RadioEvent.PeripheralReady(session, 100)) // now the neighbor is the central
        phone.hello(1_200, session)
        phone.on(5_000, RadioEvent.Discovered(remote))
        phone.take()

        phone.on(10_000, RadioEvent.Disconnected(session))
        phone.on(10_500, RadioEvent.Discovered(remote))

        assertEquals(listOf(central(3, AdvertisementSeen, 10_500), central(3, ConnectStarted, 10_500)), phone.take())
    }

    @Test
    fun aSightingHandledWhileBluetoothIsOffIsForgotten() = runTest {
        val phone = Phone(this)
        phone.on(1_000, RadioEvent.AdapterChanged(false))
        phone.on(1_010, RadioEvent.Advertised(remote, atMs = 999))

        phone.on(11_000, RadioEvent.AdapterChanged(true))
        phone.on(12_000, RadioEvent.Discovered(remote))

        assertEquals(listOf(central(1, AdvertisementSeen, 12_000), central(1, ConnectStarted, 12_000)), phone.take())
    }

    @Test
    fun aReopenedLinkHasGattReadyAtTheHelloAndReadyAtTheNeighborsNextFrame() = runTest {
        val phone = Phone(this)
        phone.on(1_000, RadioEvent.PeripheralReady(session, 100))
        phone.hello(1_100, session)
        phone.take()

        val nonce = ByteArray(ControlFrame.NONCE_SIZE) { 1 }
        phone.control(5_000, session, ControlFrame.Hello(1, 1, PeerId(2), nonce, 0, 2048))
        phone.control(5_080, session, ControlFrame.KeepAlive) // ADR-031: the neighbor's KEEPALIVE at Ready

        assertEquals(listOf(peripheral(2, GattReady, 5_000), peripheral(2, Ready, 5_080)), phone.take())
    }
}
