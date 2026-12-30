package com.yet1other.bit.database.live

import app.cash.sqldelight.async.coroutines.synchronous
import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.yet1other.bit.common.AppDispatchers
import com.yet1other.bit.database.AppDatabase
import com.yet1other.bit.database.chat.DefaultChatDao
import com.yet1other.bit.database.chat.ProvenPeer
import com.yet1other.bit.database.foreignKeysOn
import com.yet1other.bit.database.peer.AnnouncedPeer
import com.yet1other.bit.database.peer.DefaultPeerDao
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest

class LiveDaoTest {

    private val driver =
        JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY, foreignKeysOn()).also {
            AppDatabase.Schema.synchronous().create(it)
        }
    private val database = AppDatabase(driver)
    private val alex = ByteArray(16) { 0xB7.toByte() }

    private fun TestScope.dao(): DefaultLiveDao =
        DefaultLiveDao(database, AppDispatchers(io = StandardTestDispatcher(testScheduler)))

    private fun id(n: Int) = ByteArray(16) { n.toByte() }

    private fun text(n: Int, at: Long, sender: ByteArray? = alex, replyTo: ByteArray? = null) =
        NewLiveEntry(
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
    fun theLiveChatIsMadeOnceAndIsNoOtherChat() = runTest {
        val live = dao()
        val private =
            DefaultChatDao(database, AppDispatchers(io = StandardTestDispatcher(testScheduler)))
                .ensurePrivateChat(ByteArray(8) { 1 }, nowMs = 1)
        assertFalse(live.isLiveChat(private), "before there is a Live chat")

        val chat = live.ensureChat(nowMs = 5)
        live.insert(text(1, at = 10), seenAtMs = 0)

        assertEquals(chat, live.ensureChat(nowMs = 6))
        assertTrue(live.isLiveChat(chat))
        assertFalse(live.isLiveChat(private))
        assertFalse(live.isLiveChat(chat + 1))
    }

    /** ADR-055 §7: a peer this phone has a row for, else what the row of the message says. */
    @Test
    fun theAuthorsPeerRowComesWithTheMessageUnlessItIsAnotherKey() = runTest {
        val live = dao()
        val dispatchers = AppDispatchers(io = StandardTestDispatcher(testScheduler))
        val chats = DefaultChatDao(database, dispatchers)
        val peer = alex.copyOf(8)
        live.insert(text(1, at = 10), seenAtMs = 0)
        val stranger = live.entries().first().single()
        assertEquals(
            listOf(null, null, null),
            listOf(stranger.peer_nickname, stranger.peer_last_seen, stranger.peer_user_wrote),
        )

        chats.ensurePrivateChat(peer, nowMs = 7)
        DefaultPeerDao(database, dispatchers)
            .setAnnounced(AnnouncedPeer(alex.copyOf(32), "Sasha", 0x000C03, sequence = 1))
        val known = live.entries().first().single()
        assertEquals(
            listOf<Any?>("Sasha", 0x000C03L, 7L, 0L),
            listOf(known.peer_nickname, known.peer_avatar_seed, known.peer_last_seen, known.peer_user_wrote),
        )
        assertEquals("Alex", known.sender_name, "the row itself stays")

        // Nobody shook hands yet: the key of the announce is enough to tell another sender apart.
        val other = ByteArray(16) { if (it < 8) alex[it] else 1 }
        live.insert(
            NewLiveEntry(ByteArray(16) { 99 }, other, "Mallory", LiveKind.TEXT, "hi", null, 11, 11),
            seenAtMs = 0,
        )
        assertEquals(listOf("Sasha", null), live.entries().first().map { it.peer_nickname })
        live.deleteBefore(11)
        live.insert(text(2, at = 12), seenAtMs = 0)
        live.entries().first().let { rows -> assertEquals(listOf(null, "Sasha"), rows.map { it.peer_nickname }) }

        // The whole fingerprint, 32 B, of the handshake: the same first 8 bytes are not enough.
        chats.recordPeer(
            ProvenPeer(peer, ByteArray(32) { if (it < 8) alex[it] else 1 }, ByteArray(32), ByteArray(32)),
            nowMs = 8,
        )
        assertEquals(listOf<String?>(null, null), live.entries().first().map { it.peer_nickname })
    }

    @Test
    fun theFingerprintOfAHandshakeMatchesItsMessages() = runTest {
        val live = dao()
        val dispatchers = AppDispatchers(io = StandardTestDispatcher(testScheduler))
        val whole = ByteArray(32) { if (it < 16) alex[it] else 1 }
        DefaultChatDao(database, dispatchers)
            .recordPeer(ProvenPeer(alex.copyOf(8), whole, ByteArray(32), ByteArray(32)), nowMs = 8)
        DefaultPeerDao(database, dispatchers).setAnnounced(AnnouncedPeer(whole, "Sasha", null, sequence = 1))
        live.insert(text(1, at = 10), seenAtMs = 0)

        assertEquals("Sasha", live.entries().first().single().peer_nickname)
    }

    @Test
    fun theDetailsAreThoseOfAMessageOnly() = runTest {
        val live = dao()
        live.insert(
            NewLiveEntry(
                id(1),
                alex,
                "Alex",
                LiveKind.TEXT,
                "hi",
                null,
                atMs = 10,
                receivedAtMs = 10,
                avatarSeed = 0x100501,
                sentAtMs = 12,
            ),
            10,
        )
        live.insert(NewLiveEntry(id(2), alex, "Alex", LiveKind.SYSTEM, LiveKind.JOINED, null, 11, 11), 11)

        val details = live.details(id(1))!!
        assertContentEquals(alex, details.sender)
        assertEquals(listOf<Long?>(12, 10, null), listOf(details.sent_at, details.received_at, details.hops))
        assertEquals(10L to 0x100501L, live.entries().first().first().let { it.sort_key to it.avatar_seed })
        assertNull(live.details(id(2)), "a system line")
        assertNull(live.details(id(3)))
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

        live.clearHistory()
        assertEquals(emptyList(), live.entries().first())
    }

    @Test
    fun aSeenIdStaysSeenAfterTheHistoryIsClearedUntilItIsForgotten() = runTest {
        val live = dao()
        live.insert(text(1, at = 10), seenAtMs = 10)

        live.clearHistory()
        assertFalse(live.insert(text(1, at = 20), seenAtMs = 20), "a replay after the clear")
        assertEquals(emptyList(), live.entries().first())

        live.forgetSeenBefore(cutMs = 11)
        assertTrue(live.insert(text(1, at = 30), seenAtMs = 30))
    }

    /** Their writers come later (ADR-055, ADR-046). Until then a row says "unknown", never 0 hops or avatar 0. */
    @Test
    fun theAvatarAndTheHopsOfARowAreUnknown() = runTest {
        dao().insert(text(1, at = 10), seenAtMs = 0)

        val known =
            driver
                .executeQuery(
                    null,
                    "SELECT count(*) FROM live_message WHERE avatar_seed IS NOT NULL OR hops IS NOT NULL",
                    { cursor -> QueryResult.Value(cursor.next().value.let { cursor.getLong(0) }) },
                    0,
                )
                .value
        assertEquals(0, known)
    }
}
