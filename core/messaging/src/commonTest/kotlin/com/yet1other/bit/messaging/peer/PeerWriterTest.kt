package com.yet1other.bit.messaging.peer

import app.cash.sqldelight.db.QueryResult
import com.yet1other.bit.common.AppDispatchers
import com.yet1other.bit.common.bytes.toHex
import com.yet1other.bit.common.state.MonotonicClock
import com.yet1other.bit.common.state.WallClock
import com.yet1other.bit.database.AppDatabase
import com.yet1other.bit.database.chat.ProvenPeer
import com.yet1other.bit.database.di.DatabaseDaos
import com.yet1other.bit.database.driver.DatabaseGate
import com.yet1other.bit.database.driver.DriverResult
import com.yet1other.bit.mesh.ReceivedBroadcast
import com.yet1other.bit.mesh.wire.Announce
import com.yet1other.bit.mesh.wire.LiveMessage
import com.yet1other.bit.mesh.wire.PacketId
import com.yet1other.bit.messaging.live.seededKeys
import com.yet1other.bit.testing.inMemoryDatabaseDriverFactory
import com.yet1other.bit.transport.LinkId
import com.yet1other.bit.transport.PeerId
import com.yet1other.bit.vault.IdentityKeys
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

/** ADR-055 §7, over a real database. */
@OptIn(ExperimentalCoroutinesApi::class)
class PeerWriterTest {
    private val alex = seededKeys(1)

    private class Fixture(val test: TestScope) {
        val dispatcher = StandardTestDispatcher(test.testScheduler)
        private val driver = (inMemoryDatabaseDriverFactory().create() as DriverResult.Ok).driver
        val gate = DatabaseGate()
        private val dispatchers = AppDispatchers(default = dispatcher, io = dispatcher, unconfined = dispatcher)
        val daos =
            DatabaseDaos.create(
                AppDatabase((gate.wrap { DriverResult.Ok(driver) }.create() as DriverResult.Ok).driver),
                dispatchers,
            )

        /** Past the gate. */
        val disk = DatabaseDaos.create(AppDatabase(driver), dispatchers)
        val peers = WatchedPeers(daos.peers)
        val broadcasts = MutableSharedFlow<ReceivedBroadcast>(extraBufferCapacity = 2_000)
        val near = MutableStateFlow(emptySet<PeerId>())
        lateinit var job: Job
        lateinit var writer: PeerWriter

        fun wall() = 1_800_000_000_000L + test.testScheduler.currentTime

        /** Again after [Job.cancel]: a restart, which forgets all but the database. */
        fun start() {
            job = Job(test.backgroundScope.coroutineContext[Job])
            writer =
                PeerWriter(
                    CoroutineScope(test.backgroundScope.coroutineContext + dispatcher + job),
                    peers,
                    MonotonicClock { test.testScheduler.currentTime },
                    WallClock { wall() },
                )
            writer.start(broadcasts, near)
            test.runCurrent()
        }

        fun hear(keys: IdentityKeys, name: String, seq: Long, seed: Int? = 1) {
            assertTrue(broadcasts.tryEmit(announced(keys, name, seq, seed)))
            test.runCurrent()
        }

        fun announce(keys: IdentityKeys, name: String, seq: Long, seed: Int?) =
            Announce(name, keys.noiseStatic.publicKey, keys.signing.publicKey, seq, seed)

        fun announced(keys: IdentityKeys, name: String, seq: Long, seed: Int? = 1) =
            ReceivedBroadcast.AnnounceReceived(
                PeerId.of(keys.peerId),
                PacketId(seq),
                0,
                LinkId(1),
                wall(),
                announce(keys, name, seq, seed),
            )

        suspend fun handshake(keys: IdentityKeys) {
            daos.chats.recordPeer(
                ProvenPeer(keys.peerId, keys.fingerprint, keys.noiseStatic.publicKey, keys.signing.publicKey),
                wall(),
            )
            test.runCurrent()
        }

        /** Hex. */
        fun fingerprint(keys: IdentityKeys): String? =
            driver
                .executeQuery(
                    identifier = null,
                    sql = "SELECT lower(hex(fingerprint)) FROM peer WHERE peer_id = X'${keys.peerId.toHex()}'",
                    mapper = { cursor -> QueryResult.Value(if (cursor.next().value) cursor.getString(0) else null) },
                    parameters = 0,
                )
                .value

