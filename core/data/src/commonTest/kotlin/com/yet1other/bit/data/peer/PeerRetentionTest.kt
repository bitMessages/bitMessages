package com.yet1other.bit.data.peer

import com.yet1other.bit.common.AppDispatchers
import com.yet1other.bit.common.bytes.toBytes
import com.yet1other.bit.database.AppDatabase
import com.yet1other.bit.database.di.DatabaseDaos
import com.yet1other.bit.database.driver.DriverResult
import com.yet1other.bit.data.live.NoMessaging
import com.yet1other.bit.messaging.Messaging
import com.yet1other.bit.testing.inMemoryDatabaseDriverFactory
import com.yet1other.bit.transport.PeerId
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/** ADR-055 §7.6. What makes a chat touched is tested at the DAO. */
class PeerRetentionTest {
    private val day = 24L * 60 * 60 * 1000
    private var connected = emptySet<PeerId>()
    private val messaging = object : Messaging by NoMessaging() {
        override val connected get() = this@PeerRetentionTest.connected
    }

    private fun TestScope.daos(): DatabaseDaos {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val driver = (inMemoryDatabaseDriverFactory().create(null) as DriverResult.Ok).driver
        return DatabaseDaos.create(AppDatabase(driver), AppDispatchers(default = dispatcher, io = dispatcher, unconfined = dispatcher))
    }

    private suspend fun DatabaseDaos.left() = peers.ids().first().map { PeerId.of(it).value }.sorted()

    @Test
    fun aVerifiedPeerAContactAndABlockedOneStayForGood() {
        val stranger = peerOf(PeerId(1).toDomain(), "Alex", null, lastSeen = 0, known = false)
        assertFalse(stranger.staysForGood())
        assertTrue(stranger.copy(verified = true).staysForGood())
        assertTrue(stranger.copy(favorite = true).staysForGood())
        assertTrue(stranger.copy(blocked = true).staysForGood())
    }

    @Test
    fun aRowGoesOnlyThroughTheRule() = runTest {
        val daos = daos()
        for (n in 1L..3L) daos.chats.ensurePrivateChat(n.toBytes(), nowMs = 0)
        val sweep = PeerRetention(daos.peers, messaging, daos.settings)

        assertEquals(0, sweep.sweep(40 * day) { it.copy(verified = true).staysForGood() })
        assertEquals(1, sweep.sweep(40 * day) { it.copy(favorite = it.id.value != 2L).staysForGood() })

        assertEquals(listOf(1L, 3L), daos.left())
    }

    @Test
    fun aConnectedPeerStaysHoweverLongAgoItWasSeen() = runTest {
        val daos = daos()
        for (n in 1L..2L) daos.chats.ensurePrivateChat(n.toBytes(), nowMs = 0)
        connected = setOf(PeerId(1))

        assertEquals(1, PeerRetention(daos.peers, messaging, daos.settings).sweep(40 * day))

        assertEquals(listOf(1L), daos.left())
    }

    @Test
    fun thirtyDaysAreCountedFromWhenThePeerWasLastSeen() = runTest {
        val daos = daos()
        daos.chats.ensurePrivateChat(1L.toBytes(), nowMs = 0)
        daos.chats.ensurePrivateChat(1L.toBytes(), nowMs = 5 * day)
        val sweep = PeerRetention(daos.peers, messaging, daos.settings)
        assertEquals(0, sweep.sweep(35 * day))
        assertEquals(1, sweep.sweep(35 * day + 1))
    }

    // After the update that brought chat.touched; the migration is tested in core:database (ChatTouchedMigrationTest).

    private suspend fun DatabaseDaos.updated() = settings.put(PeerRetention.WAIT_KEY, "31")

    /** Sweeps every 6 h from [from] to [to] (days). */
    private suspend fun PeerRetention.run(from: Int, to: Int) {
        for (sweep in from * 4..to * 4) sweep(400 * day + sweep * day / 4)
    }

    @Test
    fun aStrangerFromBeforeTheUpdateGetsThirtyDaysFromIt() = runTest {
        val daos = daos()
        daos.chats.ensurePrivateChat(1L.toBytes(), nowMs = 30 * day) // about a year ago
        daos.updated()
        val sweep = PeerRetention(daos.peers, messaging, daos.settings)

        sweep.run(from = 0, to = 29)
        assertEquals(listOf(1L), daos.left(), "day 29")
        sweep.run(from = 30, to = 30)
        assertEquals(listOf(1L), daos.left(), "day 30")
        sweep.run(from = 31, to = 31)
        assertEquals(emptyList(), daos.left(), "day 31")
    }

    @Test
    fun aStrangerFromBeforeWhoWasSeenAgainStartsAnew() = runTest {
        val daos = daos()
        daos.chats.ensurePrivateChat(1L.toBytes(), nowMs = 30 * day)
        daos.updated()
        val sweep = PeerRetention(daos.peers, messaging, daos.settings)

        sweep.run(from = 0, to = 20)
        daos.chats.ensurePrivateChat(1L.toBytes(), nowMs = 420 * day)
        sweep.run(from = 21, to = 50)
        assertEquals(listOf(1L), daos.left())
        sweep.run(from = 51, to = 51)
        assertEquals(emptyList(), daos.left())
    }

    /** The clock said 1970 during the update, or jumps by years later: a day at most is lost, not the wait. */
    @Test
    fun aWrongClockDoesNotEndTheWait() = runTest {
        val daos = daos()
        daos.chats.ensurePrivateChat(1L.toBytes(), nowMs = 30 * day)
        daos.updated()
        val sweep = PeerRetention(daos.peers, messaging, daos.settings)

        sweep.sweep(0)
        for (at in listOf(400, 5_000, 399)) sweep.sweep(at * day)
        sweep.run(from = 0, to = 26)
        assertEquals(listOf(1L), daos.left())
        assertEquals("1@426", daos.settings.value(PeerRetention.WAIT_KEY).first())
    }

    /** A restart in between goes on from what is stored. */
    @Test
    fun theWaitOutlivesARestartAndIsOverForGood() = runTest {
        val daos = daos()
        daos.updated()
        for (n in 0..31) PeerRetention(daos.peers, messaging, daos.settings).run(from = n, to = n)
        daos.chats.ensurePrivateChat(2L.toBytes(), nowMs = 432 * day)
        assertEquals(1, PeerRetention(daos.peers, messaging, daos.settings).sweep(462 * day + 1))
    }
}
