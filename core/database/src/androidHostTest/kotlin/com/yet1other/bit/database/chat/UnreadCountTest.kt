package com.yet1other.bit.database.chat

import app.cash.sqldelight.Query
import app.cash.sqldelight.async.coroutines.synchronous
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.yet1other.bit.common.AppDispatchers
import com.yet1other.bit.database.AppDatabase
import com.yet1other.bit.database.foreignKeysOn
import com.yet1other.bit.database.message.DefaultMessageDao
import com.yet1other.bit.database.message.messagesOf
import com.yet1other.bit.database.message.model.MessageStatus
import com.yet1other.bit.database.message.model.NewIncoming
import com.yet1other.bit.database.message.model.NewOutgoing
import com.yet1other.bit.database.message.model.PeerDelete
import com.yet1other.bit.database.message.readAll
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest

/** The C2 unread badge (task 6): peer messages since the user last had the chat's newest messages on screen. */
class UnreadCountTest {

    private val driver =
        JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY, foreignKeysOn()).also {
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
        NewIncoming(
            id(n),
            chat,
            from,
            senderSeq = n.toLong(),
            sentAtMs = 10L + n,
            receivedAtMs = 10L + n,
            body = "in $n",
            hops = 0,
        )

    /** The caller's rule (§6.3) as Inbox gives it; InboxTest tests the rule itself. */
    private suspend fun DefaultMessageDao.insertIncoming(message: NewIncoming) =
        insertIncoming(message) { previous ->
            maxOf(minOf(message.sentAtMs, message.receivedAtMs), previous ?: Long.MIN_VALUE)
        }

    private suspend fun DefaultChatDao.unread(chat: Long): Long =
        chatSummaries().first().single { it.chat_id == chat }.unread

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

        database.readAll(chat)
        assertEquals(0, chats.unread(chat), "the badge and the receipt are one write")
        assertEquals(1, chats.unread(elsewhere))
    }

    @Test
    fun clearingSetsZeroAndTheNextMessageCountsAgain() = runTest {
        val (chats, messages) = daos()
        val chat = chats.ensurePrivateChat(peer, 1)
        (1..2).forEach { messages.insertIncoming(incoming(chat, it)) }

        database.readAll(chat, tellPeer = false)
        assertEquals(0, chats.unread(chat))
        database.readAll(chat, tellPeer = false)
        assertEquals(0, chats.unread(chat))

        messages.insertIncoming(incoming(chat, 3))
        assertEquals(1, chats.unread(chat))
    }

    @Test
    fun deletingAnUnreadMessageLowersTheCountAndDeletingAReadOneDoesNot() = runTest {
        val (chats, messages) = daos()
        val chat = chats.ensurePrivateChat(peer, 1)
        (1..2).forEach { messages.insertIncoming(incoming(chat, it)) }
        database.readAll(chat, tellPeer = false)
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
        database.readAll(chat, tellPeer = false)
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
        database.readAll(chat, tellPeer = false)

        messages.deleteOnThisPhone((4 downTo 1).map(::id), nowMs = 100)

        assertEquals(0, chats.unread(chat))
    }

    @Test
    fun deletingSomeReadAndSomeUnreadAtOnceLowersByTheUnreadOnes() = runTest {
        val (chats, messages) = daos()
        val chat = chats.ensurePrivateChat(peer, 1)
        val elsewhere = chats.ensurePrivateChat(other, 1)
        (1..4).forEach { messages.insertIncoming(incoming(chat, it)) }
        database.readAll(chat, tellPeer = false)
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
        database.readAll(chat, tellPeer = false)
        (3..5).forEach { messages.insertIncoming(incoming(chat, it)) }

        messages.applyPeerDelete(
            PeerDelete(ByteArray(16) { 44 }, peer, listOf(id(1), id(4), id(5), id(99)), receivedAtMs = 100),
        )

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
        assertEquals(listOf("in 4"), database.messagesOf(chat).map { it.body })
    }

    /** 3 came before 2 did, and 2 stands above it. */
    @Test
    fun readingALateMessageAboveLeavesTheOnesBelowUnread() = runTest {
        val (chats, messages) = daos()
        val chat = chats.ensurePrivateChat(peer, 1)
        listOf(1, 3, 4, 2).forEach { messages.insertIncoming(incoming(chat, it)) }

        messages.markReadUpTo(chat, id(2), tellPeer = true, nowMs = 1)

        assertEquals(2, chats.unread(chat))
        assertContentEquals(id(2), messages.owedReadMark(peer))
        messages.deleteOnThisPhone(listOf(id(3)), nowMs = 100)
        assertEquals(1, chats.unread(chat), "3 was one of the two")
    }

    @Test
    fun theReadMarkNeverGoesBackAndAMessageThatIsGoneOrYoursChangesNothing() = runTest {
        val (chats, messages) = daos()
        val chat = chats.ensurePrivateChat(peer, 1)
        val elsewhere = chats.ensurePrivateChat(other, 1)
        (1..4).forEach { messages.insertIncoming(incoming(chat, it)) }
        messages.insertOutgoing(NewOutgoing(id(9), chat, peer, "mine", 40, 999, MessageStatus.SENDING))

        assertContentEquals(peer, messages.markReadUpTo(chat, id(3), tellPeer = true, nowMs = 1))
        assertNull(messages.markReadUpTo(chat, id(1), tellPeer = true, nowMs = 1))
        assertNull(messages.markReadUpTo(chat, id(9), tellPeer = true, nowMs = 1), "yours")
        assertNull(messages.markReadUpTo(chat, id(77), tellPeer = true, nowMs = 1), "gone")
        assertNull(messages.markReadUpTo(elsewhere, id(4), tellPeer = true, nowMs = 1), "of another chat")

        assertEquals(1, chats.unread(chat))
        assertContentEquals(id(3), messages.owedReadMark(peer))
    }

    @Test
    fun withoutReceiptsOnlyTheUnreadOnesGo() = runTest {
        val (chats, messages) = daos()
        val chat = chats.ensurePrivateChat(peer, 1)
        (1..2).forEach { messages.insertIncoming(incoming(chat, it)) }

        assertNull(messages.markReadUpTo(chat, id(2), tellPeer = false, nowMs = 1))

        assertEquals(0, chats.unread(chat))
        assertNull(messages.owedReadMark(peer))
    }

    /**
     * The peer's clock went back after 1: 2 stands above it, and a READ for 2 would tell the peer that 1 was read too.
     */
    @Test
    fun theReadMarkStopsBelowAnUnreadMessageAlsoWhenThePeersClockWentBack() = runTest {
        val (chats, messages) = daos()
        val chat = chats.ensurePrivateChat(peer, 1)
        messages.insertIncoming(incoming(chat, 1)) { 100 }
        messages.insertIncoming(incoming(chat, 2)) { 50 }

        assertNull(messages.markReadUpTo(chat, id(2), tellPeer = true, nowMs = 1))
        assertEquals(1, chats.unread(chat))
        assertNull(messages.owedReadMark(peer))

        assertContentEquals(peer, messages.markReadUpTo(chat, id(1), tellPeer = true, nowMs = 1))
        assertEquals(0, chats.unread(chat))
    }

    /**
     * The peer's clock is ahead: 3 came first, and 2, late, stands below it. Read in that order, both are read at the
     * peer.
     */
    @Test
    fun onceAllIsReadTheMarkIsTheHighestNumberNotTheLastShown() = runTest {
        val (chats, messages) = daos()
        val chat = chats.ensurePrivateChat(peer, 1)
        messages.insertIncoming(incoming(chat, 1)) { 50 }
        messages.insertIncoming(incoming(chat, 3)) { 100 }
        messages.insertIncoming(incoming(chat, 2)) { 200 }

        messages.markReadUpTo(chat, id(3), tellPeer = true, nowMs = 1)
        assertContentEquals(id(1), messages.owedReadMark(peer), "2 is unread, and a READ for 3 would cover it")
        messages.markReadUpTo(chat, id(2), tellPeer = true, nowMs = 1)

        assertContentEquals(id(3), messages.owedReadMark(peer))
    }

    /** The user stands still with unread messages below. */
    @Test
    fun readingTheSameAgainWithUnreadOnesBelowChangesNoMessage() = runTest {
        val (chats, messages) = daos()
        val chat = chats.ensurePrivateChat(peer, 1)
        (1..10).forEach { messages.insertIncoming(incoming(chat, it)) }
        messages.markReadUpTo(chat, id(3), tellPeer = true, nowMs = 1)
        var changes = 0
        driver.addListener("private_message", listener = Query.Listener { changes++ })

        repeat(5) { messages.markReadUpTo(chat, id(3), tellPeer = true, nowMs = 1) }

        assertEquals(0, changes)
        messages.markReadUpTo(chat, id(4), tellPeer = true, nowMs = 1)
        assertEquals(1, changes, "the listener works")
    }

    @Test
    fun ofMessagesOfOneTimeOnlyThoseUpToTheReadOneGo() = runTest {
        val (chats, messages) = daos()
        val chat = chats.ensurePrivateChat(peer, 1)
        (1..3).forEach { n -> messages.insertIncoming(incoming(chat, n)) { 100 } }

        messages.markReadUpTo(chat, id(2), tellPeer = true, nowMs = 1)

        assertEquals(1, chats.unread(chat))
        assertContentEquals(id(2), messages.owedReadMark(peer))
    }

    @Test
    fun aLateMessageThatStandsLastDoesNotTakeTheReadMarkBack() = runTest {
        val (chats, messages) = daos()
        val chat = chats.ensurePrivateChat(peer, 1)
        messages.insertIncoming(incoming(chat, 3)) { 100 }
        database.readAll(chat)
        messages.insertIncoming(incoming(chat, 2)) { 200 }

        assertNull(database.readAll(chat))

        assertEquals(0, chats.unread(chat))
        assertContentEquals(id(3), messages.owedReadMark(peer))
    }

    /** An open chat marks itself read whenever its messages change, so this must not count as a change. */
    @Test
    fun readingAChatThatIsReadChangesNoMessage() = runTest {
        val (chats, messages) = daos()
        val chat = chats.ensurePrivateChat(peer, 1)
        (1..2).forEach { messages.insertIncoming(incoming(chat, it)) }
        database.readAll(chat)
        var changes = 0
        val listener = Query.Listener { changes++ }
        driver.addListener("private_message", listener = listener)

        database.readAll(chat)
        messages.markReadUpTo(chat, id(2), tellPeer = true, nowMs = 1)
        messages.markReadUpTo(chat, id(1), tellPeer = false, nowMs = 1)
        database.readAll(chat, tellPeer = false)
        assertEquals(0, changes)

        messages.insertIncoming(incoming(chat, 3))
        assertEquals(1, changes, "the listener works")
    }
}