        suspend fun row(keys: IdentityKeys) = disk.peers.peer(keys.peerId).first()

        suspend fun shown(keys: IdentityKeys) = row(keys)?.let { it.nickname to it.avatar_seed }

        fun pass(ms: Long) {
            test.advanceTimeBy(ms)
            test.runCurrent()
        }
    }

    private fun writer(block: suspend Fixture.() -> Unit) = runTest { Fixture(this).apply { start() }.block() }

    @Test
    fun aNewNameOrAvatarIsStoredAtOnce() = writer {
        handshake(alex)
        hear(alex, "Alex", 1, seed = 5)
        assertEquals("Alex" to 5L, shown(alex))
        hear(alex, "Sasha", 2, seed = 5)
        assertEquals("Sasha" to 5L, shown(alex))
        hear(alex, "Sasha", 3, seed = 6)
        assertEquals("Sasha" to 6L, shown(alex))
        hear(alex, "Sasha", 4, seed = null)
        assertEquals("Sasha" to null, shown(alex), "no choice any more")
        assertEquals(listOf("Alex seen", "Sasha", "Sasha", "Sasha"), peers.writes)
    }

    @Test
    fun anHourOfEqualAnnouncesWritesOnlyLastSeen() = writer {
        handshake(alex)
        near.value = setOf(PeerId.of(alex.peerId))
        for (n in 1L..240L) {
            hear(alex, "Alex", n)
            pass(15_000)
        }
        // At 0, 5, ... 55 min.
        assertEquals(List(12) { "Alex seen" }, peers.writes)
        assertTrue(wall() - row(alex)!!.last_seen in 0..5 * 60_000L + 15_000, "never older than the rule says")
    }

    @Test
    fun whenAPeerLeftTheLastTimeItWasHeardIsStored() = writer {
        val id = PeerId.of(alex.peerId)
        handshake(alex)
        near.value = setOf(id)
        hear(alex, "Alex", 1)
        pass(60_000)
        hear(alex, "Alex", 2)
        val heard = wall()

        near.value = emptySet()
        pass(5_000)
        near.value = setOf(id)
        pass(60_000)
        assertEquals(1, peers.writes.size, "the link was gone for 5 s only")

        near.value = emptySet()
        pass(PeerWriterReducer.LEFT_AFTER_MS + 1)
        assertEquals(2, peers.writes.size)
        assertEquals(heard, row(alex)!!.last_seen, "not the time it was missed")

        pass(60 * 60_000)
        near.value = setOf(id)
        pass(1)
        near.value = emptySet()
        pass(60_000)
        assertEquals(2, peers.writes.size, "nothing new was heard")
    }

    /** Leaving allows one write, not one per announce from then on. */
    @Test
    fun aPeerThatIsHeardAfterItLeftIsUnderTheFiveMinutesAgain() = writer {
        val id = PeerId.of(alex.peerId)
        handshake(alex)
        near.value = setOf(id)
        hear(alex, "Alex", 1)
        pass(15_000)
        hear(alex, "Alex", 2)
        near.value = emptySet()
        pass(PeerWriterReducer.LEFT_AFTER_MS + 1)
        assertEquals(2, peers.writes.size)

        for (n in 3L..10L) { // 2 min without a link, as through a relay
            hear(alex, "Alex", n)
            pass(15_000)
        }
        near.value = setOf(id)
        for (n in 11L..18L) { // and 2 min with one
            hear(alex, "Alex", n)
            pass(15_000)
        }
        assertEquals(2, peers.writes.size)
    }

    @Test
    fun aPeerThatLeavesDuringAWriteStillGetsItsLastTime() = writer {
        handshake(alex)
        near.value = setOf(PeerId.of(alex.peerId))
        val hold = CompletableDeferred<Unit>().also { peers.hold = it }
        hear(alex, "Alex", 1)
        pass(15_000)
        hear(alex, "Alex", 2)
        val heard = wall()
        near.value = emptySet()
        pass(60_000)
        hold.complete(Unit)
        test.runCurrent()

        assertEquals(heard, row(alex)!!.last_seen)
        assertEquals(2, peers.writes.size)
    }

