package com.yet1other.bit.messaging.delivery

import app.cash.sqldelight.async.coroutines.awaitAsOne
import com.yet1other.bit.common.AppDispatchers
import com.yet1other.bit.common.state.ActorStateOwner
import com.yet1other.bit.common.state.MonotonicClock
import com.yet1other.bit.common.state.WallClock
import com.yet1other.bit.database.AppDatabase
import com.yet1other.bit.database.di.DatabaseDaos
import com.yet1other.bit.database.driver.DriverResult
import com.yet1other.bit.database.message.model.MessageStatus
import com.yet1other.bit.database.message.model.NewOutgoing
import com.yet1other.bit.messaging.delivery.model.DeliveryStatus
import com.yet1other.bit.messaging.delivery.model.RestoredEntry
import com.yet1other.bit.messaging.model.MessageId
import com.yet1other.bit.protocol.EstablishedPeer
import com.yet1other.bit.protocol.PeerCapabilities
import com.yet1other.bit.protocol.SessionCounters
import com.yet1other.bit.protocol.SessionLayer
import com.yet1other.bit.protocol.SessionSendResult
import com.yet1other.bit.testing.inMemoryDatabaseDriverFactory
import com.yet1other.bit.transport.PeerId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runTest

@OptIn(ExperimentalCoroutinesApi::class)
class DeliveryEngineTest {
    private open class NoSession : SessionLayer {
        override val announced = PeerCapabilities.SUPPORTED

        override suspend fun send(to: PeerId, inner: ByteArray): SessionSendResult = SessionSendResult.NoRoute

        override val received = emptyFlow<Nothing>()
        override val established = MutableStateFlow(emptySet<PeerId>())

        override fun establishedPeer(peer: PeerId): EstablishedPeer? = null

        override val capabilities = MutableStateFlow(emptyMap<PeerId, PeerCapabilities>())
        override val peers = emptyFlow<EstablishedPeer>()
        override val counters = MutableStateFlow(SessionCounters())

        override fun close() = Unit
    }

    /** Nobody reads the Outbox a second time: without this event it is not sent before the next start. */
    @Test
    fun theOutboxReadAtTheStartEntersAlsoAFullMailbox() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val database = AppDatabase((inMemoryDatabaseDriverFactory().create() as DriverResult.Ok).driver)
        val daos =
            DatabaseDaos.create(
                database,
                AppDispatchers(default = dispatcher, io = dispatcher, unconfined = dispatcher),
            )
        val engine =
            DeliveryEngine(
                CoroutineScope(backgroundScope.coroutineContext + dispatcher),
                NoSession(),
                daos.messages,
                MonotonicClock { testScheduler.currentTime },
                WallClock { testScheduler.currentTime },
            )
        repeat(ActorStateOwner.DEFAULT_INBOX) { engine.offer(DeliveryEvent.RouteChanged) }
        assertFalse(engine.offer(DeliveryEvent.RouteChanged), "full")

        val id = MessageId(1, 2)
        // Before the actor's first turn: the mailbox is still full when it asks.
        val restoring =
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
                engine.offerUntilTaken(DeliveryEvent.Restored(listOf(RestoredEntry(id, PeerId(9), sent = false))))
            }
        advanceTimeBy(1_000)
        assertEquals(setOf(id), engine.state.value.entries.keys)
        assertFalse(restoring.isActive)
    }

    /** What the chat shows while a slow link still has the message, or while it waits for its place behind others. */
    @Test
    fun aMessageIsStoredAsSendingWhenItsPeerComesAndNotFirstWhenItWasWritten() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val database = AppDatabase((inMemoryDatabaseDriverFactory().create() as DriverResult.Ok).driver)
        val daos =
            DatabaseDaos.create(
                database,
                AppDispatchers(default = dispatcher, io = dispatcher, unconfined = dispatcher),
            )
        val peer = PeerId(9)
        val chat = daos.chats.ensurePrivateChat(peer.toBytes(), 1)
        val ids = List(DeliveryLimits.WINDOW + 1) { MessageId(1, it.toLong()) }
        for (id in ids) daos.messages.insertOutgoing(
            NewOutgoing(id.toBytes(), chat, peer.toBytes(), "a", 1, 1_000_000, MessageStatus.QUEUED),
        )
        val slow =
            object : NoSession() {
                override suspend fun send(to: PeerId, inner: ByteArray): SessionSendResult = awaitCancellation()
            }
        val engine =
            DeliveryEngine(
                CoroutineScope(backgroundScope.coroutineContext + dispatcher),
                slow,
                daos.messages,
                MonotonicClock { testScheduler.currentTime },
                WallClock { testScheduler.currentTime },
            )
        engine.offer(DeliveryEvent.Restored(ids.map { RestoredEntry(it, peer, sent = false) }))
        engine.offer(DeliveryEvent.Reachable(setOf(peer)))
        advanceTimeBy(1_000)

        assertEquals(setOf(DeliveryStatus.Sending), engine.state.value.entries.values.map { it.status }.toSet())
        for (id in ids) assertEquals(
            MessageStatus.SENDING,
            database.messageQueries.ownMessage(id.toBytes(), chat).awaitAsOne().status,
        )
    }
}
