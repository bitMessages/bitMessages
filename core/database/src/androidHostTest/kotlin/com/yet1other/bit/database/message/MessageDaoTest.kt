package com.yet1other.bit.database.message

import app.cash.sqldelight.async.coroutines.awaitAsOne
import app.cash.sqldelight.async.coroutines.synchronous
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.yet1other.bit.common.AppDispatchers
import com.yet1other.bit.database.AppDatabase
import com.yet1other.bit.database.chat.DefaultChatDao
import com.yet1other.bit.database.foreignKeysOn
import com.yet1other.bit.database.live.DefaultLiveDao
import com.yet1other.bit.database.live.LiveKind
import com.yet1other.bit.database.live.NewLiveEntry
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class MessageDaoTest {

    private val driver = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY, foreignKeysOn()).also {
        AppDatabase.Schema.synchronous().create(it)
    }
    private val database = AppDatabase(driver)
    private val peer = ByteArray(8) { 7 }

    private fun TestScope.daos(): Pair<DefaultChatDao, DefaultMessageDao> {
        val dispatchers = AppDispatchers(io = StandardTestDispatcher(testScheduler))
        return DefaultChatDao(database, dispatchers) to DefaultMessageDao(database, dispatchers)
    }

    private fun id(n: Int) = ByteArray(16) { n.toByte() }

    /** The caller's rule (§6.3) as Inbox gives it; InboxTest tests the rule itself. */
    private suspend fun DefaultMessageDao.insertIncoming(message: NewIncoming) =
        insertIncoming(message) { previous -> maxOf(minOf(message.sentAtMs, message.receivedAtMs), previous ?: Long.MIN_VALUE) }

    private suspend fun DefaultMessageDao.setOwnReactions(set: OwnReactions, encode: (Long) -> ByteArray) =
        setOwnReactions(set, { last -> maxOf(set.nowMs, (last ?: 0) + 1) }, encode)

    @Test
    fun aPeerHasOnePrivateChat() = runTest {
        val (chats, _) = daos()

        val first = chats.ensurePrivateChat(peer, nowMs = 1)
        val second = chats.ensurePrivateChat(peer, nowMs = 2)

        assertEquals(first, second)
        assertEquals(1, chats.chatSummaries().first().size)
        assertContentEquals(peer, chats.peerOf(first))
    }

    @Test
    fun anOutgoingMessageAndItsOutboxEntryAreWrittenTogether() = runTest {
        val (chats, messages) = daos()
        val chat = chats.ensurePrivateChat(peer, 1)

        val seq1 = messages.insertOutgoing(NewOutgoing(id(1), chat, peer, "a", 10, 999, MessageStatus.SENDING))
        val seq2 = messages.insertOutgoing(NewOutgoing(id(2), chat, peer, "b", 11, 999, MessageStatus.QUEUED))

        assertEquals(listOf(1L, 2L), listOf(seq1, seq2))
        assertEquals(listOf("PENDING", "PENDING"), messages.openOutbox().map { it.state })
        assertEquals(listOf("SENDING", "QUEUED"), messages.messages(chat).first().map { it.status })
        assertEquals("b", chats.chatSummaries().first().single().last_body)
    }

    /** The ack of a message can be stored after a read mark that came later: the order of the two writes does not matter. */
    @Test
    fun anAckStoredAfterALaterReadMarkMakesTheMessageRead() = runTest {
        val (chats, messages) = daos()
        val chat = chats.ensurePrivateChat(peer, 1)
        for (n in 1..4) messages.insertOutgoing(NewOutgoing(id(n), chat, peer, "$n", 10L + n, 999, MessageStatus.SENDING))

        messages.applyPeerRead(peer, id(3), atMs = 50)
        messages.markDelivered(id(1), atMs = 40) // came before the mark
        messages.markDelivered(id(2), atMs = 60) // came after it: the peer had not seen this one
        messages.markDelivered(id(4), atMs = 40) // after the marked one

        assertEquals(listOf("READ", "DELIVERED", "READ", "DELIVERED"), messages.messages(chat).first().map { it.status })
        val first = messages.details(chat, id(1))
        assertEquals(40L to 50L, first?.delivered_at to first?.read_at)
    }

    @Test
    fun theOutboxStatesMoveTheMessageStatus() = runTest {
        val (chats, messages) = daos()
        val chat = chats.ensurePrivateChat(peer, 1)
        messages.insertOutgoing(NewOutgoing(id(1), chat, peer, "a", 10, 999, MessageStatus.SENDING))

        messages.markInFlight(id(1), packetId = 42)
        assertEquals("SENDING", messages.messages(chat).first().single().status, "written, no hop ack yet (ADR-028)")
        assertEquals("IN_FLIGHT", messages.openOutbox().single().state)

        messages.markSent(id(1))
        assertEquals("SENT", messages.messages(chat).first().single().status, "hop-acked")
        val open = messages.openOutbox().single()
        assertEquals("IN_FLIGHT", open.state)
        assertEquals("SENT", open.status, "a restart sees the hop ack and waits for the end-to-end ack")

        messages.markPending(id(1), MessageStatus.QUEUED)
        assertEquals("QUEUED", messages.messages(chat).first().single().status)

        messages.markDelivered(id(1), atMs = 50)
        messages.markDelivered(id(1), atMs = 60) // idempotent
        val row = messages.messages(chat).first().single()
        assertEquals("DELIVERED", row.status)
        assertEquals(50L, row.delivered_at)
        assertTrue(messages.openOutbox().isEmpty())

        messages.markPending(id(1), MessageStatus.SENDING)
        assertEquals("DELIVERED", messages.messages(chat).first().single().status, "Delivered never goes back")
    }

    @Test
    fun aDuplicateIncomingMessageIsStoredOnceButOwedAnAckAgain() = runTest {
        val (chats, messages) = daos()
        val chat = chats.ensurePrivateChat(peer, 1)
        val incoming = NewIncoming(id(9), chat, peer, senderSeq = 1, sentAtMs = 100, receivedAtMs = 105, body = "hi", hops = 0)

        assertTrue(messages.insertIncoming(incoming))
        messages.deletePendingAcks(peer, listOf(id(9)))
        assertFalse(messages.insertIncoming(incoming))

        assertEquals(1, messages.messages(chat).first().size)
        assertEquals(1, messages.pendingAcks(peer).size)
    }

    @Test
    fun incomingSortsByMinOfSentAndReceivedButNeverBeforeTheSendersEarlierMessage() = runTest {
        val (chats, messages) = daos()
        val chat = chats.ensurePrivateChat(peer, 1)

        messages.insertIncoming(NewIncoming(id(1), chat, peer, 1, sentAtMs = 500, receivedAtMs = 600, body = "one", hops = 0))
        // Sender's clock went back: sent_at 200 < the first message's key; clamped to 500.
        messages.insertIncoming(NewIncoming(id(2), chat, peer, 2, sentAtMs = 200, receivedAtMs = 700, body = "two", hops = 0))

        val rows = messages.messages(chat).first()
        assertEquals(listOf("one", "two"), rows.map { it.body })
        assertEquals(listOf(500L, 500L), rows.map { it.sort_key })
    }

    @Test
    fun aReplyCarriesTheQuotedMessageWhenThisPhoneHasIt() = runTest {
        val (chats, messages) = daos()
        val chat = chats.ensurePrivateChat(peer, 1)
        messages.insertIncoming(NewIncoming(id(1), chat, peer, 1, sentAtMs = 100, receivedAtMs = 100, body = "lunch?", hops = 0))
        messages.insertOutgoing(NewOutgoing(id(2), chat, peer, "yes", 200, 999, MessageStatus.QUEUED, replyTo = id(1)))
        messages.insertIncoming(
            NewIncoming(id(3), chat, peer, 2, sentAtMs = 300, receivedAtMs = 300, body = "?", hops = 0, replyTo = id(7)),
        )

        val (question, answer, orphan) = messages.messages(chat).first()
        assertEquals(null, question.reply_to)
        assertContentEquals(id(1), answer.reply_to)
        assertEquals("lunch?", answer.reply_body)
        assertEquals(false, answer.reply_mine)
        assertContentEquals(id(7), orphan.reply_to, "the id is kept even when the quoted message never arrived")
        assertEquals(null, orphan.reply_body)
        assertContentEquals(id(1), messages.outgoingForSend(id(2))!!.reply_to)
    }

    @Test
    fun schemaOneMigratesAndKeepsItsMessagesAndOutbox() = runTest {
        val old = JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY)
        // The message and outbox tables as schema 1 created them (M2, before replies and reactions).
        old.execute(
            null,
            """
            CREATE TABLE message (
                message_id BLOB NOT NULL PRIMARY KEY, chat_id INTEGER NOT NULL, sender BLOB, sender_seq INTEGER NOT NULL,
                sent_at INTEGER NOT NULL, received_at INTEGER, sort_key INTEGER NOT NULL, kind TEXT NOT NULL,
                body TEXT NOT NULL, status TEXT NOT NULL, delivered_at INTEGER, hops INTEGER
            )
            """.trimIndent(),
            0,
        )
        old.execute(
            null,
            """
            CREATE TABLE outbox (
                outbox_id INTEGER NOT NULL PRIMARY KEY AUTOINCREMENT,
                message_id BLOB NOT NULL UNIQUE REFERENCES message(message_id), recipient BLOB NOT NULL,
                kind TEXT NOT NULL, state TEXT NOT NULL, attempts INTEGER NOT NULL DEFAULT 0, next_attempt_at INTEGER,
                expires_at INTEGER NOT NULL, last_packet_id INTEGER, last_error TEXT
            )
            """.trimIndent(),
            0,
        )
        old.execute(
            null,
            "CREATE TABLE chat (chat_id INTEGER NOT NULL PRIMARY KEY AUTOINCREMENT, kind TEXT NOT NULL, " +
                "peer_id BLOB UNIQUE, unread INTEGER NOT NULL DEFAULT 0, last_activity INTEGER NOT NULL)",
            0,
        )
        old.execute(null, "INSERT INTO chat VALUES (1, 'PRIVATE', X'07', 0, 10)", 0)
        // The migration of chat.touched writes one row here.
        old.execute(null, "CREATE TABLE setting (key TEXT NOT NULL PRIMARY KEY, value TEXT NOT NULL)", 0)
        // 8.sqm adds columns to these two, and 10.sqm reads first_seen.
        old.execute(null, "CREATE TABLE peer (peer_id BLOB NOT NULL PRIMARY KEY, first_seen INTEGER NOT NULL)", 0)
        old.execute(null, "CREATE TABLE identity (id INTEGER NOT NULL PRIMARY KEY)", 0)
        old.execute(null, "CREATE INDEX outbox_state ON outbox(state, next_attempt_at)", 0)
        old.execute(null, "CREATE INDEX outbox_recipient ON outbox(recipient, state)", 0)
        old.execute(null, "INSERT INTO message VALUES (X'01', 1, NULL, 1, 10, NULL, 10, 'TEXT', 'old', 'SENT', NULL, NULL)", 0)
        old.execute(null, "INSERT INTO outbox VALUES (7, X'01', X'07', 'PRIVATE_TEXT', 'IN_FLIGHT', 2, NULL, 999, 42, NULL)", 0)

        AppDatabase.Schema.synchronous().migrate(old, oldVersion = 1, newVersion = AppDatabase.Schema.version)

        val replyTo = old.executeQuery(
            null,
            "SELECT body, reply_to FROM private_message",
            { cursor ->
                cursor.next()
                app.cash.sqldelight.db.QueryResult.Value(cursor.getString(0) to cursor.getBytes(1))
            },
            0,
        ).value
        assertEquals("old" to null, replyTo)
        val outbox = old.executeQuery(
            null,
            "SELECT outbox_id, state, attempts, last_packet_id, payload FROM outbox",
            { cursor ->
                cursor.next()
                app.cash.sqldelight.db.QueryResult.Value(
                    listOf(cursor.getLong(0), cursor.getString(1), cursor.getLong(2), cursor.getLong(3), cursor.getBytes(4)),
                )
            },
            0,
        ).value
        assertEquals(listOf<Any?>(7L, "IN_FLIGHT", 2L, 42L, null), outbox)
        // The rebuilt outbox and the new tables take the new queries.
        val migrated = AppDatabase(old)
        migrated.outboxQueries.insertEvent(id(9), peer, "REACTION", 999, byteArrayOf(4))
        migrated.reactionQueries.putSet(id(1), ByteArray(0), 5, id(9))
        assertEquals(2, migrated.outboxQueries.openEntries().executeAsList().size)
        migrated.deletedMessageQueries.insertTombstone(id(2), peer, 5)
        assertEquals(1, migrated.deletedMessageQueries.countTombstones(id(2), peer).executeAsOne())
        // Schema 5: the chat keeps its row and owes no read mark; the message has no read time.
        assertEquals(null, migrated.chatQueries.owedReadMark(byteArrayOf(7)).executeAsOneOrNull())
        assertEquals(1, migrated.chatQueries.setReadMark(id(3), 1))
        assertContentEquals(id(3), migrated.chatQueries.owedReadMark(byteArrayOf(7)).executeAsOne())
    }

    @Test
    fun ownReactionsAreStoredAndQueuedWithAGrowingVersion() = runTest {
        val (chats, messages) = daos()
        val chat = chats.ensurePrivateChat(peer, 1)
        messages.insertOutgoing(NewOutgoing(id(1), chat, peer, "a", 10, 999, MessageStatus.SENDING))
        val encoded = mutableListOf<Long>()

        val first = messages.setOwnReactions(OwnReactions(id(20), id(1), listOf("👍", "🔥"), nowMs = 100, expiresAtMs = 999)) {
            encoded += it
            byteArrayOf(4, it.toByte())
        }
        assertIs<OwnReactionsResult.Committed>(first)
        assertContentEquals(peer, first.recipient)
        assertEquals(100, first.version)
        assertEquals(null, first.replaced)
        assertContentEquals(byteArrayOf(4, 100), messages.eventToSend(id(20))?.payload)
        val shown = messages.reactions(chat).first()
        assertEquals(listOf("👍", "🔥"), shown.map { it.emoji }, "in the order chosen")
        assertTrue(shown.all { it.mine && it.pending }, "mine, not yet acked")

        // The clock stepped back: the version still grows. The unacked first set is superseded.
        val second = messages.setOwnReactions(OwnReactions(id(21), id(1), listOf("🔥"), nowMs = 50, expiresAtMs = 999)) {
            byteArrayOf(4)
        }
        assertIs<OwnReactionsResult.Committed>(second)
        assertEquals(101, second.version)
        assertContentEquals(id(20), second.replaced)
        assertEquals(null, messages.eventToSend(id(20)), "the superseded event is not sent")
        assertEquals("DONE", database.outboxQueries.stateOf(id(20)).executeAsOne())

        assertEquals(OwnReactionsResult.Unchanged, messages.setOwnReactions(OwnReactions(id(22), id(1), listOf("🔥"), 200, 999)) { ByteArray(0) })

        messages.markDelivered(id(21), atMs = 300)
        assertFalse(messages.reactions(chat).first().single().pending, "acked by the peer")
        assertEquals(listOf(100L), encoded, "the payload is built with the stored version")
    }

    @Test
    fun aReactionToAMessageThatIsNotHereIsNotQueued() = runTest {
        val (_, messages) = daos()
        assertEquals(
            OwnReactionsResult.NoSuchMessage,
            messages.setOwnReactions(OwnReactions(id(20), id(1), listOf("👍"), 100, 999)) { ByteArray(0) },
        )
    }

    @Test
    fun aPeersReactionsApplyOnlyToItsChatAndANewerVersionButAreAlwaysAcked() = runTest {
        val (chats, messages) = daos()
        val chat = chats.ensurePrivateChat(peer, 1)
        val stranger = ByteArray(8) { 9 }
        chats.ensurePrivateChat(stranger, 1)
        messages.insertOutgoing(NewOutgoing(id(1), chat, peer, "a", 10, 999, MessageStatus.SENDING))

        assertEquals(
            PeerReactionsResult.Applied,
            messages.applyPeerReactions(PeerReactions(id(30), id(1), peer, version = 5, emoji = listOf("❤️"), receivedAtMs = 20)),
        )
        assertEquals(
            PeerReactionsResult.Ignored,
            messages.applyPeerReactions(PeerReactions(id(31), id(1), peer, version = 4, emoji = listOf("😂"), receivedAtMs = 21)),
            "an older set that arrived late",
        )
        assertEquals(
            PeerReactionsResult.Ignored,
            messages.applyPeerReactions(PeerReactions(id(32), id(1), stranger, version = 9, emoji = listOf("👎"), receivedAtMs = 22)),
            "a message outside the stranger's chat",
        )

        val shown = messages.reactions(chat).first().single()
        assertEquals("❤️", shown.emoji)
        assertFalse(shown.mine || shown.pending)
        assertEquals(listOf(id(30), id(31)).map { it.toList() }, messages.pendingAcks(peer).map { it.toList() })
        assertEquals(listOf(id(32).toList()), messages.pendingAcks(stranger).map { it.toList() })

        assertEquals(
            PeerReactionsResult.Applied,
            messages.applyPeerReactions(PeerReactions(id(33), id(1), peer, version = 6, emoji = emptyList(), receivedAtMs = 23)),
        )
        assertEquals(emptyList(), messages.reactions(chat).first(), "an empty set removes them")
    }

    @Test
    fun aReactionToAMessageNotHereYetSaysSoUnlessTheMessageWasDeletedHere() = runTest {
        val (chats, messages) = daos()
        val chat = chats.ensurePrivateChat(peer, 1)
        val early = PeerReactions(id(40), id(2), peer, version = 1, emoji = listOf("👍"), receivedAtMs = 30)
        assertEquals(PeerReactionsResult.NoMessage, messages.applyPeerReactions(early))
        assertEquals(listOf(id(40).toList()), messages.pendingAcks(peer).map { it.toList() }, "acked all the same")

        messages.insertIncoming(NewIncomingFrom(peer, chat, 2))
        messages.deletePendingAcks(peer, listOf(id(2), id(40)))
        assertEquals(PeerReactionsResult.Applied, messages.applyPeerReactions(early, oweAck = false), "tried again once it came")
        assertEquals(emptyList(), messages.pendingAcks(peer), "no second ack owed")
        assertEquals(listOf("👍"), messages.reactions(chat).first().map { it.emoji })

        messages.deleteOnThisPhone(listOf(id(2)), nowMs = 40)
        assertEquals(
            PeerReactionsResult.Ignored,
            messages.applyPeerReactions(PeerReactions(id(41), id(2), peer, version = 2, emoji = listOf("😂"), receivedAtMs = 41)),
            "deleted here: not worth waiting for",
        )
    }

    private fun NewIncomingFrom(sender: ByteArray, chat: Long, n: Int, seq: Long = n.toLong()) =
        NewIncoming(id(n), chat, sender, seq, sentAtMs = 10L + n, receivedAtMs = 10L + n, body = "in $n", hops = 0)

    private fun List<ByteArray>.asLists() = map { it.toList() }.toSet()

    @Test
    fun deleteForEveryoneRemovesOwnMessagesAndQueuesOneEventForAllOfThem() = runTest {
        val (chats, messages) = daos()
        val chat = chats.ensurePrivateChat(peer, 1)
        messages.insertOutgoing(NewOutgoing(id(1), chat, peer, "sent", 10, 999, MessageStatus.SENDING))
        messages.markInFlight(id(1), packetId = 5)
        messages.insertOutgoing(NewOutgoing(id(2), chat, peer, "never left", 11, 999, MessageStatus.QUEUED))
        messages.insertOutgoing(NewOutgoing(id(3), chat, peer, "delivered", 12, 999, MessageStatus.SENDING))
        messages.markDelivered(id(3), atMs = 13)
        messages.insertOutgoing(NewOutgoing(id(4), chat, peer, "kept", 14, 999, MessageStatus.QUEUED))
        messages.setOwnReactions(OwnReactions(id(20), id(1), listOf("👍"), 100, 999)) { byteArrayOf(4) }
        val named = mutableListOf<ByteArray>()

        val result = messages.deleteForEveryone(OwnDelete(listOf(id(1), id(2), id(3), id(9)), 200, 999) { id(40) }) { event, targets ->
            assertContentEquals(id(40), event)
            named += targets
            byteArrayOf(9, targets.size.toByte())
        }

        assertIs<DeleteResult.Committed>(result)
        assertEquals(3, result.deleted, "the unknown id is skipped")
        assertContentEquals(peer, result.recipient)
        assertEquals(listOf(id(40)).asLists(), result.events.asLists())
        assertEquals(listOf(id(1), id(2), id(3)).asLists(), named.asLists(), "a queued one too: its send may be under way")
        assertEquals(listOf(id(1), id(2), id(20)).asLists(), result.cancelled.asLists(), "open entries, the reaction's too")
        assertContentEquals(byteArrayOf(9, 3), messages.eventToSend(id(40))?.payload)
        assertEquals(listOf("kept"), messages.messages(chat).first().map { it.body })
        assertEquals(emptyList(), messages.reactions(chat).first())
        assertEquals(listOf(id(4), id(40)).asLists(), messages.openOutbox().map { it.message_id }.asLists())
    }

    @Test
    fun deleteForEveryoneOnlyTakesThisPhonesOwnMessagesOfOneChat() = runTest {
        val (chats, messages) = daos()
        val chat = chats.ensurePrivateChat(peer, 1)
        val other = chats.ensurePrivateChat(ByteArray(8) { 9 }, 1)
        messages.insertOutgoing(NewOutgoing(id(1), chat, peer, "mine", 10, 999, MessageStatus.QUEUED))
        messages.insertOutgoing(NewOutgoing(id(2), other, ByteArray(8) { 9 }, "mine elsewhere", 10, 999, MessageStatus.QUEUED))
        messages.insertIncoming(NewIncomingFrom(peer, chat, 3))

        assertEquals(DeleteResult.NotOwn, messages.deleteForEveryone(OwnDelete(listOf(id(1), id(3)), 20, 999) { id(40) }) { _, _ -> ByteArray(0) })
        assertEquals(DeleteResult.NotOwn, messages.deleteForEveryone(OwnDelete(listOf(id(1), id(2)), 20, 999) { id(41) }) { _, _ -> ByteArray(0) })
        assertEquals(2, messages.messages(chat).first().size, "nothing removed")

        val queued = messages.deleteForEveryone(OwnDelete(listOf(id(1)), 20, 999) { id(42) }) { _, _ -> byteArrayOf(9) }
        assertIs<DeleteResult.Committed>(queued)
        assertContentEquals(peer, queued.recipient, "a queued message gets a DELETE too")
        assertEquals(listOf(id(42)).asLists(), queued.events.asLists())
        assertEquals(listOf(id(1)).asLists(), queued.cancelled.asLists())
    }

    @Test
    fun deleteForEveryoneSplitsMoreThan32TargetsIntoSeveralEvents() = runTest {
        val (chats, messages) = daos()
        val chat = chats.ensurePrivateChat(peer, 1)
        val ids = (1..40).map { n -> ByteArray(16) { if (it == 0) n.toByte() else 1 } }
        ids.forEach { messages.insertOutgoing(NewOutgoing(it, chat, peer, "m", 10, 999, MessageStatus.SENDING)); messages.markInFlight(it, 1) }
        var next = 100
        val sizes = mutableListOf<Int>()

        val result = messages.deleteForEveryone(OwnDelete(ids, 20, 999) { id(next++) }) { _, targets -> sizes += targets.size; byteArrayOf(9) }

        assertIs<DeleteResult.Committed>(result)
        assertEquals(40, result.deleted)
        assertEquals(listOf(32, 8), sizes)
        assertEquals(listOf(id(100), id(101)).asLists(), result.events.asLists())
    }

    @Test
    fun aPeersDeleteRemovesOnlyItsOwnMessagesAndKeepsThemFromComingBack() = runTest {
        val (chats, messages) = daos()
        val chat = chats.ensurePrivateChat(peer, 1)
        val stranger = ByteArray(8) { 9 }
        val strangerChat = chats.ensurePrivateChat(stranger, 1)
        assertTrue(messages.insertIncoming(NewIncomingFrom(peer, chat, 1)))
        messages.insertOutgoing(NewOutgoing(id(2), chat, peer, "mine", 10, 999, MessageStatus.SENDING))
        messages.setOwnReactions(OwnReactions(id(20), id(1), listOf("👍"), 100, 999)) { byteArrayOf(4) }

        val result = messages.applyPeerDelete(PeerDelete(id(50), peer, listOf(id(1), id(2), id(3)), receivedAtMs = 30))

        assertEquals(1, result.deleted, "this phone's own message stays")
        assertEquals(listOf(id(20)).asLists(), result.cancelled.asLists(), "no point sending a reaction to a deleted message")
        assertEquals(listOf("mine"), messages.messages(chat).first().map { it.body })
        assertTrue(id(50).toList() in messages.pendingAcks(peer).map { it.toList() }, "the DELETE is acked")

        assertFalse(messages.insertIncoming(NewIncomingFrom(peer, chat, 3)), "deleted before it arrived")
        assertFalse(messages.insertIncoming(NewIncomingFrom(peer, chat, 1)), "a resend of a deleted message")
        assertEquals(listOf("mine"), messages.messages(chat).first().map { it.body })
        assertTrue(id(3).toList() in messages.pendingAcks(peer).map { it.toList() }, "acked so the sender stops")
        assertTrue(messages.insertIncoming(NewIncomingFrom(stranger, strangerChat, 3)), "a delete names only its sender's messages")

        messages.applyPeerDelete(PeerDelete(id(51), stranger, listOf(id(2)), receivedAtMs = 31))
        assertEquals(listOf("mine"), messages.messages(chat).first().map { it.body })
    }

    @Test
    fun aPeersDeleteRemembersNoOwnMessageAndAtMostTheCapOfUnknownIds() = runTest {
        val (chats, messages) = daos()
        val chat = chats.ensurePrivateChat(peer, 1)
        messages.insertOutgoing(NewOutgoing(id(2), chat, peer, "mine", 10, 999, MessageStatus.SENDING))
        val unknown = (0 until MAX_TOMBSTONES_PER_SENDER.toInt() + 5).map { n -> ByteArray(16) { i -> if (i < 4) (n shr (8 * i)).toByte() else 7 } }

        unknown.chunked(MAX_DELETE_TARGETS).forEachIndexed { i, chunk ->
            messages.applyPeerDelete(PeerDelete(id(60 + i), peer, listOf(id(2)) + chunk, receivedAtMs = 30))
        }

        assertEquals(listOf("mine"), messages.messages(chat).first().map { it.body })
        assertEquals(MAX_TOMBSTONES_PER_SENDER, database.deletedMessageQueries.countTombstonesOf(peer).awaitAsOne(), "capped")
        assertEquals(0L, database.deletedMessageQueries.countTombstones(id(2), peer).awaitAsOne(), "no row for this phone's own message")
        assertFalse(messages.insertIncoming(NewIncoming(unknown.first(), chat, peer, 1, 40, 40, "early", 0)), "remembered")
        assertTrue(messages.insertIncoming(NewIncoming(unknown.last(), chat, peer, 2, 41, 41, "late", 0)), "past the cap: not remembered")
    }

    @Test
    fun deleteOnThisPhoneCancelsOwnSendsAndRemembersPeersMessagesUntilPurged() = runTest {
        val (chats, messages) = daos()
        val chat = chats.ensurePrivateChat(peer, 1)
        messages.insertIncoming(NewIncomingFrom(peer, chat, 1))
        messages.insertOutgoing(NewOutgoing(id(2), chat, peer, "mine", 10, 999, MessageStatus.QUEUED))

        val result = messages.deleteOnThisPhone(listOf(id(1), id(2)), nowMs = 100)

        assertIs<DeleteResult.Committed>(result)
        assertEquals(2, result.deleted)
        assertEquals(null, result.recipient)
        assertEquals(emptyList(), result.events)
        assertEquals(listOf(id(2)).asLists(), result.cancelled.asLists())
        assertEquals(emptyList(), messages.openOutbox())
        assertFalse(messages.insertIncoming(NewIncomingFrom(peer, chat, 1)), "the peer resent it")

        messages.purgeDeleted(beforeMs = 101)
        assertTrue(messages.insertIncoming(NewIncomingFrom(peer, chat, 1)), "forgotten after the purge")
    }

    @Test
    fun readingAChatOwesTheNewestPeerMessageUntilAPacketCarryingItIsAcked() = runTest {
        val (chats, messages) = daos()
        val chat = chats.ensurePrivateChat(peer, 1)
        assertEquals(null, messages.markChatRead(chat), "nothing from the peer yet")
        messages.insertOutgoing(NewOutgoing(id(1), chat, peer, "mine", 5, 999, MessageStatus.SENDING))
        assertEquals(null, messages.markChatRead(chat), "own messages are no mark")
        messages.insertIncoming(NewIncoming(id(2), chat, peer, 1, 10, 10, "a", 0))
        messages.insertIncoming(NewIncoming(id(3), chat, peer, 2, 11, 11, "b", 0))

        assertContentEquals(peer, messages.markChatRead(chat))
        assertContentEquals(id(3), messages.owedReadMark(peer))
        assertEquals(null, messages.markChatRead(chat), "the same mark again changes nothing")

        messages.insertIncoming(NewIncoming(id(4), chat, peer, 3, 12, 12, "c", 0))
        messages.readMarkSent(peer, id(3))
        assertEquals(null, messages.owedReadMark(peer))
        assertContentEquals(peer, messages.markChatRead(chat))
        messages.readMarkSent(peer, id(3))
        assertContentEquals(id(4), messages.owedReadMark(peer), "a newer mark set meanwhile stays owed")
        messages.readMarkSent(peer, id(4))
        assertEquals(null, messages.owedReadMark(peer))
    }

    @Test
    fun turningReadReceiptsOffDropsEveryOwedMark() = runTest {
        val (chats, messages) = daos()
        val chat = chats.ensurePrivateChat(peer, 1)
        messages.insertIncoming(NewIncoming(id(2), chat, peer, 1, 10, 10, "a", 0))
        assertContentEquals(peer, messages.markChatRead(chat))

        messages.dropOwedReadMarks("read_receipts", "off")

        assertEquals(null, messages.owedReadMark(peer), "a mark set while on does not go out later")
        assertEquals(null, messages.markChatRead(chat), "the mark itself stays: reading the same chat again owes nothing")
    }

    @Test
    fun aPeersReadMarkReadsTheMarkedMessageAndTheDeliveredOnesBeforeIt() = runTest {
        val (chats, messages) = daos()
        val chat = chats.ensurePrivateChat(peer, 1)
        val stranger = ByteArray(8) { 9 }
        listOf(1, 2, 3, 4).forEach {
            messages.insertOutgoing(NewOutgoing(id(it), chat, peer, "m$it", 10L + it, 999, MessageStatus.SENDING))
        }
        messages.markDelivered(id(1), 20)
        messages.markSent(id(2)) // not confirmed: it may not have arrived

        assertEquals(0, messages.applyPeerRead(stranger, id(3), 30), "only the chat's own peer reads it")
        assertEquals(0, messages.applyPeerRead(peer, id(9), 30), "unknown mark")
        assertEquals(2, messages.applyPeerRead(peer, id(3), 30))
        assertEquals(listOf("READ", "SENT", "READ", "SENDING"), messages.messages(chat).first().map { it.status })

        // The ack of the marked message comes after the mark: it stays READ, the delivery time is kept.
        messages.markDelivered(id(3), 31)
        messages.markPending(id(3), MessageStatus.QUEUED)
        val third = messages.messages(chat).first()[2]
        assertEquals("READ" to 31L, third.status to third.delivered_at)
        assertEquals(
            listOf(id(2), id(4)).map { it.toList() },
            messages.openOutbox().map { it.message_id.toList() },
            "a read mark closes no entry by itself",
        )
    }

    @Test
    fun theUserWroteFlagComesWithTheFirstOwnMessageAndOutlivesItsDeletion() = runTest {
        val (chats, messages) = daos()
        val chat = chats.ensurePrivateChat(peer, 1)
        val other = ByteArray(8) { 8 }
        val otherChat = chats.ensurePrivateChat(other, 1)
        messages.insertIncoming(NewIncoming(id(9), otherChat, other, 1, 5, 5, "hi", 0))
        assertEquals(emptyList(), chats.peersUserWroteTo(), "a chat or a peer's message is not enough")

        messages.insertOutgoing(NewOutgoing(id(1), chat, peer, "a", 10, 999, MessageStatus.QUEUED))
        assertEquals(listOf(peer.toList()), chats.peersUserWroteTo().map { it.toList() })

        messages.deleteOnThisPhone(listOf(id(1)), nowMs = 20)
        assertEquals(emptyList(), messages.messages(chat).first())
        assertEquals(listOf(peer.toList()), chats.peersUserWroteTo().map { it.toList() })
    }

    @Test
    fun aLiveMessageWithTheIdOfAPrivateOneIsNotStored() = runTest {
        val (chats, messages) = daos()
        val chat = chats.ensurePrivateChat(peer, 1)
        messages.insertOutgoing(NewOutgoing(id(1), chat, peer, "private", 10, 999, MessageStatus.SENT))
        val live = DefaultLiveDao(database, AppDispatchers(io = StandardTestDispatcher(testScheduler)))

        assertFalse(live.insert(NewLiveEntry(id(1), ByteArray(16) { 7 }, "Alex", LiveKind.TEXT, "live", null, 11, 11), 11))

        assertEquals(listOf("private"), database.messageQueries.allMessages().executeAsList().map { it.body })
    }

    // Live message ids are public: a private peer can name one of mine (review 2026-12-11 M3 1.4, finding 9).

    /** My Live row (id 1) and a peer's (id 2), next to a private chat with one own message (id 5). */
    private suspend fun TestScope.withLiveRows(check: suspend (Long, DefaultChatDao, DefaultMessageDao) -> Unit) {
        val (chats, messages) = daos()
        val chat = chats.ensurePrivateChat(peer, 1)
        val live = DefaultLiveDao(database, AppDispatchers(io = StandardTestDispatcher(testScheduler)))
        live.insert(NewLiveEntry(id(1), null, null, LiveKind.TEXT, "my live", null, 10, null), 10)
        live.insert(NewLiveEntry(id(2), ByteArray(16) { 7 }, "Alex", LiveKind.TEXT, "their live", null, 11, 11), 11)
        messages.insertOutgoing(NewOutgoing(id(5), chat, peer, "private", 12, 999, MessageStatus.SENT))
        suspend fun rows() = database.messageQueries.allMessages().executeAsList().filter { it.chat_id != chat }.map { it.body to it.status } to
            live.entries().first().map { listOf(it.message_id.toList(), it.sender?.toList(), it.sender_name, it.kind, it.body, it.sort_key) }
        val before = rows()
        assertEquals(2, before.first.size)

        check(chat, chats, messages)

        assertEquals(before, rows(), "the Live rows are unchanged")
    }

    @Test
    fun anAckOrAStatusForALiveIdChangesNothing() = runTest {
        withLiveRows { _, _, messages ->
            messages.markDelivered(id(1), atMs = 50)
            messages.markSent(id(1))
            messages.markPending(id(1), MessageStatus.QUEUED)
            messages.markInFlight(id(1), packetId = 3)
            assertEquals(null, messages.outgoingForSend(id(1)))
        }
    }

    @Test
    fun aDeleteNamingALiveIdRemovesAndRemembersNothing() = runTest {
        withLiveRows { _, _, messages ->
            assertEquals(0, messages.applyPeerDelete(PeerDelete(id(20), peer, listOf(id(1), id(2)), 50)).deleted)
            assertEquals(0, database.deletedMessageQueries.countTombstonesOf(peer).executeAsOne())
            assertEquals(0, assertIs<DeleteResult.Committed>(messages.deleteOnThisPhone(listOf(id(1), id(2)), 50)).deleted)
            val everyone = messages.deleteForEveryone(OwnDelete(listOf(id(1)), 50, 999) { id(21) }) { _, _ -> byteArrayOf(1) }
            assertEquals(0, assertIs<DeleteResult.Committed>(everyone).deleted)
            database.messageQueries.deleteMessage(id(1))
        }
    }

    @Test
    fun aReactionToALiveIdIsIgnoredNotHeld() = runTest {
        withLiveRows { _, _, messages ->
            assertEquals(PeerReactionsResult.Ignored, messages.applyPeerReactions(PeerReactions(id(20), id(1), peer, 1, listOf("ok"), 50)))
            val own = messages.setOwnReactions(OwnReactions(id(21), id(2), listOf("ok"), 50, 999)) { byteArrayOf(1) }
            assertEquals(OwnReactionsResult.NoSuchMessage, own)
            assertEquals(emptyList(), database.reactionQueries.reactionsOf(id(1), peer).executeAsList())
        }
    }

    @Test
    fun aReadMarkNamingALiveIdReadsNothing() = runTest {
        withLiveRows { chat, _, messages ->
            messages.markDelivered(id(5), atMs = 20)
            assertEquals(0, messages.applyPeerRead(peer, id(1), atMs = 50))
            assertEquals("DELIVERED", messages.messages(chat).first().single().status)
        }
    }

    @Test
    fun aPrivateReplyCannotQuoteALiveRowNorReplaceIt() = runTest {
        withLiveRows { chat, _, messages ->
            messages.insertIncoming(NewIncoming(id(6), chat, peer, 1, 60, 60, "see this", 0, replyTo = id(1)))
            assertFalse(messages.insertIncoming(NewIncoming(id(1), chat, peer, 2, 70, 70, "same id", 0)), "acked, not stored")
            val reply = messages.messages(chat).first().last()
            assertEquals("see this", reply.body)
            assertEquals(null, reply.reply_body)
            assertFalse(reply.reply_mine == true)
        }
    }

    @Test
    fun theLiveChatRowIsNotAPrivateChat() = runTest {
        withLiveRows { chat, chats, _ ->
            assertEquals(listOf(chat), chats.chatSummaries().first().map { it.chat_id })
            assertEquals(null, chats.chat(chat + 1).first(), "the LIVE row's id opens no chat")
        }
    }

    @Test
    fun receivedAtIsOnlyForTheSendersIncomingMessage() = runTest {
        val (chats, messages) = daos()
        val chat = chats.ensurePrivateChat(peer, 1)
        messages.insertIncoming(NewIncoming(id(1), chat, peer, 1, sentAtMs = 100, receivedAtMs = 600, body = "in", hops = 0))
        messages.insertOutgoing(NewOutgoing(id(2), chat, peer, "own", 10, 999, MessageStatus.QUEUED))

        assertEquals(600L, messages.receivedAt(peer, id(1)))
        assertEquals(null, messages.receivedAt(peer, id(9)), "no such row")
        assertEquals(null, messages.receivedAt(peer, id(2)), "own message: sender is NULL")
        assertEquals(null, messages.receivedAt(ByteArray(8) { 8 }, id(1)), "another sender")
    }

    @Test
    fun messageDetailsReadTheStoredTimesAndHopsOfOnePrivateMessage() = runTest {
        val (chats, messages) = daos()
        val chat = chats.ensurePrivateChat(peer, 1)
        messages.insertOutgoing(NewOutgoing(id(1), chat, peer, "mine", 10, 999, MessageStatus.SENDING))
        messages.markDelivered(id(1), atMs = 20)
        messages.applyPeerRead(peer, id(1), atMs = 30)
        messages.insertIncoming(NewIncoming(id(2), chat, peer, 1, sentAtMs = 40, receivedAtMs = 45, body = "theirs", hops = 2))

        val own = messages.details(chat, id(1))
        assertEquals(listOf<Long?>(10, null, 20, 30, null), listOf(own?.sent_at, own?.received_at, own?.delivered_at, own?.read_at, own?.hops))
        val incoming = messages.details(chat, id(2))
        assertEquals(listOf<Long?>(40, 45, null, null, 2), listOf(incoming?.sent_at, incoming?.received_at, incoming?.delivered_at, incoming?.read_at, incoming?.hops))
        assertEquals(null, messages.details(chat + 1, id(1)), "another chat")
        assertEquals(null, messages.details(chat, id(9)), "no such message")
    }

    @Test
    fun messageDetailsDoNotReadALiveRow() = runTest {
        withLiveRows { _, _, messages ->
            val liveChat = database.messageQueries.allMessages().executeAsList().first { it.body == "their live" }.chat_id
            assertEquals(null, messages.details(liveChat, id(2)))
        }
    }
}