    /** The four steps of the review of part A, finding 4. */
    @Test
    fun anOldAnnounceAfterARestartBringsNoOldNameBack() = writer {
        handshake(alex)
        hear(alex, "Alex", 10)
        pass(6 * 60_000)
        hear(alex, "Alex", 30) // 20 said "Sasha" and was not heard here
        val seen = row(alex)!!.last_seen
        job.cancel()
        pass(60_000)
        start()

        hear(alex, "Sasha", 20)
        near.value = setOf(PeerId.of(alex.peerId))
        pass(1)
        near.value = emptySet()
        pass(60_000)

        assertEquals("Alex" to 1L, shown(alex))
        assertEquals(seen, row(alex)!!.last_seen, "a recording is no sign of life")
        hear(alex, "Kim", 31)
        assertEquals("Kim" to 1L, shown(alex), "a new one still counts")
    }

    @Test
    fun aRowMadeLaterIsFilledAtOnce() = writer {
        val byHandshake = seededKeys(2)
        hear(alex, "Alex", 7, seed = 5)
        hear(byHandshake, "Nino", 7, seed = 6)
        val heard = wall()
        assertEquals(emptyList(), peers.writes)
        pass(3 * 60_000)

        daos.chats.openPrivateChat(alex.peerId, wall())
        handshake(byHandshake)

        assertEquals("Alex" to 5L, shown(alex))
        assertEquals("Nino" to 6L, shown(byHandshake))
        assertEquals(
            alex.fingerprint.toHex(),
            fingerprint(alex),
            "with the whole key, so no other one can take the row",
        )
        assertEquals(false, row(alex)!!.user_wrote, "not known by that")
        assertEquals(listOf("Alex seen", "Nino seen"), peers.writes)
        assertTrue(row(byHandshake)!!.last_seen > heard, "the handshake is newer than the announce")
        hear(alex, "Alex 2", 8, seed = 5)
        assertEquals("Alex 2" to 5L, shown(alex))
    }

    /** ADR-055 §7.6. */
    @Test
    fun aPeerThatComesBackAfterTheSweepIsNewAndGetsItsName() = writer {
        handshake(alex)
        hear(alex, "Alex", 1)
        daos.peers.deleteUntouched(Long.MAX_VALUE) { false }
        test.runCurrent()
        assertNull(row(alex))

        handshake(alex)
        hear(alex, "Alex", 2)
        assertEquals("Alex" to 1L, shown(alex))
    }

    /** For a stranger no row can refuse it. */
    @Test
    fun anOlderAnnounceOfAStrangerDoesNotReplaceTheNewerOneInMemory() = writer {
        hear(alex, "Alex", 5)
        hear(alex, "Old", 4)
        handshake(alex)
        assertEquals("Alex" to 1L, shown(alex))
    }

    @Test
    fun strangersAreNeverStoredAndTheLast256AreRemembered() = writer {
        val strangers = (1..300).map { seededKeys(1_000 + it) }
        strangers.forEach { hear(it, "S", 1) }
        pass(1)
        // Heard again by a message: the oldest one left in memory is now the newest.
        val message = LiveMessage(ByteArray(16), "hi", null)
        val oldest = strangers[44]
        broadcasts.emit(
            ReceivedBroadcast.LiveReceived(
                PeerId.of(oldest.peerId),
                PacketId(9),
                0,
                LinkId(1),
                wall(),
                message,
                announce(oldest, "S", 1, 1),
            ),
        )
        hear(seededKeys(9_999), "S", 1)

        assertEquals(emptyList(), peers.writes, "not even tried")
        assertEquals(0, daos.peers.ids().first().size)
        assertEquals(PeerWriterReducer.MAX_STRANGERS, writer.snapshot.strangers.size)
        for ((n, name) in listOf(43 to null, 44 to "S", 45 to null, 46 to "S", 299 to "S")) {
            daos.chats.openPrivateChat(strangers[n].peerId, wall())
            test.runCurrent()
            assertEquals(name, row(strangers[n])!!.nickname, "stranger $n")
        }
    }

    @Test
    fun anotherKeyWithTheSamePeerIdChangesNothing() = writer {
        val other = alex.fingerprint.copyOf().also { it[10] = (it[10] + 1).toByte() }
        daos.chats.recordPeer(ProvenPeer(alex.peerId, other, ByteArray(32), ByteArray(32)), 1)
        hear(alex, "Mallory", 5)
        assertEquals(null to null, shown(alex))
        assertEquals(1L, row(alex)!!.last_seen)
    }

