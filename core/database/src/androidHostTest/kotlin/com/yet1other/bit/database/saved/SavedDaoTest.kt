package com.yet1other.bit.database.saved

import app.cash.sqldelight.async.coroutines.awaitAsOne
import app.cash.sqldelight.async.coroutines.synchronous
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.yet1other.bit.common.AppDispatchers
import com.yet1other.bit.database.AppDatabase
import com.yet1other.bit.database.chat.DefaultChatDao
import com.yet1other.bit.database.foreignKeysOn
import com.yet1other.bit.database.message.DefaultMessageDao
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

class SavedDaoTest {

    private val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY, foreignKeysOn()).also {
        AppDatabase.Schema.synchronous().create(it)
    }
    private val database = AppDatabase(driver)
    private val nino = ByteArray(8) { 0x4E }

    private fun TestScope.dispatchers() = AppDispatchers(io = StandardTestDispatcher(testScheduler))

    private fun TestScope.dao() = DefaultSavedDao(database, dispatchers())

    private fun id(n: Int) = ByteArray(16) { n.toByte() }

    @Test
    fun theChatIsMadeOnceAndHasNoPeer() = runTest {
        val saved = dao()
        assertNull(saved.summary().first())

        val first = saved.ensureChat(nowMs = 10)
        val again = saved.ensureChat(nowMs = 20)

        assertEquals(first, again)
        assertTrue(saved.isSavedChat(first))
        assertEquals(first, saved.summary().first()?.chat_id)
    }

    @Test
    fun rowsKeepTheOrderTheyWereSavedInAndTheAuthorLabel() = runTest {
        val saved = dao()

        saved.insert(listOf(NewSaved(id(9), "first", atMs = 100, from = "3F2A"), NewSaved(id(1), "second", 100, null)))
        saved.insert(listOf(NewSaved(id(5), "third", atMs = 50, from = null)))

        val rows = saved.messages().first()
        assertEquals(listOf("first", "second", "third"), rows.map { it.body })
        assertEquals(listOf("3F2A", null, null), rows.map { it.forwarded_from })
        assertEquals("third", saved.summary().first()?.last_body)
    }

    @Test
    fun aRestoreRunsOncePerDatabaseAndNeverChangesAChoice() = runTest {
        val saved = dao()
        fun choice() = database.settingQueries.valueOf(EraseSavedOnWipe.KEY).executeAsOneOrNull()
        saved.restoreOnce(listOf(NewSaved(id(1), "kept", atMs = 10, from = "3F2A")), nowMs = 10)
        assertEquals(EraseSavedOnWipe.OFF, choice())

        database.settingQueries.put(EraseSavedOnWipe.KEY, EraseSavedOnWipe.ON)
        saved.restoreOnce(listOf(NewSaved(id(2), "kept", atMs = 20, from = "3F2A")), nowMs = 20)

        assertEquals(listOf("kept"), saved.messages().first().map { it.body })
        assertEquals(EraseSavedOnWipe.ON, choice())
    }

    @Test
    fun savedRowsNeverReachTheMeshQueriesNorMoveTheOwnSequence() = runTest {
        val dispatchers = dispatchers()
        val chats = DefaultChatDao(database, dispatchers)
        val messages = DefaultMessageDao(database, dispatchers)
        val saved = dao()
        chats.ensurePrivateChat(nino, nowMs = 1)
        val seqBefore = database.messageQueries.nextOwnSeq().awaitAsOne()

        saved.insert(listOf(NewSaved(id(1), "note", atMs = 10, from = null)))

        assertEquals(seqBefore, database.messageQueries.nextOwnSeq().awaitAsOne())
        assertNull(messages.outgoingForSend(id(1)))
        assertEquals(1, chats.chatSummaries().first().size)
        val savedId = saved.summary().first()!!.chat_id
        assertNull(chats.chat(savedId).first())
        assertNull(chats.peerOf(savedId))
    }

    @Test
    fun deleteRemovesOnlySavedRows() = runTest {
        val saved = dao()
        val live = com.yet1other.bit.database.live.DefaultLiveDao(database, dispatchers())
        saved.insert(listOf(NewSaved(id(1), "note", atMs = 10, from = null)))
        live.insert(
            com.yet1other.bit.database.live.NewLiveEntry(id(2), null, null, "TEXT", "live", null, 20, null),
            seenAtMs = 20,
        )

        assertEquals(1, saved.delete(listOf(id(1), id(2))))

        assertTrue(saved.messages().first().isEmpty())
        assertEquals(1, live.entries().first().size)
        assertFalse(saved.isSavedChat(-1))
        assertNotEquals(0L, database.messageQueries.countById(id(2)).awaitAsOne())
    }
}
