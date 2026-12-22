package com.yet1other.bit.database.live

import app.cash.sqldelight.async.coroutines.synchronous
import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.yet1other.bit.common.AppDispatchers
import com.yet1other.bit.database.AppDatabase
import com.yet1other.bit.database.chat.DefaultChatDao
import com.yet1other.bit.database.foreignKeysOn
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class LiveDaoTest {

    private val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY, foreignKeysOn()).also {
        AppDatabase.Schema.synchronous().create(it)
    }
    private val database = AppDatabase(driver)
    private val alex = ByteArray(16) { 0xB7.toByte() }

    private fun TestScope.dao(): DefaultLiveDao =
        DefaultLiveDao(database, AppDispatchers(io = StandardTestDispatcher(testScheduler)))

    private fun id(n: Int) = ByteArray(16) { n.toByte() }

    private fun text(n: Int, at: Long, sender: ByteArray? = alex, replyTo: ByteArray? = null) = NewLiveEntry(
        messageId = id(n),
        sender = sender,
        senderName = sender?.let { "Alex" },
        kind = LiveKind.TEXT,
        body = "text $n",
        replyTo = replyTo,
        atMs = at,
        receivedAtMs = sender?.let { at },
    )

    @Test
    fun entriesComeOldestFirstWithTheirAuthorAndReply() = runTest {
        val live = dao()

        assertTrue(live.insert(text(2, at = 20, sender = null, replyTo = id(1)), seenAtMs = 0))
        assertTrue(live.insert(text(1, at = 10), seenAtMs = 0))
        assertTrue(live.insert(NewLiveEntry(id(3), null, null, LiveKind.SYSTEM, LiveKind.LEFT, null, 30, null), 30))

        val rows = live.entries().first()
        assertEquals(listOf("text 1", "text 2", LiveKind.LEFT), rows.map { it.body })
        assertContentEquals(alex, rows[0].sender)
        assertEquals("Alex", rows[0].sender_name)
        assertNull(rows[1].sender)
        assertContentEquals(id(1), rows[1].reply_to)
        assertEquals(LiveKind.SYSTEM, rows[2].kind)
    }

    @Test
    fun aDuplicateIsIgnored() = runTest {
        val live = dao()

        assertTrue(live.insert(text(1, at = 10), seenAtMs = 0))
        assertFalse(live.insert(text(1, at = 11), seenAtMs = 0))

        assertEquals(1, live.entries().first().size)
    }

    @Test
    fun theLiveAreaIsNotAChatRow() = runTest {
        val live = dao()
        val chats = DefaultChatDao(database, AppDispatchers(io = StandardTestDispatcher(testScheduler)))
        chats.ensurePrivateChat(ByteArray(8) { 1 }, nowMs = 1)

        live.insert(text(1, at = 10), seenAtMs = 0)
        live.insert(text(2, at = 11), seenAtMs = 0)

        assertEquals(1, chats.chatSummaries().first().size, "only the private chat")
    }

    @Test
    fun deleteBeforeKeepsTheNewerRowsAndDeleteAllClears() = runTest {
        val live = dao()
        live.insert(text(1, at = 10), seenAtMs = 0)
        live.insert(text(2, at = 20), seenAtMs = 0)

        live.deleteBefore(cutMs = 15)
        assertEquals(listOf("text 2"), live.entries().first().map { it.body })

        live.deleteAll()
        assertEquals(emptyList(), live.entries().first())
    }

    @Test
    fun aSeenIdStaysSeenAfterTheHistoryIsClearedUntilItIsForgotten() = runTest {
        val live = dao()
        live.insert(text(1, at = 10), seenAtMs = 10)

        live.deleteAll()
        assertFalse(live.insert(text(1, at = 20), seenAtMs = 20), "a replay after the clear")
        assertEquals(emptyList(), live.entries().first())

        live.forgetSeenBefore(cutMs = 11)
        assertTrue(live.insert(text(1, at = 30), seenAtMs = 30))
    }

    /** Their writers come later (ADR-055, ADR-046). Until then a row says "unknown", never 0 hops or avatar 0. */
    @Test
    fun theAvatarAndTheHopsOfARowAreUnknown() = runTest {
        dao().insert(text(1, at = 10), seenAtMs = 0)

        val known = driver.executeQuery(
            null,
            "SELECT count(*) FROM live_message WHERE avatar_seed IS NOT NULL OR hops IS NOT NULL",
            { cursor -> QueryResult.Value(cursor.next().value.let { cursor.getLong(0) }) },
            0,
        ).value
        assertEquals(0, known)
    }
}