    @Test
    fun aChangeDuringAWriteIsWrittenAfterIt() = writer {
        handshake(alex)
        val hold = CompletableDeferred<Unit>().also { peers.hold = it }
        for (n in 1L..50L) hear(alex, "Alex $n", n)
        assertEquals(listOf("Alex 1 seen"), peers.writes, "one write per peer at a time")

        hold.complete(Unit)
        test.runCurrent()

        assertEquals(listOf("Alex 1 seen", "Alex 50"), peers.writes)
        assertEquals("Alex 50" to 1L, shown(alex))
    }

    @Test
    fun aFailedWriteIsCountedAndTheNextAnnounceTriesAgain() = writer {
        handshake(alex)
        peers.fail = true
        hear(alex, "Alex", 1)
        assertEquals(1, writer.failed)
        assertEquals(1, peers.writes.size, "not in a circle")

        peers.fail = false
        hear(alex, "Alex", 2)
        assertEquals("Alex" to 1L, shown(alex))
    }

    /** Review of W3 C, finding 1: else nobody new gets a name before the next start of the app. */
    @Test
    fun aFailedReadOfTheRowsIsTriedAgain() = writer {
        job.cancel()
        peers.failReads = 1
        start()
        assertEquals(1, writer.failed)
        hear(alex, "Alex", 1)
        handshake(alex)
        assertEquals(null to null, shown(alex))

        pass(1_000)

        assertEquals("Alex" to 1L, shown(alex))
        val later = seededKeys(2)
        handshake(later)
        hear(later, "Nino", 1)
        assertEquals("Nino" to 1L, shown(later))
    }

    @Test
    fun aReadThatKeepsFailingIsTriedLessOftenAndEndsWithTheStop() = writer {
        job.cancel()
        peers.failReads = Int.MAX_VALUE
        peers.reads = 0
        start()
        pass(60 * 60_000)
        // 1 + 2 + 4 + 8 + 16 + 32 s, then once a minute.
        assertTrue(peers.reads in 60..70, "${peers.reads}")

        job.cancel()
        val before = peers.reads
        pass(60 * 60_000)
        assertEquals(before, peers.reads)
    }

    @Test
    fun aStopInTheMiddleOfAWriteLeavesTheRowWhole() = writer {
        handshake(alex)
        hear(alex, "Alex", 1, seed = 5)
        val hold = CompletableDeferred<Unit>().also { peers.hold = it }
        hear(alex, "Sasha", 2, seed = 6)
        job.cancel()
        hold.complete(Unit)
        peers.hold = null
        hear(alex, "Kim", 3)
        pass(60 * 60_000)

        assertEquals("Alex" to 5L, shown(alex))
        assertEquals(2, peers.writes.size, "nothing after the stop")
        start()
        hear(alex, "Kim", 4, seed = 7)
        assertEquals("Kim" to 7L, shown(alex))
    }

    @Test
    fun afterAWipeNothingIsWritten() = writer {
        val stranger = seededKeys(2)
        handshake(alex)
        hear(alex, "Alex", 1)
        hear(stranger, "Nino", 1)
        near.value = setOf(PeerId.of(alex.peerId))
        pass(1_000)
        hear(alex, "Alex", 2)
        gate.seal()
        val before = row(alex)
        near.value = emptySet()
        hear(alex, "Sasha", 3)
        pass(60 * 60_000)
        hear(alex, "Sasha", 4)

        assertEquals(before!!.nickname to before.last_seen, row(alex)!!.let { it.nickname to it.last_seen })
        assertNull(row(stranger))
        assertEquals(1, peers.writes.count { it.startsWith("Alex") && it.endsWith("seen") })
        assertEquals(1, peers.writes.count { "Sasha" in it }, "the refused one ended the writer")
        assertEquals(0, broadcasts.subscriptionCount.value, "all of it")
    }

    /** The mesh waits for its collectors: this one must take everything at once. A lost announce comes again. */
    @Test
    fun aFullMailboxDropsAnnouncesAndNothingElse() = writer {
        repeat(1_500) { assertTrue(broadcasts.tryEmit(announced(alex, "Alex", it + 1L))) }
        // Its collector runs next, before the owner has made any room.
        near.value = setOf(PeerId.of(alex.peerId))
        daos.chats.openPrivateChat(alex.peerId, wall())
        pass(1_000)

        assertTrue(writer.dropped > 0, "${writer.dropped}")
        assertEquals("Alex" to 1L, shown(alex), "the new row was seen")
        assertEquals(near.value, writer.snapshot.near)
    }
}
