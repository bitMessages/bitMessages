package com.yet1other.bit.database.block

import app.cash.sqldelight.async.coroutines.awaitAsList
import app.cash.sqldelight.async.coroutines.synchronous
import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.yet1other.bit.common.AppDispatchers
import com.yet1other.bit.database.AppDatabase
import com.yet1other.bit.database.chat.ProvenPeer
import com.yet1other.bit.database.di.DatabaseDaos
import com.yet1other.bit.database.file.model.FileEventSource
import com.yet1other.bit.database.file.model.FileRowState
import com.yet1other.bit.database.file.model.FileSays
import com.yet1other.bit.database.file.model.NewFile
import com.yet1other.bit.database.file.model.NewOffer
import com.yet1other.bit.database.file.model.PeerFileEvent
import com.yet1other.bit.database.file.model.StoredAt
import com.yet1other.bit.database.foreignKeysOn
import com.yet1other.bit.database.group.model.GroupListRow
import com.yet1other.bit.database.group.model.GroupMessageKind
import com.yet1other.bit.database.group.model.GroupPerson
import com.yet1other.bit.database.group.model.GroupState
import com.yet1other.bit.database.group.model.LinePerson
import com.yet1other.bit.database.group.model.NewGroupLine
import com.yet1other.bit.database.live.LiveKind
import com.yet1other.bit.database.live.NewLiveEntry
import com.yet1other.bit.database.message.model.DeleteResult
import com.yet1other.bit.database.message.model.MessageStatus
import com.yet1other.bit.database.message.model.NewIncoming
import com.yet1other.bit.database.message.model.NewMedia
import com.yet1other.bit.database.message.model.NewOutgoing
import com.yet1other.bit.database.message.model.NewOwnPhoto
import com.yet1other.bit.database.message.model.NewPart
import com.yet1other.bit.database.message.model.NewPhoto
import com.yet1other.bit.database.message.model.OwnDelete
import com.yet1other.bit.database.message.model.OwnEdit
import com.yet1other.bit.database.message.model.OwnEditResult
import com.yet1other.bit.database.message.model.OwnReactions
import com.yet1other.bit.database.message.model.PeerDelete
import com.yet1other.bit.database.message.model.PeerEdit
import com.yet1other.bit.database.message.model.PeerPart
import com.yet1other.bit.database.message.model.PeerReactions
import com.yet1other.bit.database.message.model.SentAgain
import com.yet1other.bit.database.peer.AnnouncedPeer
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest

