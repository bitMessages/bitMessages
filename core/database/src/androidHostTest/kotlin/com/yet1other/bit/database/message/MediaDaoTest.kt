package com.yet1other.bit.database.message

import app.cash.sqldelight.async.coroutines.synchronous
import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.yet1other.bit.common.AppDispatchers
import com.yet1other.bit.database.AppDatabase
import com.yet1other.bit.database.chat.DefaultChatDao
import com.yet1other.bit.database.foreignKeysOn
import com.yet1other.bit.database.message.model.DeleteResult
import com.yet1other.bit.database.message.model.MediaState
import com.yet1other.bit.database.message.model.MessageStatus
import com.yet1other.bit.database.message.model.NewIncoming
import com.yet1other.bit.database.message.model.NewMedia
import com.yet1other.bit.database.message.model.NewOutgoing
import com.yet1other.bit.database.message.model.NewPart
import com.yet1other.bit.database.message.model.PartResult
import com.yet1other.bit.database.message.model.PeerPart
import java.security.MessageDigest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest

/** Content in parts (draft ADR-040 amendment 1): a voice note's message, its parts and their Outbox entries. */
class MediaDaoTest {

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

    private fun sha256(bytes: ByteArray): ByteArray = MessageDigest.getInstance("SHA-256").digest(bytes)

    /** Not asked for a voice note. */
    private fun isPhoto(content: ByteArray, width: Int, height: Int): Boolean =
        error("${content.size} B are no photo of $width x $height")

    private fun List<ByteArray>.asLists() = map { it.toList() }

