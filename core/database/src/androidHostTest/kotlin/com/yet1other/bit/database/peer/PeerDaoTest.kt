package com.yet1other.bit.database.peer

import app.cash.sqldelight.async.coroutines.awaitAsList
import app.cash.sqldelight.async.coroutines.awaitAsOne
import app.cash.sqldelight.async.coroutines.synchronous
import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import app.cash.turbine.test
import com.yet1other.bit.common.AppDispatchers
import com.yet1other.bit.common.bytes.toBytes
import com.yet1other.bit.database.AppDatabase
import com.yet1other.bit.database.PeersByIds
import com.yet1other.bit.database.chat.DefaultChatDao
import com.yet1other.bit.database.chat.DefaultChatDraftDao
import com.yet1other.bit.database.chat.ProvenPeer
import com.yet1other.bit.database.chat.StoredDraft
import com.yet1other.bit.database.foreignKeysOn
import com.yet1other.bit.database.live.DefaultLiveDao
import com.yet1other.bit.database.message.DefaultMessageDao
import com.yet1other.bit.database.message.model.MediaState
import com.yet1other.bit.database.message.model.MessageStatus
import com.yet1other.bit.database.message.model.NewIncoming
import com.yet1other.bit.database.message.model.NewMedia
import com.yet1other.bit.database.message.model.NewOutgoing
import com.yet1other.bit.database.message.model.NewPart
import com.yet1other.bit.database.message.model.PeerPart
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest

class PeerDaoTest {