/** What a block ends, and that no transaction stores or queues anything for a blocked peer (ADR-060). */
class BlockDaoTest {
    private val driver =
        JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY, foreignKeysOn()).also {
            AppDatabase.Schema.synchronous().create(it)
        }
    private val database = AppDatabase(driver)
    private val daos = DatabaseDaos.create(database, AppDispatchers(io = Dispatchers.Unconfined))
    private val messages = daos.messages
    private val files = daos.files
    private val blocks = daos.blocks
    private val sam = ByteArray(8) { 1 }
    private val alex = ByteArray(8) { 2 }
    private var chat = 0L
    private var other = 0L
    private var next = 200

    private fun id(n: Int) = ByteArray(16) { n.toByte() }

    private fun test(block: suspend () -> Unit) = runTest {
        chat = daos.chats.ensurePrivateChat(sam, 1)
        other = daos.chats.ensurePrivateChat(alex, 1)
        block()
    }

    private fun rows(sql: String): List<String?> =
        driver
            .executeQuery(
                null,
                sql,
                { cursor ->
                    val rows = mutableListOf<String?>()
                    while (cursor.next().value) rows += cursor.getString(0)
                    QueryResult.Value(rows.toList())
                },
                0,
            )
            .value

    /** Every row of the database. */
    private fun everything(): List<String?> =
        rows("SELECT name FROM sqlite_master WHERE type = 'table' AND name NOT LIKE 'sqlite_%'").flatMap { table ->
            val columns = rows("SELECT name FROM pragma_table_info('$table')")
            rows(
                "SELECT '$table' || ${columns.joinToString(" || ") { "'|' || quote(\"$it\")" }} FROM $table ORDER BY 1",
            )
        }

    private fun entry(n: Int): String? =
        rows("SELECT state FROM outbox WHERE message_id = X'${"%02X".format(n).repeat(16)}'").singleOrNull()

    private suspend fun status(n: Int) =
        database.messageQueries.allMessages().awaitAsList().single { it.message_id.contentEquals(id(n)) }.status

    private fun mine(n: Int, to: ByteArray = sam, chat: Long = this.chat) =
        NewOutgoing(id(n), chat, to, "text $n", 10L + n, 1_000, MessageStatus.QUEUED)

    private fun theirs(n: Int, from: ByteArray = sam, chat: Long = this.chat) =
        NewIncoming(id(n), chat, from, n.toLong(), 10L + n, 10L + n, "text $n", 0)

    private val media =
        NewMedia(
            "audio/opus",
            1,
            parts = 1,
            sha256 = ByteArray(32),
            codec = 2,
            durationMs = 20,
            waveform = byteArrayOf(1),
        )

    private fun file(event: Int, version: Long = 5) =
        NewFile(id(event), "a.pdf", 100, ByteArray(32), ByteArray(32), 10, version, 1_000)

    private fun source() = FileEventSource(20, 1_000, { id(next++) }) { _, _, _, _ -> ByteArray(1) }

    private suspend fun offerMine(n: Int, event: Int) =
        files.offer(mine(n), file(event), StoredAt("mine $n", ByteArray(32))) { ByteArray(1) }

    private suspend fun offerTheirs(n: Int, event: Int) = files.offered(theirs(n), file(event), source()) { 1 }

    private suspend fun peerSays(about: Int, says: FileSays, version: Long = 1) =
        files.apply(PeerFileEvent(id(next++), id(about), sam, 5, version, says), source())

    private suspend fun fileState(n: Int) = files.file(id(n))?.let { "${it.state} ${it.withdrawn} ${it.stored_name}" }

    private fun live(n: Int, from: ByteArray?, name: String = "Sam", kind: String = LiveKind.TEXT) =
        NewLiveEntry(
            id(n),
            from?.let { it + ByteArray(8) { 9 } },
            name,
            kind,
            if (kind == LiveKind.TEXT) "live $n" else LiveKind.JOINED,
            null,
            n.toLong(),
            n.toLong(),
        )

    @Test
    fun nothingOfABlockedPeerIsStoredOrAcked() = test {
        messages.insertIncoming(theirs(1)) { 1 }
        messages.insertOutgoing(mine(2))
        messages.insertIncomingMedia(theirs(3), media) { 1 }
        offerMine(4, event = 40)
        offerTheirs(5, event = 50)
        blocks.block(sam, 100)
        val before = everything()

        val stores =
            mapOf<String, suspend () -> Any?>(
                "a text" to { messages.insertIncoming(theirs(9)) { 1 } },
                "a copy of a text" to { messages.insertIncoming(theirs(1)) { 1 } },
                "a voice note" to { messages.insertIncomingMedia(theirs(9), media) { 1 } },
                "a part" to
                    {
                        messages.applyPeerPart(
                            PeerPart(id(99), id(3), sam, 0, ByteArray(1), 20),
                            { ByteArray(32) },
                            { _, _, _ -> true },
                            0,
                        )
                    },
                "a file" to { offerTheirs(9, event = 90) },
                "a later offer" to { files.offered(theirs(5), file(51, version = 6), source()) { 1 } },
                "a file event" to { peerSays(4, FileSays.ACCEPT) },
                "a reaction" to { messages.applyPeerReactions(PeerReactions(id(99), id(2), sam, 1, listOf("👍"), 20)) },
                "an early reaction" to
                    {
                        messages.applyPeerReactions(
                            PeerReactions(id(99), id(2), sam, 1, listOf("👍"), 20),
                            oweAck = false,
                        )
                    },
                "an edit" to { messages.applyPeerEdit(PeerEdit(id(99), id(1), sam, 1, "new", 20)) },
                "a delete" to { messages.applyPeerDelete(PeerDelete(id(99), sam, listOf(id(1)), 20)) },
            )
        for ((what, store) in stores) {
            assertFailsWith<PeerBlocked>(what) { store() }
            assertEquals(before, everything(), what)
        }
        assertEquals(0, messages.applyPeerRead(sam, id(2), 20).read)
        assertFalse(daos.live.insert(live(9, sam), 20))
        assertFalse(daos.live.insert(live(9, sam, kind = LiveKind.SYSTEM), 20), "nor that they came")
        assertEquals(before, everything())

        assertTrue(messages.insertIncoming(theirs(9, alex, other)) { 1 }, "somebody else")
        assertTrue(daos.live.insert(live(10, alex), 20))
        assertTrue(daos.live.insert(live(11, from = null), 20), "your own")
    }

    @Test
    fun nothingIsQueuedForABlockedPeer() = test {
        messages.insertIncoming(theirs(1)) { 1 }
        messages.insertOutgoing(mine(2))
        messages.markDelivered(id(2), 15)
        messages.insertOutgoing(mine(3))
        offerTheirs(5, event = 50)
        offerMine(6, event = 60)
        blocks.block(sam, 100)
        val before = everything()

        val sends =
            mapOf<String, suspend () -> Any?>(
                "a text" to { messages.insertOutgoing(mine(9)) },
                "a voice note" to
                    {
                        messages.insertOutgoingMedia(
                            mine(9),
                            media,
                            listOf(NewPart(0, id(90), ByteArray(1))),
                            { ByteArray(1) },
                            { ByteArray(1) },
                        )
                    },
                "a photo" to
                    {
                        val photo = NewMedia("image/jpeg", 1, 1, ByteArray(32), photo = NewPhoto(4, 3, "LEHV6n"))
                        messages.insertOutgoingPhotos(
                            listOf(NewOwnPhoto(mine(9), photo, listOf(NewPart(0, id(90), ByteArray(1))))),
                        ) { _, _ ->
                            ByteArray(1)
                        }
                    },
                "a file" to { offerMine(9, event = 90) },
                "a reaction" to
                    {
                        messages.setOwnReactions(OwnReactions(id(90), id(1), listOf("👍"), 20, 1_000), { 1 }) {
                            ByteArray(1)
                        }
                    },
                "an edit" to
                    {
                        messages.editOwn(OwnEdit(chat, id(2), "new", id(90), 20, 1_000), { true }, { 1 }) { _, _ ->
                            ByteArray(1)
                        }
                    },
            )
        for ((what, send) in sends) {
            assertFailsWith<PeerBlocked>(what) { send() }
            assertEquals(before, everything(), what)
        }
        assertIs<DeleteResult.NotOwn>(
            messages.deleteForEveryone(OwnDelete(listOf(id(2)), 20, 1_000) { id(90) }) { _, _ -> ByteArray(1) },
        )
        assertIs<SentAgain.NotInOutbox>(sendAgain(3))
        assertNull(files.accept(chat, id(5), StoredAt("theirs", ByteArray(32)), room = true, source()))
        assertNull(
            files.offerAgain(chat, id(6), { MessageStatus.QUEUED }) { NewOffer(file(61, version = 6), ByteArray(1)) },
        )
        assertEquals(before, everything())

        assertNotNull(files.cancel(chat, id(5), source()), "the user does not want it")
        assertEquals("CANCELLED 0 null", fileState(5))
        messages.deleteOnThisPhone(listOf(id(1), id(6)), 20, source())
        assertEquals(emptyList(), messages.openOutbox(), "and nobody is told")
    }

    private suspend fun sendAgain(n: Int) =
        messages.sendAgain(
            chat,
            id(n),
            2_000,
            { true },
            { MessageStatus.QUEUED },
            { _, _ -> ByteArray(1) },
            { ByteArray(1) },
        )

    /** That you left a group of theirs: nobody can send it again, so it does not wait for that. */
    @Test
    fun theAnswerToACreatorEndsWithABlock() = test {
        database.outboxQueries.insertEvent(id(80), sam, "GROUP_ANSWER", 1_000, ByteArray(1))
        assertEquals(listOf(80), blocks.block(sam, 100).entries.map { it[0].toInt() })
        assertEquals(entry(80), "DONE")
    }

    /** As Decline, but nobody hears of it. */
    @Test
    fun anOpenInvitationEndsWithABlockOfItsCreator() = test {
        fun person(index: Int, who: Int, since: Long = 1) =
            GroupPerson(index, since, ByteArray(32) { who.toByte() }, ByteArray(32), ByteArray(32), "P$who")
        fun list(creator: Int, revision: Long, since: Long = 1) =
            GroupListRow(
                "Hike",
                revision,
                revision,
                ByteArray(32),
                ByteArray(8),
                listOf(person(0, creator), person(1, 9, since)),
                me = 1,
            )
        suspend fun group(n: Int, creator: Int, membership: String) =
            checkNotNull(daos.groups.create(id(n), id(100), membership, list(creator, 1), setOf(0), emptyList(), 1))
        fun question(n: Int) =
            NewGroupLine(
                id(n),
                GroupMessageKind.INVITED,
                ByteArray(16) { 1 },
                "P1",
                5,
                people = listOf(LinePerson(null, null)),
            )
        val asked = group(50, creator = 1, GroupState.INVITED)
        val ofAlex = group(51, creator = 2, GroupState.INVITED)
        val joined = group(52, creator = 1, GroupState.MEMBER)
        val before = group(53, creator = 1, GroupState.MEMBER)
        daos.groups.removed(before, 2, NewGroupLine(id(60), GroupMessageKind.REMOVED, ByteArray(16) { 1 }, "P1", 4), 4)
        check(
            daos.groups.change(before, list(1, 3, since = 3), emptySet(), listOf(question(61)), 5, GroupState.INVITED),
        )

        assertEquals(setOf(asked, before), blocks.block(sam, 100).invitations.toSet())
        val rest = daos.groups.summaries().first()
        assertEquals(
            mapOf(ofAlex to GroupState.INVITED, joined to GroupState.MEMBER, before to GroupState.REMOVED),
            rest.associate { it.chat_id to it.membership },
        )
        assertEquals(0, rest.single { it.chat_id == before }.unread, "the question was the unread one")
        assertEquals(listOf(1L), daos.groups.epochsWithKeys().filter { it.chat_id == before }.map { it.epoch })
        assertEquals(listOf(1L, null, null, 3L), listOf(50, 51, 52, 53).map { daos.groups.goneSince(id(it)) })
        assertEquals(emptyList(), rows("SELECT kind FROM outbox"), "they are told nothing")

        // What was on its way when the block came.
        assertNull(daos.groups.create(id(54), id(100), GroupState.INVITED, list(1, 1), setOf(0), emptyList(), 101))
        assertFalse(daos.groups.change(before, list(1, 4, since = 3), emptySet(), emptyList(), 101))
        assertFalse(daos.groups.change(before, list(1, 4, since = 4), emptySet(), emptyList(), 101, GroupState.INVITED))
        assertTrue(
            daos.groups.change(joined, list(1, 2), emptySet(), emptyList(), 101),
            "a group goes on with somebody blocked in it",
        )

        blocks.unblock(sam)
        assertEquals(3, daos.groups.summaries().first().size)
        assertNull(
            daos.groups.create(id(50), id(100), GroupState.INVITED, list(1, 1), setOf(0), emptyList(), 102),
            "answered",
        )
        assertNotNull(
            daos.groups.create(id(50), id(100), GroupState.INVITED, list(1, 5, since = 5), setOf(0), emptyList(), 102),
            "added anew",
        )
    }

    @Test
    fun aBlockEndsWhatWaitsForThePeerAndNothingElse() = test {
        messages.insertIncoming(theirs(1)) { 1 }
        messages.insertIncoming(theirs(2, alex, other)) { 1 }
        messages.insertOutgoing(mine(3))
        messages.insertOutgoing(mine(4))
        messages.markInFlight(id(4))
        messages.markSent(id(4))
        messages.insertOutgoing(mine(5))
        messages.markDelivered(id(5), 15)
        messages.insertOutgoing(mine(6, alex, other))
        messages.insertOutgoingMedia(
            mine(7),
            media,
            listOf(NewPart(0, id(70), ByteArray(1))),
            { ByteArray(1) },
            { ByteArray(1) },
        )
        messages.markDelivered(id(7), 15)
        messages.setOwnReactions(OwnReactions(id(80), id(1), listOf("👍"), 20, 1_000), { 1 }) { ByteArray(1) }
        assertIs<OwnEditResult.Committed>(
            messages.editOwn(OwnEdit(chat, id(5), "new", id(81), 20, 1_000), { true }, { 1 }) { _, _ -> ByteArray(1) },
        )
        // Of a message that is on its way: the edit waits for its ack.
        assertIs<OwnEditResult.Committed>(
            messages.editOwn(OwnEdit(chat, id(4), "newer", id(82), 20, 1_000), { true }, { 1 }) { _, _ ->
                ByteArray(1)
            },
        )
        assertEquals("WAITING", entry(82))
        assertNotNull(messages.markReadUpTo(chat, id(1), tellPeer = true, nowMs = 1))
        assertNotNull(messages.markReadUpTo(other, id(2), tellPeer = true, nowMs = 1))

        val ends = blocks.block(sam, 100)

        assertEquals(setOf(3, 4, 70, 80, 81), ends.entries.map { it[0].toInt() }.toSet())
        assertEquals(
            listOf<String?>("EXPIRED", "EXPIRED", "DONE", "PENDING", "DONE", "EXPIRED"),
            listOf(3, 4, 5, 6, 7, 70).map { entry(it) },
        )
        assertEquals(listOf<String?>("DONE", "DONE"), listOf(80, 81).map { entry(it) })
        assertEquals(
            listOf("FAILED", "FAILED", "DELIVERED", "QUEUED", "FAILED"),
            listOf(3, 4, 5, 6, 7).map { status(it) },
        )
        assertEquals(false, messages.details(chat, id(5))?.edit_waiting, "the edit does not go any more")
        assertEquals(listOf(6), messages.openOutbox().map { it.message_id[0].toInt() })
        assertEquals(emptyList(), messages.pendingAcks(sam))
        assertEquals(1, messages.pendingAcks(alex).size)
        assertNull(messages.owedReadMark(sam))
        assertNotNull(messages.owedReadMark(alex))
        assertEquals(
            listOf(6),
            messages.outboxItems().first().map { it.message_id[0].toInt() },
            "nothing waits for a blocked peer",
        )

        // A late ack, on its way when the block came.
        messages.markDelivered(id(3), 120)
        assertEquals("FAILED", status(3))

        blocks.unblock(sam)
        assertEquals(
            listOf(6),
            messages.openOutbox().map { it.message_id[0].toInt() },
            "nothing starts again by itself",
        )
        assertIs<SentAgain.Waits>(sendAgain(3))
        assertEquals("QUEUED", status(3))
        assertEquals("WAITING", entry(82), "it goes only after its message")
        assertIs<SentAgain.Waits>(sendAgain(4))
        messages.markDelivered(id(4), 130)
        assertEquals("PENDING", entry(82))
    }

    @Test
    fun filesStopInBothDirectionsAndTheOfferOfThePeerStays() = test {
        offerMine(1, event = 10)
        offerMine(2, event = 20)
        messages.markDelivered(id(20), 15)
        peerSays(2, FileSays.ACCEPT)
        offerMine(3, event = 30)
        messages.markDelivered(id(30), 15)
        peerSays(3, FileSays.COMPLETE)
        offerTheirs(4, event = 40)
        files.accept(chat, id(4), StoredAt("theirs", ByteArray(32)), room = true, source())
        offerTheirs(5, event = 50)

        val ends = blocks.block(sam, 100)

        assertEquals(setOf(1, 2, 4), ends.files.map { it[0].toInt() }.toSet())
        assertEquals("CANCELLED 1 mine 1", fileState(1))
        assertEquals("CANCELLED 1 mine 2", fileState(2))
        assertEquals("COMPLETE 0 mine 3", fileState(3))
        assertEquals("CANCELLED 0 null", fileState(4))
        assertEquals("OFFERED 0 null", fileState(5))
        assertEquals(listOf("FAILED", "DELIVERED", "DELIVERED"), listOf(1, 2, 3).map { status(it) })
        assertEquals(listOf("theirs"), files.left().first(), "what came of it goes from the disk")
        assertEquals(emptyList(), messages.openOutbox())
        assertNull(files.came(id(4), 5, "theirs", matches = true, source()), "a chunk that was being written")

        blocks.unblock(sam)
        // The peer still waits for the file: it hears that this is over.
        assertEquals(FileRowState.CANCELLED, assertNotNull(peerSays(2, FileSays.ACCEPT, version = 2)).file.state)
        assertNotNull(files.accept(chat, id(4), StoredAt("again", ByteArray(32)), room = true, source()))
        assertNotNull(
            files.offerAgain(chat, id(1), { MessageStatus.QUEUED }) { NewOffer(file(11, version = 6), ByteArray(1)) },
        )
    }

    @Test
    fun theReadMarkMovesOnDuringTheBlockAndIsNeverOwed() = test {
        messages.insertIncoming(theirs(1)) { 1 }
        blocks.block(sam, 100)

        assertNull(messages.markReadUpTo(chat, id(1), tellPeer = true, nowMs = 1))
        assertEquals(0, daos.chats.chatSummaries().first().single { it.chat_id == chat }.unread)
        blocks.unblock(sam)

        assertNull(messages.owedReadMark(sam))
        assertNull(
            messages.markReadUpTo(chat, id(1), tellPeer = true, nowMs = 1),
            "read during the block: not told later",
        )
        messages.insertIncoming(theirs(2)) { 2 }
        assertContentEquals(sam, messages.markReadUpTo(chat, id(2), tellPeer = true, nowMs = 1))
    }

    @Test
    fun aMessageOfTheTimeOfTheBlockIsNewAfterItAndACopyIsACopy() = test {
        assertTrue(messages.insertIncoming(theirs(1)) { 1 })
        blocks.block(sam, 100)
        assertFailsWith<PeerBlocked> { messages.insertIncoming(theirs(2)) { 1 } }
        blocks.unblock(sam)

        assertFalse(messages.insertIncoming(theirs(1)) { 1 })
        assertTrue(messages.insertIncoming(theirs(2)) { 1 })
        assertFalse(messages.insertIncoming(theirs(2)) { 1 })
        assertEquals(
            setOf(1, 2),
            messages.pendingAcks(sam).map { it[0].toInt() }.toSet(),
            "the first is acked again: the block took its ack",
        )
    }

    @Test
    fun theLinesOfABlockedAuthorAreLeftOutAndComeBack() = test {
        daos.live.insert(live(1, sam), 1)
        daos.live.insert(live(2, alex), 1)
        daos.live.insert(live(3, sam, kind = LiveKind.SYSTEM), 1)
        daos.live.insert(live(4, from = null), 1)
        suspend fun shown() = daos.live.entries().first().map { it.message_id[0].toInt() }

        blocks.block(sam, 100)
        assertEquals(listOf(2, 4), shown())
        blocks.unblock(sam)
        assertEquals(listOf(1, 2, 3, 4), shown())
    }

    @Test
    fun anAuthorWithoutARowIsBlockedWithTheirNewestNameAndKey() = test {
        val stranger = ByteArray(8) { 3 }
        daos.live.insert(live(1, stranger, "Old"), 1)
        daos.live.insert(live(2, stranger, "New"), 1)

        blocks.block(stranger, 100)
        blocks.block(sam, 200)

        assertEquals(
            listOf<String?>("New"),
            rows("SELECT nickname FROM blocked_peer WHERE fingerprint = X'${"03".repeat(8)}${"09".repeat(8)}'"),
        )
        val blocked = blocks.blocked().first()
        assertEquals(listOf(sam.toList(), stranger.toList()), blocked.map { it.peer_id.toList() }, "the newest first")
        assertEquals(
            listOf<Any?>(100L, "New", null, false),
            blocked[1].let { listOf(it.since, it.nickname, it.last_seen, it.user_wrote) },
        )
        assertEquals(emptyList(), daos.peers.peers(listOf(stranger)).first(), "a block makes no peer row")
        assertEquals(setOf(sam.toList(), stranger.toList()), blocks.ids().map { it.toList() }.toSet())
    }

    @Test
    fun aSessionWithABlockedPeerMakesAndRaisesNoChat() = test {
        fun proven(n: Int) =
            ProvenPeer(ByteArray(8) { n.toByte() }, ByteArray(32) { n.toByte() }, ByteArray(32), ByteArray(32))
        val (stranger, opened) = proven(3) to proven(4)
        val chatOpened = daos.chats.openPrivateChat(opened.peerId, 1)
        for (peer in listOf(stranger, opened)) blocks.block(peer.peerId, 100)

        assertNull(daos.chats.recordPeer(stranger, 200))
        assertEquals(chatOpened, daos.chats.recordPeer(opened, 200))
        assertFailsWith<PeerBlocked> { daos.chats.ensurePrivateChat(stranger.peerId, 200) }
        assertEquals(setOf(chat, other), daos.chats.chatSummaries().first().map { it.chat_id }.toSet())
        assertEquals(emptyList(), daos.peers.people().first())

        for (peer in listOf(stranger, opened)) blocks.unblock(peer.peerId)
        val made = assertNotNull(daos.chats.recordPeer(stranger, 300))
        assertEquals(chatOpened, daos.chats.recordPeer(opened, 300))
        assertEquals(
            setOf(chat, other, made, chatOpened),
            daos.chats.chatSummaries().first().map { it.chat_id }.toSet(),
        )
        assertEquals(setOf(made, chatOpened), daos.peers.people().first().map { it.chat_id }.toSet())
    }

    @Test
    fun twiceChangesNothingAndEveryQueryOfAPeerSaysIt() = test {
        val announced = AnnouncedPeer(sam + ByteArray(24) { 9 }, "Sam", 0x000C03, sequence = 1)
        daos.peers.setAnnounced(announced)
        blocks.block(sam, 100)
        val before = everything()
        blocks.block(sam, 200).let { assertEquals(0, it.entries.size + it.files.size) }
        assertEquals(before, everything())

        assertEquals("Sam", blocks.blocked().first().single().nickname)
        assertEquals(
            listOf(true, false),
            daos.peers.peers(listOf(sam, alex)).first().sortedBy { it.peer_id[0] }.map { it.blocked },
        )
        assertEquals(listOf(true, false), listOf(chat, other).map { daos.chats.chat(it).first()?.blocked })
        assertEquals(
            mapOf(chat to true, other to false),
            daos.chats.chatSummaries().first().associate { it.chat_id to it.blocked },
        )
        assertEquals(
            0,
            daos.peers.deleteUntouched(Long.MAX_VALUE) { it.blocked || it.peer_id.contentEquals(alex) },
            "the sweep sees it",
        )

        blocks.unblock(sam)
        assertEquals(false, daos.chats.chat(chat).first()?.blocked)
        assertEquals(emptyList(), blocks.blocked().first())
    }
}
