package com.yet1other.bit.database.peer

import app.cash.sqldelight.async.coroutines.synchronous
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import app.cash.turbine.test
import com.yet1other.bit.common.AppDispatchers
import com.yet1other.bit.common.bytes.toBytes
import com.yet1other.bit.database.AppDatabase
import com.yet1other.bit.database.chat.DefaultChatDao
import com.yet1other.bit.database.foreignKeysOn
import com.yet1other.bit.database.message.DefaultMessageDao
import com.yet1other.bit.database.message.MessageStatus
import com.yet1other.bit.database.message.NewOutgoing
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class PeerDaoTest {

    private val database = AppDatabase(
        JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY, foreignKeysOn()).also { AppDatabase.Schema.synchronous().create(it) },
    )
    private val alex = 1L.toBytes()

    private fun TestScope.dispatchers() = AppDispatchers(io = StandardTestDispatcher(testScheduler))
    private fun TestScope.dao() = DefaultPeerDao(database, dispatchers())
    private fun TestScope.chats() = DefaultChatDao(database, dispatchers())

    private fun announced(nickname: String, seed: Int?, sequence: Long, peer: ByteArray = alex) =
        AnnouncedPeer(peer, nickname, seed, sequence)

    private suspend fun DefaultPeerDao.shown() = peer(alex).first()?.let { it.nickname to it.avatar_seed }

    @Test
    fun onlyANewerSequenceChangesTheRow() = runTest {
        val dao = dao()
        chats().ensurePrivateChat(alex, nowMs = 1)
        assertEquals(null to null, dao.shown())

        assertTrue(dao.setAnnounced(announced("Alex", 0x000C03, sequence = 5)), "the first announce")
        assertFalse(dao.setAnnounced(announced("Old", 0x000C04, sequence = 4)), "an older one")
        assertFalse(dao.setAnnounced(announced("Same", 0x000C05, sequence = 5)), "an equal one")
        assertEquals("Alex" to 0x000C03L, dao.shown())

        // The whole range of the wire: 4 bytes unsigned.
        assertTrue(dao.setAnnounced(announced("Sasha", 0xFFFFFF, sequence = 0xFFFF_FFFF)), "a newer one")
        assertFalse(dao.setAnnounced(announced("Alex", 0x000C03, sequence = 6)), "older than the last one")
        assertEquals("Sasha" to 0xFFFFFFL, dao.shown())
    }

    /** ADR-055 §4: an announce is the whole state of its sender. */
    @Test
    fun aNewerAnnounceWithoutASeedClearsTheStoredOne() = runTest {
        val dao = dao()
        chats().ensurePrivateChat(alex, nowMs = 1)
        dao.setAnnounced(announced("Alex", 0x100501, sequence = 5))

        assertTrue(dao.setAnnounced(announced("Alex", seed = null, sequence = 6)))

        assertEquals("Alex" to null, dao.shown())
    }

    @Test
    fun anAnnounceMakesNoRowAndTouchesNoOther() = runTest {
        val dao = dao()
        chats().ensurePrivateChat(alex, nowMs = 1)

        assertFalse(dao.setAnnounced(announced("Stranger", 0, sequence = 1, peer = 2L.toBytes())))

        assertNull(dao.peer(2L.toBytes()).first())
        assertEquals(null to null, dao.shown())
    }

    @Test
    fun aPeerIsKnownOnceTheUserWroteNotByItsRow() = runTest {
        val dao = dao()
        val chat = chats().ensurePrivateChat(alex, nowMs = 1)
        val row = dao.peer(alex).first()
        assertEquals(false to 1L, row?.user_wrote to row?.last_seen)

        DefaultMessageDao(database, dispatchers())
            .insertOutgoing(NewOutgoing(ByteArray(16) { 1 }, chat, alex, "hi", 10, 999, MessageStatus.QUEUED))

        assertEquals(true, dao.peer(alex).first()?.user_wrote)
    }

    @Test
    fun aRowMadeLaterIsEmitted() = runTest {
        dao().peer(alex).test {
            assertNull(awaitItem())
            chats().ensurePrivateChat(alex, nowMs = 7)
            assertEquals(7L, awaitItem()?.last_seen)
        }
    }

    /** Android 10 binds at most 999 values in one statement. The driver here is told the same. */
    @Test
    fun aSetLargerThanTheBindLimitReadsEveryRow() = runTest {
        val connection = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY, foreignKeysOn().apply { put("limit_variable_number", "999") })
        AppDatabase.Schema.synchronous().create(connection)
        val limited = AppDatabase(connection)
        val ids = (1L..2_500L).map { it.toBytes() }
        limited.transaction { ids.forEach { limited.chatQueries.insertPeer(it, 1, 1) } }

        val rows = DefaultPeerDao(limited, dispatchers()).peers(ids).first()

        assertEquals(2_500, rows.map { it.peer_id.toList() }.toSet().size)
        assertEquals(emptyList(), DefaultPeerDao(limited, dispatchers()).peers(emptyList()).first())
    }
}