    private val driver =
        JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY, foreignKeysOn()).also {
            AppDatabase.Schema.synchronous().create(it)
        }
    private val database = AppDatabase(driver)
    private val alex = 1L.toBytes()

    private fun TestScope.dispatchers() = AppDispatchers(io = StandardTestDispatcher(testScheduler))

    private fun TestScope.dao() = DefaultPeerDao(database, dispatchers())

    private fun TestScope.chats() = DefaultChatDao(database, dispatchers())

    private fun announced(nickname: String, seed: Int?, sequence: Long, peer: ByteArray = alex) =
        AnnouncedPeer(peer.copyOf(32), nickname, seed, sequence)

    private suspend fun DefaultPeerDao.shown() = peer(alex).first()?.let { it.nickname to it.avatar_seed }

    @Test
    fun onlyANewerSequenceChangesTheRow() = runTest {
        val dao = dao()
        chats().ensurePrivateChat(alex, nowMs = 1)
        assertEquals(null to null, dao.shown())

        assertEquals(
            AnnounceWrite.Written,
            dao.setAnnounced(announced("Alex", 0x000C03, sequence = 5)),
            "the first announce",
        )
        assertEquals(
            AnnounceWrite.OldSequence,
            dao.setAnnounced(announced("Old", 0x000C04, sequence = 4)),
            "an older one",
        )
        assertEquals(
            AnnounceWrite.OldSequence,
            dao.setAnnounced(announced("Same", 0x000C05, sequence = 5)),
            "an equal one",
        )
        assertEquals("Alex" to 0x000C03L, dao.shown())

        // The whole range of the wire: 4 bytes unsigned.
        assertEquals(
            AnnounceWrite.Written,
            dao.setAnnounced(announced("Sasha", 0xFFFFFF, sequence = 0xFFFF_FFFF)),
            "a newer one",
        )
        assertEquals(
            AnnounceWrite.OldSequence,
            dao.setAnnounced(announced("Alex", 0x000C03, sequence = 6)),
            "older than the last one",
        )
        assertEquals("Sasha" to 0xFFFFFFL, dao.shown())
    }

    /** ADR-055 §4: an announce is the whole state of its sender. */
    @Test
    fun aNewerAnnounceWithoutASeedClearsTheStoredOne() = runTest {
        val dao = dao()
        chats().ensurePrivateChat(alex, nowMs = 1)
        dao.setAnnounced(announced("Alex", 0x100501, sequence = 5))

        assertEquals(AnnounceWrite.Written, dao.setAnnounced(announced("Alex", seed = null, sequence = 6)))

        assertEquals("Alex" to null, dao.shown())
    }

    /** ADR-055 §7.2: `last_seen` always with the highest sequence, else an old name could come back after a restart. */
    @Test
    fun beingSeenStoresTheSequenceToo() = runTest {
        val dao = dao()
        chats().ensurePrivateChat(alex, nowMs = 100)
        dao.setAnnounced(announced("Alex", 1, sequence = 10))

        assertEquals(AnnounceWrite.Written, dao.setSeen(announced("Alex", 1, sequence = 30), seenAtMs = 200))
        assertEquals(AnnounceWrite.OldSequence, dao.setAnnounced(announced("Sasha", 2, sequence = 20)))
        assertEquals(AnnounceWrite.OldSequence, dao.setSeen(announced("Sasha", 2, sequence = 20), seenAtMs = 300))
        assertEquals("Alex" to 1L, dao.shown())
        assertEquals(200L, dao.peer(alex).first()?.last_seen, "an old announce is no sign of life")

        assertEquals(
            AnnounceWrite.Written,
            dao.setSeen(announced("Alex", 1, sequence = 30), seenAtMs = 400),
            "an equal one is",
        )
        dao.setSeen(announced("Alex", 1, sequence = 31), seenAtMs = 50)
        assertEquals(400L, dao.peer(alex).first()?.last_seen, "never back, whatever the clock says")
        assertEquals(AnnounceWrite.NoRow, dao.setSeen(announced("Stranger", 1, 1, peer = 2L.toBytes()), seenAtMs = 1))
        assertNull(dao.peer(2L.toBytes()).first())
    }

    /** A peer id is only 8 bytes of the fingerprint. */
    @Test
    fun anotherKeyWithTheSamePeerIdChangesNothing() = runTest {
        val dao = dao()
        val whole =
            alex.copyOf(32).also {
                it[8] = 1
                it[20] = 2
            }
        chats().recordPeer(ProvenPeer(alex, whole, ByteArray(32), ByteArray(32)), nowMs = 100)

        assertEquals(AnnounceWrite.OtherKey, dao.setAnnounced(announced("Mallory", 1, sequence = 9)))
        assertEquals(AnnounceWrite.OtherKey, dao.setSeen(announced("Mallory", 1, sequence = 9), seenAtMs = 900))
        assertEquals(null to null, dao.shown())
        assertEquals(100L, dao.peer(alex).first()?.last_seen)

        assertEquals(AnnounceWrite.Written, dao.setAnnounced(AnnouncedPeer(whole, "Alex", 1, sequence = 1)))
    }

    /** Review of W2, finding 2: a row made by "Message privately" knows no key before somebody announces one. */
    @Test
    fun theFirstAnnounceGivesARowItsKeyAndAHandshakeHasTheLastWord() = runTest {
        val dao = dao()
        val chats = chats()
        val mallory = alex.copyOf(32).also { it[31] = 9 }
        val whole = alex.copyOf(32)
        chats.openPrivateChat(alex, nowMs = 1)
        assertEquals(AnnounceWrite.Written, dao.setAnnounced(AnnouncedPeer(mallory, "Mallory", 1, sequence = 9)))
        assertEquals(AnnounceWrite.OtherKey, dao.setSeen(AnnouncedPeer(whole, "Alex", 2, sequence = 10), seenAtMs = 2))
        assertEquals("Mallory" to 1L, dao.shown())

        chats.recordPeer(ProvenPeer(alex, whole, ByteArray(32), ByteArray(32)), nowMs = 3)
        assertEquals(null to null, dao.shown(), "what another key said is gone")
        assertEquals(AnnounceWrite.OtherKey, dao.setAnnounced(AnnouncedPeer(mallory, "Mallory", 1, sequence = 11)))
        assertEquals(
            AnnounceWrite.Written,
            dao.setAnnounced(AnnouncedPeer(whole, "Alex", 2, sequence = 1)),
            "its sequence too",
        )

        chats.recordPeer(ProvenPeer(alex, whole, ByteArray(32), ByteArray(32)), nowMs = 4)
        assertEquals("Alex" to 2L, dao.shown(), "the next session changes nothing")
    }

    private fun keys(): String? =
        driver
            .executeQuery(
                null,
                "SELECT hex(fingerprint) || hex(noise_key) || hex(signing_key) FROM peer",
                { cursor ->
                    QueryResult.Value(if (cursor.next().value) cursor.getString(0) else null)
                },
                0,
            )
            .value

    /**
     * The keys of a row are proven once. A second key with the same first 8 bytes never takes it, whatever it proves.
     */
    @Test
    fun aHandshakeOfAnotherKeyNeverTakesAProvenRow() = runTest {
        val dao = dao()
        val whole = alex.copyOf(32)
        val mallory = alex.copyOf(32).also { it[31] = 9 }
        chats().recordPeer(ProvenPeer(alex, whole, ByteArray(32) { 1 }, ByteArray(32) { 2 }), nowMs = 1)
        dao.setAnnounced(AnnouncedPeer(whole, "Alex", 1, sequence = 5))
        val before = keys()

        chats().recordPeer(ProvenPeer(alex, mallory, ByteArray(32) { 3 }, ByteArray(32) { 4 }), nowMs = 2)

        assertEquals(before, keys())
        assertEquals("Alex" to 1L, dao.shown())
        assertEquals(AnnounceWrite.OtherKey, dao.setAnnounced(AnnouncedPeer(mallory, "Mallory", 2, sequence = 9)))
    }

    @Test
    fun aHandshakeKeepsWhatTheSameKeyAnnounced() = runTest {
        val dao = dao()
        chats().openPrivateChat(alex, nowMs = 1)
        dao.setAnnounced(announced("Alex", 2, sequence = 5))
        chats().recordPeer(ProvenPeer(alex, alex.copyOf(32), ByteArray(32) { 1 }, ByteArray(32) { 2 }), nowMs = 3)

        assertEquals("Alex" to 2L, dao.shown())
        assertEquals(AnnounceWrite.OldSequence, dao.setAnnounced(announced("Old", 1, sequence = 4)))
        assertEquals("01".repeat(32) + "02".repeat(32), keys()?.drop(64), "the proven keys are stored")
    }

    @Test
    fun anAnnounceMakesNoRowAndTouchesNoOther() = runTest {
        val dao = dao()
        chats().ensurePrivateChat(alex, nowMs = 1)

        assertEquals(AnnounceWrite.NoRow, dao.setAnnounced(announced("Stranger", 0, sequence = 1, peer = 2L.toBytes())))

        assertNull(dao.peer(2L.toBytes()).first())
        assertEquals(null to null, dao.shown())
    }

    // The sweep (ADR-055 §7.6). A session made each of these rows; the peer was last seen at 100.

    private suspend fun TestScope.met(n: Long): Long {
        val id = n.toBytes()
        return checkNotNull(
            chats().recordPeer(ProvenPeer(id, id.copyOf(32), ByteArray(32), ByteArray(32)), nowMs = 100),
        )
    }

    private suspend fun TestScope.swept(
        seenBefore: Long = 101,
        stays: (PeersByIds) -> Boolean = { false },
    ): List<Long> {
        val dao = dao()
        val before = dao.ids().first().map { it.toLong() }.toSet()
        val count = dao.deleteUntouched(seenBefore, stays)
        val gone = before - dao.ids().first().map { it.toLong() }.toSet()
        assertEquals(gone.size, count)
        assertEquals(emptyList(), violations(), "foreign keys")
        return gone.sorted()
    }

    private fun violations(): List<String?> =
        driver
            .executeQuery(
                null,
                "PRAGMA foreign_key_check",
                { cursor ->
                    QueryResult.Value(buildList { while (cursor.next().value) add(cursor.getString(0)) })
                },
                0,
            )
            .value

    private fun ByteArray.toLong() = fold(0L) { all, byte -> (all shl 8) or (byte.toLong() and 0xFF) }

    @Test
    fun aStrangerGoesWithItsChatOnceItWasNotSeenForLongEnough() = runTest {
        met(1)
        chats().ensurePrivateChat(2L.toBytes(), nowMs = 101)
        assertEquals(emptyList(), swept(seenBefore = 100))
        DefaultLiveDao(database, dispatchers()).ensureChat(1) // untouched for ever, and no peer's
        assertEquals(listOf(1L), swept(seenBefore = 101))
        assertEquals(1, database.chatQueries.liveChatId().awaitAsList().size)
        assertEquals(1, chats().chatSummaries().first().size)
    }

    /** A way to store a message that forgets the flag must not lose it: the chat's delete cascades. */
    @Test
    fun aChatWithAMessageStaysWhateverItsFlagSays() = runTest {
        val chat = met(1)
        met(2)
        DefaultMessageDao(database, dispatchers()).insertIncoming(
            NewIncoming(ByteArray(16) { 1 }, chat, 1L.toBytes(), 1, 0, 0, "hi", 0),
        ) {
            0
        }
        driver.execute(null, "UPDATE chat SET touched = 0", 0)

        assertEquals(listOf(2L), swept())
        assertEquals(1, database.messageQueries.countById(ByteArray(16) { 1 }).awaitAsOne())
    }

    @Test
    fun whateverTheUserTouchedStays() = runTest {
        val chats = chats()
        val messages = DefaultMessageDao(database, dispatchers())
        val made = (1L..11L).associateWith { if (it == 2L) 0L else met(it) }
        chats.openPrivateChat(1L.toBytes(), nowMs = 100) // after the session made the row
        chats.openPrivateChat(2L.toBytes(), nowMs = 100) // before the session
        met(2)
        chats.markOpened(made.getValue(3))
        fun mine(n: Int, chat: Long) =
            NewOutgoing(ByteArray(16) { n.toByte() }, chat, n.toLong().toBytes(), "hi", 10, 999, MessageStatus.QUEUED)
        messages.insertOutgoing(mine(4, made.getValue(4)))
        messages.deleteOnThisPhone(listOf(ByteArray(16) { 4 }), 11)
        messages.insertIncoming(NewIncoming(ByteArray(16) { 5 }, made.getValue(5), 5L.toBytes(), 1, 0, 0, "hi", 0)) {
            0
        }
        messages.deleteOnThisPhone(listOf(ByteArray(16) { 5 }), 11)
        for (on in listOf(true, false)) { // undone is still touched
            chats.setPinned(listOf(made.getValue(6)), on)
            chats.setArchived(listOf(made.getValue(7)), on)
            chats.setMuted(listOf(made.getValue(8)), on)
        }
        chats.setMuted(listOf(made.getValue(9)), false)

        assertEquals(listOf(10L, 11L), swept())
    }

    /** As pinned, archived and muted: once written it counts, also when it is removed later. */
    @Test
    fun aChatWithADraftStays() = runTest {
        val drafts = DefaultChatDraftDao(database, dispatchers())
        val made = (1L..4L).associateWith { met(it) }
        drafts.setDraft(made.getValue(1), StoredDraft("unsent", null, 1))
        drafts.setDraft(made.getValue(2), StoredDraft("unsent", null, 1))
        drafts.setDraft(made.getValue(2), null)
        drafts.setDraft(made.getValue(3), StoredDraft(" ", null, 1))

        assertEquals(listOf(3L, 4L), swept())
        assertEquals("unsent", drafts.draft(made.getValue(1))?.body)
    }

    /** A voice note is a message, whatever became of its parts; and no part is left without its note. */
    @Test
    fun aChatWithAVoiceNoteStaysWhateverItsState() = runTest {
        val messages = DefaultMessageDao(database, dispatchers())
        val made = (1L..6L).associateWith { met(it) }
        fun id(n: Long) = ByteArray(16) { n.toByte() }
        fun note(sha: ByteArray) =
            NewMedia(
                "audio/opus",
                size = 2,
                parts = 2,
                sha256 = sha,
                codec = 2,
                durationMs = 10,
                waveform = byteArrayOf(1),
            )
        val right = ByteArray(32)
        suspend fun theirs(n: Long, parts: Int, sha: ByteArray = right) {
            messages.insertIncomingMedia(NewIncoming(id(n), made.getValue(n), n.toBytes(), 1, 5, 5, "", 0), note(sha)) {
                5
            }
            for (i in 0 until parts) messages.applyPeerPart(
                PeerPart(id(0x10 * n + i), id(n), n.toBytes(), i, byteArrayOf(1), 6),
                { right },
                { _, _, _ -> true },
                staleUpToMs = 0,
            )
        }
        messages.insertOutgoingMedia(
            NewOutgoing(id(1), made.getValue(1), 1L.toBytes(), "", 5, 999, MessageStatus.QUEUED),
            note(right),
            List(2) { NewPart(it, id(0x10L + it), byteArrayOf(1)) },
            encodeMessage = { byteArrayOf(1) },
            encodePart = { byteArrayOf(2) },
        )
        theirs(2, parts = 2)
        theirs(3, parts = 1)
        theirs(4, parts = 2, sha = ByteArray(32) { 9 })
        theirs(5, parts = 1)
        messages.deleteOnThisPhone(listOf(id(5)), 11)
        assertEquals(
            listOf(MediaState.COMPLETE, MediaState.COMPLETE, MediaState.RECEIVING, MediaState.BROKEN, null),
            (1L..5L).map { messages.media(id(it))?.state },
        )

        assertEquals(listOf(6L), swept())

        assertEquals(listOf(true, true, true, true), (1L..4L).map { messages.media(id(it)) != null })
        assertEquals(5L, rowCount("media_part"))
        assertEquals(0L, rowCount("media_part WHERE message_id NOT IN (SELECT message_id FROM media_message)"))
        assertEquals(0L, rowCount("media_message WHERE message_id NOT IN (SELECT message_id FROM private_message)"))
    }

    private fun rowCount(from: String): Long? =
        driver
            .executeQuery(
                null,
                "SELECT count(*) FROM $from",
                { cursor ->
                    cursor.next()
                    QueryResult.Value(cursor.getLong(0))
                },
                0,
            )
            .value

    /** M5 fills `verified`, `favorite` and `blocked` in the mapper; the rule over them must be the only way out. */
    @Test
    fun nobodyGoesWithoutTheRule() = runTest {
        (1L..3L).forEach { met(it) }
        val asked = mutableListOf<Long>()
        assertEquals(
            listOf(1L, 3L),
            swept { row ->
                asked += row.peer_id.toLong()
                row.peer_id.toLong() == 2L
            },
        )
        assertEquals(listOf(1L, 2L, 3L), asked.sorted())
        assertEquals(emptyList(), swept { true })
    }

    @Test
    fun aSweepOfMoreThanTheBindLimit() = runTest {
        val connection =
            JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY, foreignKeysOn().apply { put("limit_variable_number", "999") })
        AppDatabase.Schema.synchronous().create(connection)
        val limited = AppDatabase(connection)
        limited.transaction {
            for (id in (1L..2_500L).map { it.toBytes() }) {
                limited.chatQueries.insertPeer(id, 1)
                limited.chatQueries.insertPrivateChat(id, 1)
            }
        }
        assertEquals(2_500, DefaultPeerDao(limited, dispatchers()).deleteUntouched(2) { false })
    }

    /** The message after a session needs its chat, whichever came first. */
    @Test
    fun aSessionAtTheMomentOfTheSweepWins() = runTest {
        val messages = DefaultMessageDao(database, dispatchers())
        val whole = alex.copyOf(32)
        for (sweepFirst in listOf(true, false)) {
            met(1)
            var chat = 0L
            val sweep: suspend () -> Unit = { dao().deleteUntouched(seenBeforeMs = 500) { false } }
            val session: suspend () -> Unit = {
                chat =
                    checkNotNull(
                        chats().recordPeer(ProvenPeer(alex, whole, ByteArray(32), ByteArray(32)), nowMs = 1_000),
                    )
            }
            (if (sweepFirst) listOf(sweep, session) else listOf(session, sweep)).map { launch { it() } }.joinAll()

            assertEquals(1_000L, dao().peer(alex).first()?.last_seen, "$sweepFirst")
            val id = ByteArray(16) { if (sweepFirst) 1 else 2 }
            assertEquals(true, messages.insertIncoming(NewIncoming(id, chat, alex, 1, 5, 5, "hi", 0)) { 5 })
            database.peerQueries.deleteChatOfPeer(alex)
            database.peerQueries.deletePeer(alex)
        }
    }

    /** Every list is read again after a write, and a screen may call this each time it is shown. */
    @Test
    fun openingWritesOnce() = runTest {
        val chat = met(1)
        chats().chatSummaries().test {
            awaitItem()
            chats().markOpened(chat)
            awaitItem()
            chats().markOpened(chat)
            chats().markOpened(999)
            testScheduler.advanceUntilIdle()
            expectNoEvents()
        }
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
        val connection =
            JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY, foreignKeysOn().apply { put("limit_variable_number", "999") })
        AppDatabase.Schema.synchronous().create(connection)
        val limited = AppDatabase(connection)
        val ids = (1L..2_500L).map { it.toBytes() }
        limited.transaction { ids.forEach { limited.chatQueries.insertPeer(it, 1) } }

        val rows = DefaultPeerDao(limited, dispatchers()).peers(ids).first()

        assertEquals(2_500, rows.map { it.peer_id.toList() }.toSet().size)
        assertEquals(emptyList(), DefaultPeerDao(limited, dispatchers()).peers(emptyList()).first())
    }
}
