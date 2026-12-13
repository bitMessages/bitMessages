package com.yet1other.bit.messaging.inbox

import com.yet1other.bit.common.AppDispatchers
import com.yet1other.bit.common.bytes.Decoded
import com.yet1other.bit.common.state.WallClock
import com.yet1other.bit.database.AppDatabase
import com.yet1other.bit.database.di.DatabaseDaos
import com.yet1other.bit.database.driver.DriverResult
import com.yet1other.bit.messaging.MessageId
import com.yet1other.bit.messaging.inner.InnerPayload
import com.yet1other.bit.protocol.EstablishedPeer
import com.yet1other.bit.protocol.InboundPayload
import com.yet1other.bit.protocol.SessionCounters
import com.yet1other.bit.protocol.SessionLayer
import com.yet1other.bit.protocol.SessionSendResult
import com.yet1other.bit.testing.inMemoryDatabaseDriverFactory
import com.yet1other.bit.transport.LinkId
import com.yet1other.bit.transport.PeerId
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Owed DELIVERY_ACKs and link losses (P2): sent again when the link that carried them is gone, rows kept until
 * the hop ack (ADR-028), refusals counted.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class InboxTest {

    private val peer = PeerId(0x1111)
    private val message = MessageId(1, 2)

    /**
     * Hands out packet ids 1, 2, ... on [link]; [gate] holds a send as if the session owner were busy. Like the
     * mesh, it picks only a Ready link ([ready]) and says NoRoute otherwise.
     */
    private class FakeSession(private val ready: () -> Set<LinkId>) : SessionLayer {
        val inbound = MutableSharedFlow<InboundPayload>()
        val sentAcks = mutableListOf<List<MessageId>>()
        var link = LinkId(1)
        var refuse: SessionSendResult? = null
        var gate: CompletableDeferred<Unit>? = null
        private var nextPacket = 1L

        override suspend fun send(to: PeerId, inner: ByteArray): SessionSendResult {
            val on = link // the mesh picks the link when the send is queued
            if (on !in ready()) return SessionSendResult.NoRoute
            gate?.await()
            refuse?.let { return it }
            val ack = (InnerPayload.decode(inner) as Decoded.Ok).value as InnerPayload.DeliveryAck
            sentAcks += ack.messageIds
            return SessionSendResult.Sent(listOf(nextPacket++), on, epoch = 1)
        }

        override val received = inbound
        override val established: StateFlow<Set<PeerId>> = MutableStateFlow(emptySet())
        override fun establishedPeer(peer: PeerId): EstablishedPeer? = null
        override val peers = emptyFlow<EstablishedPeer>()
        override val counters: StateFlow<SessionCounters> = MutableStateFlow(SessionCounters())
    }

    private class Fixture(test: TestScope) {
        val dispatcher = StandardTestDispatcher(test.testScheduler)
        val daos = DatabaseDaos.create(
            AppDatabase((inMemoryDatabaseDriverFactory().create(null) as DriverResult.Ok).driver),
            AppDispatchers(default = dispatcher, io = dispatcher, unconfined = dispatcher),
        )
        /** `LinkManager.links.value.keys`. */
        var ready = setOf(LinkId(1))
        val session = FakeSession { ready }
        val inbox = Inbox(
            CoroutineScope(test.backgroundScope.coroutineContext + dispatcher),
            session,
            daos.chats,
            daos.messages,
            WallClock { 1_800_000_000_000L + test.testScheduler.currentTime },
            readyLinks = { ready },
        ) {}
    }

    private suspend fun TestScope.deliver(f: Fixture) {
        val inner = InnerPayload.encode(InnerPayload.PrivateMessage(message, senderSeq = 1, sentAtMs = 1_800_000_000_000L, text = "hi"))
        f.session.inbound.emit(InboundPayload(peer, hops = 0, ingress = LinkId(1), inner = inner))
        advanceTimeBy(300) // the ack batch is flushed after 200 ms
        runCurrent()
    }

    /** The peer's message arrives and its ack goes out on link 1 (packet 1). */
    private suspend fun TestScope.received(): Fixture {
        val f = Fixture(this)
        runCurrent()
        deliver(f)
        assertEquals(listOf(listOf(message)), f.session.sentAcks)
        return f
    }

    private suspend fun Fixture.owed() = daos.messages.pendingAcks(peer.toBytes()).size

    private val Fixture.resent get() = inbox.counters.value.acksResentOnLinkDrop

    @Test
    fun theLinkThatCarriedAnUnackedAckIsGoneSoTheAckGoesOutAgain() = runTest {
        val f = received()
        f.session.link = LinkId(2)
        f.ready = setOf(LinkId(2))

        f.inbox.linksChanged()
        runCurrent()

        assertEquals(listOf(listOf(message), listOf(message)), f.session.sentAcks)
        assertEquals(1, f.resent)
        assertEquals(1, f.owed(), "ADR-028: the row stays until a DELIVERY_ACK carrying it is hop-acked")

        f.inbox.onHopAck(listOf(2))
        runCurrent()
        assertEquals(0, f.owed())
    }

    @Test
    fun anotherLinkGoingOrComingChangesNothing() = runTest {
        val f = received()
        f.ready = setOf(LinkId(1), LinkId(3))
        f.inbox.linksChanged()
        runCurrent()
        f.ready = setOf(LinkId(1))
        f.inbox.linksChanged()
        advanceTimeBy(10_000) // past the gone-link check too
        runCurrent()

        assertEquals(1, f.session.sentAcks.size)
        assertEquals(0, f.resent)
        assertEquals(1, f.owed())
    }

    @Test
    fun anAckHopAckedBeforeTheLinkWentIsNotSentAgain() = runTest {
        val f = received()
        f.inbox.onHopAck(listOf(1))
        runCurrent()
        assertEquals(0, f.owed())

        f.ready = emptySet()
        f.inbox.linksChanged()
        advanceTimeBy(10_000)
        runCurrent()

        assertEquals(1, f.session.sentAcks.size)
        assertEquals(0, f.resent)
    }

    @Test
    fun aHopAckForAnUnknownPacketDeletesNothing() = runTest {
        val f = received()
        f.inbox.onHopAck(listOf(99))
        runCurrent()
        assertEquals(1, f.owed())
    }

    @Test
    fun aLinkThatWentWhileTheAckWaitedForTheSessionOwnerIsCaught() = runTest {
        val f = received()
        f.inbox.onHopAck(listOf(1))
        runCurrent()
        // A duplicate of the message: acked again, and the send waits for the session owner.
        val gate = CompletableDeferred<Unit>()
        f.session.gate = gate
        deliver(f)
        assertEquals(1, f.owed(), "the duplicate is owed an ack again")

        f.ready = setOf(LinkId(2)) // link 1 goes while the send is held: nothing in flight on it yet
        f.inbox.linksChanged()
        runCurrent()
        f.session.link = LinkId(2)
        gate.complete(Unit) // the held send returns Sent on link 1, which is gone
        runCurrent()

        assertEquals(3, f.session.sentAcks.size, "first ack, the duplicate's ack, and that one again on link 2")
        assertEquals(1, f.resent)
        assertEquals(1L, f.inbox.counters.value.duplicateMessagesReceived)
    }

    @Test
    fun aLinkThatCameAndWentBetweenTwoSamplesIsCaughtByTheCheck() = runTest {
        // `links` is conflated: {} → {L1} → {} may reach the collector as nothing at all, so no linksChanged.
        val f = received()
        f.ready = setOf(LinkId(2))
        f.session.link = LinkId(2)
        advanceTimeBy(4_000)
        runCurrent()
        assertEquals(1, f.session.sentAcks.size, "not before the check")

        advanceTimeBy(1_500)
        runCurrent()

        assertEquals(2, f.session.sentAcks.size)
        assertEquals(1, f.resent)
        assertEquals(1, f.owed())
    }

    @Test
    fun aRefusedAckIsCountedAndItsRowKept() = runTest {
        for (refusal in listOf(SessionSendResult.Backpressure, SessionSendResult.NoRoute, SessionSendResult.NoSession)) {
            val f = Fixture(this)
            runCurrent()
            f.session.refuse = refusal
            deliver(f)
            advanceTimeBy(10_000)
            runCurrent()

            val c = f.inbox.counters.value
            val byReason = mapOf(
                SessionSendResult.Backpressure to c.acksNotSentBackpressure,
                SessionSendResult.NoRoute to c.acksNotSentNoRoute,
                SessionSendResult.NoSession to c.acksNotSentNoSession,
            )
            assertEquals(byReason.mapValues { (reason, _) -> if (reason == refusal) 1L else 0L }, byReason, "$refusal: its own counter only")
            assertEquals(0, c.acksSent)
            assertEquals(0, f.resent, "no retry before M3")
            assertEquals(1, f.owed())
        }
    }

    @Test
    fun typingThatCameOverARelayIsDropped() = runTest {
        val f = Fixture(this)
        runCurrent()
        val start = InnerPayload.encode(InnerPayload.Typing(true))

        f.session.inbound.emit(InboundPayload(peer, hops = 1, ingress = LinkId(1), inner = start))
        runCurrent()
        assertEquals(emptySet(), f.inbox.typing.value, "typing is told only over a direct link")

        f.session.inbound.emit(InboundPayload(peer, hops = 0, ingress = LinkId(1), inner = start))
        runCurrent()
        assertEquals(setOf(peer), f.inbox.typing.value)
    }
}
