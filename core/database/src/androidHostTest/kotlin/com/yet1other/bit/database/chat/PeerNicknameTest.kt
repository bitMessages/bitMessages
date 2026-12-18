package com.yet1other.bit.database.chat

import app.cash.sqldelight.async.coroutines.awaitAsOneOrNull
import app.cash.sqldelight.async.coroutines.synchronous
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.yet1other.bit.common.AppDispatchers
import com.yet1other.bit.database.AppDatabase
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** The announced nickname on the peer row, and the chat rows that show it. */
class PeerNicknameTest {

    private val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY).also {
        AppDatabase.Schema.synchronous().create(it)
    }
    private val database = AppDatabase(driver)
    private val peer = ByteArray(8) { 7 }
    private val stranger = ByteArray(8) { 9 }

    private fun TestScope.dao() = DefaultChatDao(database, AppDispatchers(io = StandardTestDispatcher(testScheduler)))

    @Test
    fun aNewChatHasNoNicknameUntilOneIsSet() = runTest {
        val chats = dao()
        val chat = chats.ensurePrivateChat(peer, nowMs = 1)

        assertNull(chats.chatSummaries().first().single().nickname)
        assertNull(chats.chat(chat).first()?.nickname)
    }

    @Test
    fun theNicknameReachesTheChatListAndTheHeader() = runTest {
        val chats = dao()
        val chat = chats.ensurePrivateChat(peer, nowMs = 1)

        chats.setNickname(peer, "Alex")

        assertEquals("Alex", chats.chatSummaries().first().single().nickname)
        assertEquals("Alex", chats.chat(chat).first()?.nickname)
    }

    @Test
    fun aRenameReplacesTheNickname() = runTest {
        val chats = dao()
        val chat = chats.ensurePrivateChat(peer, nowMs = 1)

        chats.setNickname(peer, "Alex")
        chats.setNickname(peer, "Sasha")

        assertEquals("Sasha", chats.chat(chat).first()?.nickname)
    }

    @Test
    fun anAnnounceAloneAddsNoPeer() = runTest {
        val chats = dao()

        chats.setNickname(stranger, "Mallory")

        assertNull(database.chatQueries.chatIdForPeer(stranger).awaitAsOneOrNull())
        assertEquals(emptyList(), chats.chatSummaries().first())
    }
}