    private fun JdbcSqliteDriver.rows(sql: String): List<String?> =
        executeQuery(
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

    /** Two parts: 8 192 bytes and 808. */
    private val content = ByteArray(9000) { (it % 251).toByte() }
    private val chunks = listOf(content.copyOfRange(0, 8192), content.copyOfRange(8192, 9000))

    private fun voice(sha: ByteArray = sha256(content)) =
        NewMedia(
            "audio/opus",
            content.size,
            parts = 2,
            sha256 = sha,
            codec = 2,
            durationMs = 6000,
            waveform = byteArrayOf(1, 2, 3),
        )

    private suspend fun DefaultMessageDao.incomingVoice(chat: Long, media: NewMedia = voice()) =
        insertIncomingMedia(
            NewIncoming(id(1), chat, peer, senderSeq = 1, sentAtMs = 10, receivedAtMs = 11, body = "", hops = 1),
            media,
        ) { previous ->
            maxOf(10, previous ?: Long.MIN_VALUE)
        }

    private fun part(index: Int, sender: ByteArray = peer, data: ByteArray = chunks[index]) =
        PeerPart(
            partId = id(0x40 + index),
            messageId = id(1),
            sender = sender,
            index = index,
            data = data,
            receivedAtMs = 12,
        )

    @Test
    fun anOutgoingNoteQueuesItsMessageAndEachPartAsEvents() = runTest {
        val (chats, messages) = daos()
        val chat = chats.ensurePrivateChat(peer, 1)
        val parts = chunks.mapIndexed { i, data -> NewPart(i, id(0x40 + i), data) }

        val seq =
            messages.insertOutgoingMedia(
                NewOutgoing(id(1), chat, peer, "", 10, 999, MessageStatus.SENDING),
                voice(),
                parts,
                encodeMessage = { s -> byteArrayOf(0x13, s.toByte()) },
                encodePart = { p -> byteArrayOf(0x14, p.index.toByte()) },
            )

        assertEquals(1, seq)
        assertEquals(listOf(id(1), id(0x40), id(0x41)).asLists(), messages.openOutbox().map { it.message_id }.asLists())
        assertContentEquals(byteArrayOf(0x13, 1), messages.eventToSend(id(1))?.payload)
        assertContentEquals(byteArrayOf(0x14, 1), messages.eventToSend(id(0x41))?.payload)
        assertEquals(MediaState.COMPLETE, messages.media(id(1))?.state)
        assertContentEquals(content, messages.mediaContent(id(1)))
        assertEquals(listOf(""), database.messagesOf(chat).map { it.body })
    }

    @Test
    fun anAckedPartDropsItsPayload() = runTest {
        val (chats, messages) = daos()
        val chat = chats.ensurePrivateChat(peer, 1)
        messages.insertOutgoingMedia(
            NewOutgoing(id(1), chat, peer, "", 10, 999, MessageStatus.SENDING),
            voice(),
            chunks.mapIndexed { i, data -> NewPart(i, id(0x40 + i), data) },
            encodeMessage = { byteArrayOf(0x13) },
            encodePart = { p -> p.data },
        )

        messages.markDelivered(id(0x40), atMs = 20)

        assertNull(messages.eventToSend(id(0x40)))
        assertEquals(
            listOf<String?>("DONE 1"),
            driver.rows(
                "SELECT state || ' ' || (payload IS NULL) FROM outbox WHERE message_id = X'${"40".repeat(16)}'",
            ),
        )
        assertEquals(listOf(id(1), id(0x41)).asLists(), messages.openOutbox().map { it.message_id }.asLists())
    }

    private suspend fun DefaultMessageDao.outgoingVoice(
        chat: Long,
        status: String = MessageStatus.SENDING,
        expiresAtMs: Long = 999,
    ) =
        insertOutgoingMedia(
            NewOutgoing(id(1), chat, peer, "", 10, expiresAtMs, status),
            voice(),
            chunks.mapIndexed { i, data -> NewPart(i, id(0x40 + i), data) },
            encodeMessage = { byteArrayOf(0x13) },
            encodePart = { byteArrayOf(0x14) },
        )

    private suspend fun DefaultMessageDao.statusIn(chat: Long) = database.messagesOf(chat).single().status

    @Test
    fun aNoteIsDeliveredOnlyOnceItsMessageAndEveryPartAreAcked() = runTest {
        val (chats, messages) = daos()
        val chat = chats.ensurePrivateChat(peer, 1)
        messages.outgoingVoice(chat)
        messages.markSent(id(1))

        messages.markDelivered(id(1), atMs = 20)
        assertEquals(MessageStatus.SENT, messages.statusIn(chat), "its message is acked, no part yet")
        messages.markDelivered(id(0x40), atMs = 21)
        assertEquals(MessageStatus.SENT, messages.statusIn(chat), "one part is still open")

        messages.markDelivered(id(0x41), atMs = 22)
        assertEquals(MessageStatus.DELIVERED, messages.statusIn(chat))
        assertEquals(listOf<String?>("22"), driver.rows("SELECT delivered_at FROM private_message"))
    }

    @Test
    fun theLastAckMakesTheNoteDeliveredWhicheverEntryItIs() = runTest {
        val (chats, messages) = daos()
        val chat = chats.ensurePrivateChat(peer, 1)
        messages.outgoingVoice(chat)

        messages.markDelivered(id(0x41), atMs = 20)
        messages.markDelivered(id(0x40), atMs = 21)
        assertEquals(MessageStatus.SENDING, messages.statusIn(chat), "every part, but not its message")

        messages.markDelivered(id(1), atMs = 22)
        assertEquals(MessageStatus.DELIVERED, messages.statusIn(chat))
    }

    @Test
    fun aReadMarkOnANoteWithPartsStillOpenLeavesItSentUntilItsPartsAreAcked() = runTest {
        val (chats, messages) = daos()
        val chat = chats.ensurePrivateChat(peer, 1)
        messages.outgoingVoice(chat, expiresAtMs = 1_000)
        messages.markSent(id(1))
        messages.markDelivered(id(1), atMs = 20)
        messages.markDelivered(id(0x40), atMs = 21)

        messages.applyPeerRead(peer, id(1), atMs = 22)
        assertEquals(MessageStatus.SENT, messages.statusIn(chat), "the peer opened its message, one part is still open")
        assertEquals(listOf(id(0x41)).asLists(), messages.expireOwn(nowMs = 1_000).asLists(), "its 72 h still fail it")
        assertEquals(MessageStatus.FAILED, messages.statusIn(chat))
    }

    @Test
    fun aNoteReadWhileItsPartsWereOpenIsReadOnceTheLastPartIsAcked() = runTest {
        val (chats, messages) = daos()
        val chat = chats.ensurePrivateChat(peer, 1)
        messages.outgoingVoice(chat, expiresAtMs = 1_000)
        messages.markSent(id(1))
        messages.markDelivered(id(1), atMs = 20)
        messages.markDelivered(id(0x40), atMs = 21)

        messages.applyPeerRead(peer, id(1), atMs = 22)
        assertEquals(MessageStatus.SENT, messages.statusIn(chat), "one part is still open")
        assertEquals(22, messages.details(chat, id(1))?.read_at, "the read mark's time is kept")

        messages.markDelivered(id(0x41), atMs = 30)
        assertEquals(MessageStatus.READ, messages.statusIn(chat), "the peer already read it: Read, not Delivered")
        val details = assertNotNull(messages.details(chat, id(1)))
        assertEquals(22, details.read_at)
        assertEquals(30, details.delivered_at)
    }

    private suspend fun DefaultMessageDao.statusOf(chat: Long, message: ByteArray) =
        database.messagesOf(chat).single { it.message_id.contentEquals(message) }.status

    /** A text sent after the voice note of [outgoingVoice]: id(2), acked when [acked]. */
    private suspend fun DefaultMessageDao.textAfterTheNote(chat: Long, acked: Boolean = true) {
        insertOutgoing(NewOutgoing(id(2), chat, peer, "after the note", 20, 1_000, MessageStatus.SENDING))
        markSent(id(2))
        if (acked) markDelivered(id(2), atMs = 25)
    }

    @Test
    fun aNoteBeforeTheReadTextIsReadOnceItsLastPartIsAcked() = runTest {
        val (chats, messages) = daos()
        val chat = chats.ensurePrivateChat(peer, 1)
        messages.outgoingVoice(chat, expiresAtMs = 1_000)
        messages.markSent(id(1))
        messages.markDelivered(id(1), atMs = 20)
        messages.markDelivered(id(0x40), atMs = 21)
        messages.textAfterTheNote(chat)

        messages.applyPeerRead(peer, id(2), atMs = 30)
        assertEquals(MessageStatus.READ, messages.statusOf(chat, id(2)))
        assertEquals(MessageStatus.SENT, messages.statusOf(chat, id(1)), "one part is still open")
        assertEquals(30, messages.details(chat, id(1))?.read_at, "the mark on the later text covers the note")

        messages.markDelivered(id(0x41), atMs = 40)
        assertEquals(MessageStatus.READ, messages.statusOf(chat, id(1)), "read before its last part came: Read")
        assertEquals(40, messages.details(chat, id(1))?.delivered_at)
    }

    @Test
    fun aNoteBeforeTheReadTextStillFailsIfItsPartsDoNotArrive() = runTest {
        val (chats, messages) = daos()
        val chat = chats.ensurePrivateChat(peer, 1)
        messages.outgoingVoice(chat, expiresAtMs = 1_000)
        messages.markSent(id(1))
        messages.markDelivered(id(1), atMs = 20)
        messages.textAfterTheNote(chat)
        messages.applyPeerRead(peer, id(2), atMs = 30)

        messages.expireOwn(nowMs = 1_000)
        messages.markDelivered(id(0x41), atMs = 1_001)
        assertEquals(MessageStatus.FAILED, messages.statusOf(chat, id(1)), "its 72 h are final")
    }

    @Test
    fun aNoteWhoseOwnMessageIsNotAckedIsNotReadByAMarkOnALaterText() = runTest {
        val (chats, messages) = daos()
        val chat = chats.ensurePrivateChat(peer, 1)
        messages.outgoingVoice(chat, expiresAtMs = 1_000)
        messages.markSent(id(1))
        messages.markDelivered(id(0x40), atMs = 21)
        messages.textAfterTheNote(chat)

        messages.applyPeerRead(peer, id(2), atMs = 30)
        assertEquals(MessageStatus.SENT, messages.statusOf(chat, id(1)))
        assertNull(messages.details(chat, id(1))?.read_at, "the peer may not have it yet")

        messages.markDelivered(id(1), atMs = 40)
        messages.markDelivered(id(0x41), atMs = 41)
        assertEquals(MessageStatus.DELIVERED, messages.statusOf(chat, id(1)), "acked after the mark: Delivered only")
    }

    @Test
    fun aTextNotAckedBeforeTheReadTextIsNotRead() = runTest {
        val (chats, messages) = daos()
        val chat = chats.ensurePrivateChat(peer, 1)
        messages.insertOutgoing(NewOutgoing(id(1), chat, peer, "not acked", 10, 1_000, MessageStatus.SENDING))
        messages.markSent(id(1))
        messages.textAfterTheNote(chat)

        messages.applyPeerRead(peer, id(2), atMs = 30)
        assertEquals(MessageStatus.SENT, messages.statusOf(chat, id(1)))
        assertNull(messages.details(chat, id(1))?.read_at, "it may not have arrived")

        messages.markDelivered(id(1), atMs = 40)
        assertEquals(MessageStatus.DELIVERED, messages.statusOf(chat, id(1)), "acked after the mark: Delivered only")
    }

    @Test
    fun aNoteAckedWithNoReadMarkIsOnlyDelivered() = runTest {
        val (chats, messages) = daos()
        val chat = chats.ensurePrivateChat(peer, 1)
        messages.outgoingVoice(chat)
        messages.markSent(id(1))
        listOf(id(1), id(0x40), id(0x41)).forEachIndexed { i, entry -> messages.markDelivered(entry, atMs = 20L + i) }

        assertEquals(MessageStatus.DELIVERED, messages.statusIn(chat))
        assertEquals(null, messages.details(chat, id(1))?.read_at)
    }

    @Test
    fun aReadMarkOnAWholeNoteMakesItRead() = runTest {
        val (chats, messages) = daos()
        val chat = chats.ensurePrivateChat(peer, 1)
        messages.outgoingVoice(chat)
        messages.markSent(id(1))
        listOf(id(1), id(0x40), id(0x41)).forEachIndexed { i, entry -> messages.markDelivered(entry, atMs = 20L + i) }

        messages.applyPeerRead(peer, id(1), atMs = 30)
        assertEquals(MessageStatus.READ, messages.statusIn(chat))
    }

    @Test
    fun aNoteStillOpenAtItsExpiryIsFailedAndItsOpenEntriesClose() = runTest {
        val (chats, messages) = daos()
        val chat = chats.ensurePrivateChat(peer, 1)
        messages.outgoingVoice(chat, expiresAtMs = 1_000)
        messages.insertOutgoing(NewOutgoing(id(9), chat, peer, "a text", 20, 1_000, MessageStatus.QUEUED))
        messages.markDelivered(id(1), atMs = 20)
        messages.markDelivered(id(0x40), atMs = 21)

        assertEquals(emptyList(), messages.expireOwn(nowMs = 999), "not yet")
        val closed = messages.expireOwn(nowMs = 1_000)

        assertEquals(listOf(id(9), id(0x41)).asLists(), closed.asLists())
        assertEquals(listOf(MessageStatus.FAILED, MessageStatus.FAILED), database.messagesOf(chat).map { it.status })
        assertEquals(
            listOf<String?>("EXPIRED 1"),
            driver.rows(
                "SELECT state || ' ' || (payload IS NULL) FROM outbox WHERE message_id = X'${"41".repeat(16)}'",
            ),
        )
        assertEquals(emptyList(), messages.expireOwn(nowMs = 5_000), "once")
    }

    @Test
    fun aFailedNoteStaysFailedWhateverComesLate() = runTest {
        val (chats, messages) = daos()
        val chat = chats.ensurePrivateChat(peer, 1)
        messages.outgoingVoice(chat, expiresAtMs = 1_000)
        messages.expireOwn(nowMs = 1_000)

        messages.markInFlight(id(0x40))
        messages.markPending(id(1), MessageStatus.QUEUED)
        messages.markDelivered(id(1), atMs = 1_001)
        messages.markDelivered(id(0x40), atMs = 1_001)
        messages.markDelivered(id(0x41), atMs = 1_001)

        assertEquals(MessageStatus.FAILED, messages.statusIn(chat))
        assertEquals(emptyList(), messages.openOutbox(), "a write under way does not open an entry again")
        assertEquals(listOf<String?>(null), driver.rows("SELECT delivered_at FROM private_message"))
    }

    @Test
    fun aDeliveredNoteDoesNotExpire() = runTest {
        val (chats, messages) = daos()
        val chat = chats.ensurePrivateChat(peer, 1)
        messages.outgoingVoice(chat, expiresAtMs = 1_000)
        listOf(id(1), id(0x40), id(0x41)).forEach { messages.markDelivered(it, atMs = 20) }

        assertEquals(emptyList(), messages.expireOwn(nowMs = 2_000))
        assertEquals(MessageStatus.DELIVERED, messages.statusIn(chat))
    }

    @Test
    fun deletingAnOwnNoteClosesTheEntriesOfItsParts() = runTest {
        val (chats, messages) = daos()
        val chat = chats.ensurePrivateChat(peer, 1)
        messages.insertOutgoingMedia(
            NewOutgoing(id(1), chat, peer, "", 10, 999, MessageStatus.QUEUED),
            voice(),
            chunks.mapIndexed { i, data -> NewPart(i, id(0x40 + i), data) },
            encodeMessage = { byteArrayOf(0x13) },
            encodePart = { byteArrayOf(0x14) },
        )

        messages.deleteOnThisPhone(listOf(id(1)), nowMs = 100)

        assertEquals(emptyList(), messages.openOutbox())
        assertNull(messages.media(id(1)))
    }

    @Test
    fun deletingAPeersNoteLeavesAnOwnEntryWithTheSameIdAsOneOfItsPartsOpen() = runTest {
        val (chats, messages) = daos()
        val chat = chats.ensurePrivateChat(peer, 1)
        messages.incomingVoice(chat)
        // An own text whose id the peer used for a part (by chance, or because it saw the id).
        messages.insertOutgoing(NewOutgoing(id(0x40), chat, peer, "hi", 20, 999, MessageStatus.QUEUED))
        messages.applyPeerPart(part(0), ::sha256, ::isPhoto, staleUpToMs = 0)

        val result = messages.deleteOnThisPhone(listOf(id(1)), nowMs = 100)

        assertEquals(emptyList(), (result as DeleteResult.Committed).cancelled)
        assertEquals(listOf(id(0x40)).asLists(), messages.openOutbox().map { it.message_id }.asLists())
        assertEquals(listOf("hi"), database.messagesOf(chat).map { it.body })
    }

    @Test
    fun anOwnTextWithTheIdOfAPeersPartIsDeliveredByItsOwnAck() = runTest {
        val (chats, messages) = daos()
        val chat = chats.ensurePrivateChat(peer, 1)
        messages.incomingVoice(chat)
        messages.applyPeerPart(part(0), ::sha256, ::isPhoto, staleUpToMs = 0)
        messages.insertOutgoing(NewOutgoing(id(0x40), chat, peer, "hi", 20, 999, MessageStatus.SENDING))

        messages.markDelivered(id(0x40), atMs = 30)

        assertEquals(MessageStatus.DELIVERED, database.messagesOf(chat).single { it.body == "hi" }.status)
    }

    @Test
    fun partsInAnyOrderMakeTheNoteWholeOnceAndEachIsOwedAnAck() = runTest {
        val (chats, messages) = daos()
        val chat = chats.ensurePrivateChat(peer, 1)
        assertTrue(messages.incomingVoice(chat))
        assertEquals(MediaState.RECEIVING, messages.media(id(1))?.state)
        assertNull(messages.mediaContent(id(1)))

        assertEquals(PartResult.Stored, messages.applyPeerPart(part(1), ::sha256, ::isPhoto, staleUpToMs = 0))
        assertEquals(
            PartResult.Ignored,
            messages.applyPeerPart(part(1), ::sha256, ::isPhoto, staleUpToMs = 0),
            "a resent copy",
        )
        assertEquals(PartResult.Complete, messages.applyPeerPart(part(0), ::sha256, ::isPhoto, staleUpToMs = 0))
        assertEquals(
            PartResult.Ignored,
            messages.applyPeerPart(part(0), ::sha256, ::isPhoto, staleUpToMs = 0),
            "a copy after the end",
        )

        assertEquals(MediaState.COMPLETE, messages.media(id(1))?.state)
        assertContentEquals(content, messages.mediaContent(id(1)))
        assertEquals(
            setOf(id(1), id(0x40), id(0x41)).map { it.toList() }.toSet(),
            messages.pendingAcks(peer).map { it.toList() }.toSet(),
        )
    }

    @Test
    fun aPartBeforeItsMessageIsNotAckedSoItComesAgain() = runTest {
        val (chats, messages) = daos()
        chats.ensurePrivateChat(peer, 1)

        assertEquals(PartResult.NoMessage, messages.applyPeerPart(part(0), ::sha256, ::isPhoto, staleUpToMs = 0))

        assertEquals(emptyList(), messages.pendingAcks(peer))
    }

    @Test
    fun aPartOfADeletedNoteIsAckedAndDropped() = runTest {
        val (chats, messages) = daos()
        val chat = chats.ensurePrivateChat(peer, 1)
        messages.incomingVoice(chat)
        messages.deleteOnThisPhone(listOf(id(1)), nowMs = 100)
        messages.deletePendingAcks(peer, messages.pendingAcks(peer))

        assertEquals(PartResult.Ignored, messages.applyPeerPart(part(0), ::sha256, ::isPhoto, staleUpToMs = 0))

        assertEquals(listOf(id(0x40)).asLists(), messages.pendingAcks(peer).asLists())
    }

    @Test
    fun whatHasArrivedFromPartZeroCanBePlayedBeforeTheEnd() = runTest {
        val (chats, messages) = daos()
        val chat = chats.ensurePrivateChat(peer, 1)
        messages.incomingVoice(chat)
        assertNull(messages.mediaArrived(id(1)), "nothing here yet")

        messages.applyPeerPart(part(1), ::sha256, ::isPhoto, staleUpToMs = 0)
        assertNull(messages.mediaArrived(id(1)), "part 0 is missing")

        messages.applyPeerPart(part(0), ::sha256, ::isPhoto, staleUpToMs = 0)
        assertContentEquals(content, messages.mediaArrived(id(1)))
        assertNull(messages.mediaArrived(id(2)), "no such note")
    }

    @Test
    fun aChatsMessagesCarryTheirNoteAndHowManyPartsAreHere() = runTest {
        val (chats, messages) = daos()
        val chat = chats.ensurePrivateChat(peer, 1)
        messages.incomingVoice(chat)
        messages.applyPeerPart(part(1), ::sha256, ::isPhoto, staleUpToMs = 0)

        val row = database.messagesOf(chat).single()
        assertEquals("audio/opus", row.media_mime)
        assertEquals(2L, row.media_parts)
        assertEquals(MediaState.RECEIVING, row.media_state)
        assertEquals(6000L, row.media_duration_ms)
        assertContentEquals(byteArrayOf(1, 2, 3), row.media_waveform)
        assertEquals(1L, row.media_arrived)
    }

    @Test
    fun onlyTheRunFromPartZeroHasArrived() = runTest {
        val (chats, messages) = daos()
        val chat = chats.ensurePrivateChat(peer, 1)
        messages.incomingVoice(chat)

        messages.applyPeerPart(part(0), ::sha256, ::isPhoto, staleUpToMs = 0)
        assertContentEquals(chunks[0], messages.mediaArrived(id(1)))
    }

    @Test
    fun aBrokenNoteHasNothingToPlay() = runTest {
        val (chats, messages) = daos()
        val chat = chats.ensurePrivateChat(peer, 1)
        messages.incomingVoice(chat, voice(sha = ByteArray(32)))
        messages.applyPeerPart(part(0), ::sha256, ::isPhoto, staleUpToMs = 0)
        messages.applyPeerPart(part(1), ::sha256, ::isPhoto, staleUpToMs = 0)

        assertNull(messages.mediaArrived(id(1)))
    }

    @Test
    fun contentThatDoesNotMatchItsHashIsBrokenAndItsPartsGo() = runTest {
        val (chats, messages) = daos()
        val chat = chats.ensurePrivateChat(peer, 1)
        messages.incomingVoice(chat, voice(sha = ByteArray(32)))

        messages.applyPeerPart(part(0), ::sha256, ::isPhoto, staleUpToMs = 0)
        assertEquals(PartResult.Broken, messages.applyPeerPart(part(1), ::sha256, ::isPhoto, staleUpToMs = 0))

        assertEquals(MediaState.BROKEN, messages.media(id(1))?.state)
        assertNull(messages.mediaContent(id(1)))
        assertEquals(listOf(id(1)).asLists(), messages.pendingAcks(peer).asLists(), "no ack for parts that are gone")
        assertEquals(
            PartResult.Late,
            messages.applyPeerPart(part(0), ::sha256, ::isPhoto, staleUpToMs = 0),
            "nothing more is stored",
        )
        assertEquals(1, messages.pendingAcks(peer).size)
    }

    @Test
    fun aPeersNoteStillMissingPartsIsBrokenOnceItsWaitIsOver() = runTest {
        val (chats, messages) = daos()
        val chat = chats.ensurePrivateChat(peer, 1)
        messages.incomingVoice(chat) // came at 11
        messages.applyPeerPart(part(0), ::sha256, ::isPhoto, staleUpToMs = 0)

        assertEquals(0, messages.expirePeerMedia(receivedUpToMs = 10))
        assertEquals(1, messages.expirePeerMedia(receivedUpToMs = 11))

        assertEquals(MediaState.BROKEN, messages.media(id(1))?.state)
        assertEquals(listOf<String?>("0"), driver.rows("SELECT count(*) FROM media_part"))
        assertEquals(0, messages.expirePeerMedia(receivedUpToMs = 1_000), "final")
        assertEquals(emptyList(), messages.pendingAcks(peer), "nothing tells the sender that they are here")
        assertEquals(PartResult.Late, messages.applyPeerPart(part(1), ::sha256, ::isPhoto, staleUpToMs = 0))
        assertEquals(emptyList(), messages.pendingAcks(peer))
    }

    private suspend fun DefaultMessageDao.messageAgain(chat: Long, atMs: Long, sender: ByteArray = peer) =
        insertIncomingMedia(
            NewIncoming(id(1), chat, sender, senderSeq = 1, sentAtMs = 10, receivedAtMs = atMs, body = "", hops = 0),
            voice(),
        ) {
            99
        }

    @Test
    fun theFirstMessageOpensABrokenNoteForAnotherWaitAtItsPlace() = runTest {
        val (chats, messages) = daos()
        val chat = chats.ensurePrivateChat(peer, 1)
        messages.incomingVoice(chat)
        messages.applyPeerPart(part(0), ::sha256, ::isPhoto, staleUpToMs = 0)
        messages.expirePeerMedia(receivedUpToMs = 11)
        database.readAll(chat, tellPeer = false)
        assertFalse(messages.messageAgain(chats.ensurePrivateChat(other, 1), 100, sender = other))
        assertEquals(MediaState.BROKEN, messages.media(id(1))?.state, "somebody else's message with its id")

        assertFalse(messages.messageAgain(chat, 100), "no new message")

        assertEquals(MediaState.RECEIVING, messages.media(id(1))?.state)
        assertEquals(listOf(id(1)).asLists(), messages.pendingAcks(peer).asLists())
        assertEquals(
            listOf<String?>("10 0"),
            driver.rows("SELECT m.sort_key || ' ' || m.unread FROM private_message m"),
        )
        assertEquals(PartResult.Stored, messages.applyPeerPart(part(1), ::sha256, ::isPhoto, staleUpToMs = 99))
        assertEquals(0, messages.expirePeerMedia(receivedUpToMs = 99))
        assertEquals(PartResult.Complete, messages.applyPeerPart(part(0), ::sha256, ::isPhoto, staleUpToMs = 99))
        messages.messageAgain(chat, 200)
        assertContentEquals(content, messages.mediaContent(id(1)), "a whole one stays whole")
    }

    @Test
    fun theFirstMessageAgainKeepsThePartsThatAreHereAndStartsTheWaitAnew() = runTest {
        val (chats, messages) = daos()
        val chat = chats.ensurePrivateChat(peer, 1)
        messages.incomingVoice(chat)
        messages.applyPeerPart(part(0), ::sha256, ::isPhoto, staleUpToMs = 0)
        messages.messageAgain(chat, 100)
        assertEquals(0, messages.expirePeerMedia(receivedUpToMs = 99))
        assertEquals(PartResult.Complete, messages.applyPeerPart(part(1), ::sha256, ::isPhoto, staleUpToMs = 99))
    }

    @Test
    fun aDeletedNoteStaysDeletedWhenItIsSentAgain() = runTest {
        val (chats, messages) = daos()
        val chat = chats.ensurePrivateChat(peer, 1)
        messages.incomingVoice(chat)
        messages.expirePeerMedia(receivedUpToMs = 11)
        messages.deleteOnThisPhone(listOf(id(1)), nowMs = 50)

        assertFalse(messages.messageAgain(chat, 100))
        assertEquals(PartResult.Ignored, messages.applyPeerPart(part(0), ::sha256, ::isPhoto, staleUpToMs = 0))
        assertNull(messages.media(id(1)))
        assertEquals(emptyList(), database.messagesOf(chat))
    }

    /** Somebody else may owe an ack by the same id; only this sender's go. */
    @Test
    fun aBrokenNoteLeavesTheAcksOwedToOthers() = runTest {
        val (chats, messages) = daos()
        val chat = chats.ensurePrivateChat(peer, 1)
        messages.insertIncoming(NewIncoming(id(0x40), chats.ensurePrivateChat(other, 1), other, 1, 5, 5, "theirs", 0)) {
            5
        }
        messages.incomingVoice(chat)
        messages.applyPeerPart(part(0), ::sha256, ::isPhoto, staleUpToMs = 0)
        messages.expirePeerMedia(receivedUpToMs = 11)
        assertEquals(listOf(id(0x40)).asLists(), messages.pendingAcks(other).asLists())
    }

    @Test
    fun aPartAfterItsNotesWaitIsNeitherStoredNorAckedAndTheNoteIsBroken() = runTest {
        val (chats, messages) = daos()
        val chat = chats.ensurePrivateChat(peer, 1)
        messages.incomingVoice(chat)
        messages.deletePendingAcks(peer, messages.pendingAcks(peer))

        assertEquals(PartResult.Late, messages.applyPeerPart(part(0), ::sha256, ::isPhoto, staleUpToMs = 11))

        assertEquals(MediaState.BROKEN, messages.media(id(1))?.state)
        assertEquals(listOf<String?>("0"), driver.rows("SELECT count(*) FROM media_part"))
        assertEquals(emptyList(), messages.pendingAcks(peer))
    }

    @Test
    fun aWholeNoteAndAnOwnNoteAreNotBrokenByTheWait() = runTest {
        val (chats, messages) = daos()
        val chat = chats.ensurePrivateChat(peer, 1)
        messages.incomingVoice(chat)
        messages.applyPeerPart(part(0), ::sha256, ::isPhoto, staleUpToMs = 0)
        messages.applyPeerPart(part(1), ::sha256, ::isPhoto, staleUpToMs = 0)
        val own = chats.ensurePrivateChat(other, 1)
        messages.insertOutgoingMedia(
            NewOutgoing(id(2), own, other, "", 10, 999, MessageStatus.SENDING),
            voice(),
            chunks.mapIndexed { i, data -> NewPart(i, id(0x50 + i), data) },
            encodeMessage = { byteArrayOf(0x13) },
            encodePart = { byteArrayOf(0x14) },
        )

        assertEquals(0, messages.expirePeerMedia(receivedUpToMs = Long.MAX_VALUE))
        assertEquals(MediaState.COMPLETE, messages.media(id(1))?.state)
        assertEquals(MediaState.COMPLETE, messages.media(id(2))?.state)
    }

    @Test
    fun aPartFromSomeoneElseOrOutOfRangeIsNeitherStoredNorAcked() = runTest {
        val (chats, messages) = daos()
        val chat = chats.ensurePrivateChat(peer, 1)
        chats.ensurePrivateChat(other, 1)
        messages.incomingVoice(chat)

        assertEquals(
            PartResult.Refused,
            messages.applyPeerPart(part(0, sender = other), ::sha256, ::isPhoto, staleUpToMs = 0),
        )
        assertEquals(
            PartResult.Refused,
            messages.applyPeerPart(
                part(0).let { PeerPart(it.partId, it.messageId, peer, 5, it.data, 12) },
                ::sha256,
                ::isPhoto,
                staleUpToMs = 0,
            ),
        )
        assertEquals(MediaState.RECEIVING, messages.media(id(1))?.state)
        assertEquals(
            listOf(emptyList(), listOf(id(1)).asLists()),
            listOf(other, peer).map { messages.pendingAcks(it).asLists() },
        )
    }
}
