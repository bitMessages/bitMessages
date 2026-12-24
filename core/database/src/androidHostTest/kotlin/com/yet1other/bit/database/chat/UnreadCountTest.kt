package com.yet1other.bit.database.chat

import app.cash.sqldelight.async.coroutines.synchronous
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.yet1other.bit.common.AppDispatchers
import com.yet1other.bit.database.AppDatabase
import com.yet1other.bit.database.foreignKeysOn
import com.yet1other.bit.database.message.DefaultMessageDao
import com.yet1other.bit.database.message.MessageStatus
import com.yet1other.bit.database.message.NewIncoming
import com.yet1other.bit.database.message.NewOutgoing
import com.yet1other.bit.database.message.PeerDelete
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

/** The C2 unread badge (task 6): peer messages since the user last had the chat's newest messages on screen. */
class UnreadCountTest {

    private val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY, foreignKeysOn()).also {
        AppDatabase.Schema.synchronous().create(it)
    }
    private val database = AppDatabase(driver)
    private val peer = ByteArray(8) { 7 }
    private val other = ByteArray(8) { 8 }

    private fun TestScope.daos(): Pair<DefaultChatDao, DefaultMessageDao> {
        val dispatchers = AppDispatchers(io = StandardTestDispatcher(testScheduler))
        return DefaultChatDao(database, dispatchers) to DefaultMessageDao(database, dispatchers)
    }

    private fun id(n: Int) = ByteArray(16) { n.toByte() }

    private fun incoming(chat: Long, n: Int, from: ByteArray = peer) =
        NewIncoming(id(n), chat, from, senderSeq = n.toLong(), sentAtMs = 10L + n, receivedAtMs = 10L + n, body = "in $n", hops = 0)

    /** The caller's rule (§6.3) as Inbox gives it; InboxTest tests the rule itself. */
    private suspend fun DefaultMessageDao.insertIncoming(message: NewIncoming) =
        insertIncoming(message) { previous -> maxOf(minOf(message.sentAtMs, message.receivedAtMs), previous ?: Long.MIN_VALUE) }

    private suspend fun DefaultChatDao.unread(chat: Long): Long = chatSummaries().first().single { it.chat_id == chat }.unread

    @Test
    fun eachNewPeerMessageCountsOnceAndADuplicateDoesNot() = runTest {
        val (chats, messages) = daos()
        val chat = chats.ensurePrivateChat(peer, 1)
        assertEquals(0, chats.unread(chat))

        (1..3).forEach { messages.insertIncoming(incoming(chat, it)) }
        messages.insertIncoming(incoming(chat, 2))

        assertEquals(3, chats.unread(chat))
    }

    @Test
    fun ownMessagesAndOtherChatsLeaveTheCountAloneAndTheReadMarkClearsIt() = runTest {
        val (chats, messages) = daos()
        val chat = chats.ensurePrivateChat(peer, 1)
        val elsewhere = chats.ensurePrivateChat(other, 1)
        messages.insertIncoming(incoming(chat, 1))

        messages.insertOutgoing(NewOutgoing(id(2), chat, peer, "mine", 20, 999, MessageStatus.SENDING))
        messages.insertIncoming(incoming(elsewhere, 3, from = other))
        assertEquals(1, chats.unread(chat))

        messages.markChatRead(chat)
        assertEquals(0, chats.unread(chat), "the badge and the receipt are one write")
        assertEquals(1, chats.unread(elsewhere))
    }

    @Test
    fun clearingSetsZeroAndTheNextMessageCountsAgain() = runTest {
        val (chats, messages) = daos()
        val chat = chats.ensurePrivateChat(peer, 1)
        (1..2).forEach { messages.insertIncoming(incoming(chat, it)) }

        chats.clearUnread(chat)
        assertEquals(0, chats.unread(chat))
        chats.clearUnread(chat)
        assertEquals(0, chats.unread(chat))

        messages.insertIncoming(incoming(chat, 3))
        assertEquals(1, chats.unread(chat))
    }

    @Test
    fun deletingAnUnreadMessageLowersTheCountAndDeletingAReadOneDoesNot() = runTest {
        val (chats, messages) = daos()
        val chat = chats.ensurePrivateChat(peer, 1)
        (1..2).forEach { messages.insertIncoming(incoming(chat, it)) }
        chats.clearUnread(chat)
        messages.insertOutgoing(NewOutgoing(id(9), chat, peer, "mine", 25, 999, MessageStatus.SENDING))
        (3..5).forEach { messages.insertIncoming(incoming(chat, it)) }
        assertEquals(3, chats.unread(chat))

        messages.deleteOnThisPhone(listOf(id(1)), nowMs = 100)
        assertEquals(3, chats.unread(chat), "message 1 was read")

        messages.deleteOnThisPhone(listOf(id(4)), nowMs = 100)
        assertEquals(2, chats.unread(chat), "message 4 was unread")

        messages.deleteOnThisPhone(listOf(id(9)), nowMs = 100)
        assertEquals(2, chats.unread(chat), "an own message never counted")

        messages.applyPeerDelete(PeerDelete(ByteArray(16) { 42 }, peer, listOf(id(3), id(5)), receivedAtMs = 100))
        assertEquals(0, chats.unread(chat), "the peer took back both unread messages")

        messages.applyPeerDelete(PeerDelete(ByteArray(16) { 43 }, peer, listOf(id(2)), receivedAtMs = 100))
        assertEquals(0, chats.unread(chat), "never below zero")
    }

    @Test
    fun clearingAChatWithUnreadMessagesLeavesNoneAndTheNextOneCounts() = runTest {
        val (chats, messages) = daos()
        val chat = chats.ensurePrivateChat(peer, 1)
        (1..5).forEach { messages.insertIncoming(incoming(chat, it)) }
        chats.clearUnread(chat)
        (6..8).forEach { messages.insertIncoming(incoming(chat, it)) }
        messages.insertOutgoing(NewOutgoing(id(9), chat, peer, "mine", 30, 999, MessageStatus.SENDING))
        assertEquals(3, chats.unread(chat))

        messages.deleteOnThisPhone((1..9).map(::id), nowMs = 100)

        assertEquals(0, chats.unread(chat))
        messages.insertIncoming(incoming(chat, 10))
        assertEquals(1, chats.unread(chat), "a message after the clear counts")
    }

    @Test
    fun clearingAChatWithNothingUnreadLeavesZero() = runTest {
        val (chats, messages) = daos()
        val chat = chats.ensurePrivateChat(peer, 1)
        (1..4).forEach { messages.insertIncoming(incoming(chat, it)) }
        chats.clearUnread(chat)

        messages.deleteOnThisPhone((4 downTo 1).map(::id), nowMs = 100)

        assertEquals(0, chats.unread(chat))
    }

    @Test
    fun deletingSomeReadAndSomeUnreadAtOnceLowersByTheUnreadOnes() = runTest {
        val (chats, messages) = daos()
        val chat = chats.ensurePrivateChat(peer, 1)
        val elsewhere = chats.ensurePrivateChat(other, 1)
        (1..4).forEach { messages.insertIncoming(incoming(chat, it)) }
        chats.clearUnread(chat)
        (5..8).forEach { messages.insertIncoming(incoming(chat, it)) }
        (20..21).forEach { messages.insertIncoming(incoming(elsewhere, it, from = other)) }

        // Read 2 and 3, unread 5 and 8, in either order, and one unread message of another chat.
        messages.deleteOnThisPhone(listOf(id(8), id(2), id(5), id(3), id(21)), nowMs = 100)

        assertEquals(2, chats.unread(chat), "6 and 7 are still unread")
        assertEquals(1, chats.unread(elsewhere))
    }

    @Test
    fun aPeerDeletingSomeOfItsMessagesAtOnceLowersByTheUnreadOnes() = runTest {
        val (chats, messages) = daos()
        val chat = chats.ensurePrivateChat(peer, 1)
        (1..2).forEach { messages.insertIncoming(incoming(chat, it)) }
        chats.clearUnread(chat)
        (3..5).forEach { messages.insertIncoming(incoming(chat, it)) }

        messages.applyPeerDelete(PeerDelete(ByteArray(16) { 44 }, peer, listOf(id(1), id(4), id(5), id(99)), receivedAtMs = 100))

        assertEquals(1, chats.unread(chat))
    }

    @Test
    fun aMessageThatCameAfterTheChatWasShownSurvivesTheClearAndStaysUnread() = runTest {
        val (chats, messages) = daos()
        val chat = chats.ensurePrivateChat(peer, 1)
        (1..3).forEach { messages.insertIncoming(incoming(chat, it)) }
        val shown = (1..3).map(::id)
        messages.insertIncoming(incoming(chat, 4))

        messages.deleteOnThisPhone(shown, nowMs = 100)

        assertEquals(1, chats.unread(chat))
        assertEquals(listOf("in 4"), messages.messages(chat).first().map { it.body })
    }
}
