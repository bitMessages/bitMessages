package com.yet1other.bit.database.message

import app.cash.sqldelight.async.coroutines.synchronous
import app.cash.sqldelight.driver.jdbc.sqlite.JdbcSqliteDriver
import com.yet1other.bit.common.AppDispatchers
import com.yet1other.bit.database.AppDatabase
import com.yet1other.bit.database.chat.DefaultChatDao
import com.yet1other.bit.database.foreignKeysOn
import com.yet1other.bit.database.message.model.AlbumPlace
import com.yet1other.bit.database.message.model.MediaState
import com.yet1other.bit.database.message.model.MessageStatus
import com.yet1other.bit.database.message.model.NewIncoming
import com.yet1other.bit.database.message.model.NewMedia
import com.yet1other.bit.database.message.model.NewOutgoing
import com.yet1other.bit.database.message.model.NewOwnPhoto
import com.yet1other.bit.database.message.model.NewPart
import com.yet1other.bit.database.message.model.NewPhoto
import com.yet1other.bit.database.message.model.PartResult
import com.yet1other.bit.database.message.model.PeerPart
import com.yet1other.bit.database.message.model.SentAgain
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest

/**
 * Photos in a private chat (ADR-049): an album in one transaction, its messages built from their rows, and the check of
 * a whole one.
 */
class PhotoDaoTest {
    private val driver =
        JdbcSqliteDriver(JdbcSqliteDriver.IN_MEMORY, foreignKeysOn()).also {
            AppDatabase.Schema.synchronous().create(it)
        }
    private val database = AppDatabase(driver)
    private val peer = ByteArray(8) { 7 }

    private fun TestScope.daos(): Pair<DefaultChatDao, DefaultMessageDao> {
        val dispatchers = AppDispatchers(io = StandardTestDispatcher(testScheduler))
        return DefaultChatDao(database, dispatchers) to DefaultMessageDao(database, dispatchers)
    }

    private fun id(n: Int) = ByteArray(16) { n.toByte() }

    private fun media(album: AlbumPlace? = null) =
        NewMedia("image/jpeg", size = 3, parts = 2, sha256 = ByteArray(32), photo = NewPhoto(640, 480, "LEHV6n", album))

    /** Photo [n] of two parts: 0x40 + 2n and the next id. */
    private fun photo(n: Int, chat: Long, caption: String = "", album: AlbumPlace? = AlbumPlace(-9, n, 3)) =
        NewOwnPhoto(
            NewOutgoing(id(1 + n), chat, peer, caption, 10, 999, MessageStatus.QUEUED),
            media(album),
            listOf(NewPart(0, id(0x40 + 2 * n), byteArrayOf(1, 2)), NewPart(1, id(0x41 + 2 * n), byteArrayOf(3))),
        )

    private val encodePart = { message: NewOutgoing, part: NewPart ->
        byteArrayOf(0x14, message.messageId[0], part.index.toByte())
    }

    @Test
    fun anAlbumQueuesItsMessagesFirstAndThenThePartsInOrder() = runTest {
        val (chats, messages) = daos()
        val chat = chats.ensurePrivateChat(peer, 1)

        messages.insertOutgoingPhotos(List(3) { photo(it, chat, if (it == 0) "hello" else "") }, encodePart)

        assertEquals(
            listOf(1, 2, 3, 0x40, 0x41, 0x42, 0x43, 0x44, 0x45),
            messages.openOutbox().map { it.message_id[0].toInt() },
        )
        val sent = assertNotNull(messages.outgoingForSend(id(1)))
        assertEquals(
            "hello|640|480|LEHV6n|-9|0|3|3|2",
            sent.run { "$body|$width|$height|$blurhash|$album_id|$album_index|$album_count|$size|$parts" },
        )
        assertEquals(listOf(1L, 2L, 3L), List(3) { messages.outgoingForSend(id(1 + it))?.sender_seq })
        assertNull(messages.eventToSend(id(1)), "the message goes as its row is")
        val part = assertNotNull(messages.eventToSend(id(0x43)))
        assertEquals(KIND_PHOTO_PART, part.kind)
        assertContentEquals(byteArrayOf(0x14, 2, 1), part.payload)
    }

    /** As a text does: up in the list, out of the archive, and the peer is no stranger any more. */
    @Test
    fun anAlbumIsAMessageOfItsChat() = runTest {
        val (chats, messages) = daos()
        val chat = chats.ensurePrivateChat(peer, 1)
        chats.setArchived(listOf(chat), on = true)
        suspend fun row() =
            chats.chatSummaries().first().single().let { Triple(it.archived, it.user_wrote, it.last_activity) }
        assertEquals(Triple(1L, 0L, 1L), row())

        messages.insertOutgoingPhotos(listOf(photo(0, chat), photo(1, chat)), encodePart)

        assertEquals(Triple(0L, 1L, 10L), row())
    }

    @Test
    fun anAlbumThatDoesNotFitWholeLeavesNothing() = runTest {
        val (chats, messages) = daos()
        val chat = chats.ensurePrivateChat(peer, 1)

        assertFails {
            messages.insertOutgoingPhotos(listOf(photo(0, chat), photo(1, chat), photo(1, chat)), encodePart)
        }

        assertEquals(emptyList(), messages.openOutbox())
        assertNull(messages.media(id(1)))
    }

    @Test
    fun aPhotoItsPeerDoesNotTakeIsNotNotedAsTried() = runTest {
        val (chats, messages) = daos()
        messages.insertOutgoingPhotos(listOf(photo(0, chats.ensurePrivateChat(peer, 1), album = null)), encodePart)

        assertNotNull(messages.outgoingForSend(id(1)) { photo -> !photo })
        assertEquals(0, messages.outgoingForSend(id(1))?.attempts)
        assertEquals(1, messages.outgoingForSend(id(1))?.attempts)
    }

    @Test
    fun afterItsTimeAPhotoFailsWholeAndSendAgainOpensAllOfIt() = runTest {
        val (chats, messages) = daos()
        val chat = chats.ensurePrivateChat(peer, 1)
        messages.insertOutgoingPhotos(listOf(photo(0, chat), photo(1, chat)), encodePart)
        listOf(1, 0x40, 0x41, 0x42).forEach { messages.markDelivered(id(it), atMs = 20) }

        assertEquals(listOf(2, 0x43), messages.expireOwn(999).map { it[0].toInt() }, "the first is Delivered")
        assertNull(messages.outgoingForSend(id(2)))

        val again =
            messages.sendAgain(
                chat,
                id(2),
                2_000,
                { true },
                { MessageStatus.QUEUED },
                { _, _ -> error("built when it is sent") },
            ) {
                byteArrayOf(9, it.index.toByte())
            }

        assertEquals(listOf(2, 0x42, 0x43), assertIs<SentAgain.Waits>(again).entries.map { it[0].toInt() })
        assertEquals(640, messages.outgoingForSend(id(2))?.width)
        assertContentEquals(byteArrayOf(9, 0), messages.eventToSend(id(0x42))?.payload)
    }

    private suspend fun DefaultMessageDao.incoming(chat: Long) =
        insertIncomingMedia(
            NewIncoming(id(1), chat, peer, senderSeq = 1, sentAtMs = 10, receivedAtMs = 11, body = "hi", hops = 0),
            media(AlbumPlace(5, 1, 2)),
        ) {
            10
        }

    private fun part(index: Int, data: ByteArray) =
        PeerPart(id(0x40 + index), id(1), peer, index, data, receivedAtMs = 12)

    @Test
    fun aWholePhotoIsCheckedOnceWithTheSizeItClaims() = runTest {
        val (chats, messages) = daos()
        messages.incoming(chats.ensurePrivateChat(peer, 1))
        val asked = mutableListOf<String>()
        val isPhoto = { content: ByteArray, width: Int, height: Int -> asked.add("${content.toList()} $width $height") }

        assertEquals(
            PartResult.Stored,
            messages.applyPeerPart(part(1, byteArrayOf(3)), { ByteArray(32) }, isPhoto, staleUpToMs = 0),
        )
        assertEquals(
            PartResult.Complete,
            messages.applyPeerPart(part(0, byteArrayOf(1, 2)), { ByteArray(32) }, isPhoto, staleUpToMs = 0),
        )

        assertEquals(listOf("[1, 2, 3] 640 480"), asked)
        assertEquals(
            "5 1/2",
            database.mediaQueries.photoOf(id(1)).executeAsOne().run { "$album_id $album_index/$album_count" },
        )
    }

    @Test
    fun withoutRoomANewPartIsNeitherStoredNorAckedAndACopyIsAcked() = runTest {
        val (chats, messages) = daos()
        messages.incoming(chats.ensurePrivateChat(peer, 1))
        suspend fun part(index: Int, vararg data: Byte, room: Boolean) =
            messages.applyPeerPart(part(index, data), { ByteArray(32) }, { _, _, _ -> true }, staleUpToMs = 0) { room }

        assertEquals(PartResult.Stored, part(0, 1, 2, room = true))
        messages.deletePendingAcks(peer, messages.pendingAcks(peer))
        assertEquals(PartResult.NoSpace, part(1, 3, room = false))
        assertEquals(emptyList(), messages.pendingAcks(peer))
        assertEquals(1, database.mediaQueries.partCount(id(1)).executeAsOne())

        assertEquals(PartResult.Ignored, part(0, 1, 2, room = false))
        assertEquals(listOf(0x40), messages.pendingAcks(peer).map { it[0].toInt() })
        assertEquals(PartResult.Complete, part(1, 3, room = true))
    }

    /** ADR-049 §4 names photos and files: a voice note is small and arrives also then. */
    @Test
    fun aVoiceNoteIsNotAskedForRoom() = runTest {
        val (chats, messages) = daos()
        messages.insertIncomingMedia(
            NewIncoming(
                id(1),
                chats.ensurePrivateChat(peer, 1),
                peer,
                senderSeq = 1,
                sentAtMs = 10,
                receivedAtMs = 11,
                body = "",
                hops = 0,
            ),
            NewMedia(
                "audio/opus",
                size = 1,
                parts = 1,
                sha256 = ByteArray(32),
                codec = 2,
                durationMs = 20,
                waveform = byteArrayOf(1),
            ),
        ) {
            10
        }
        assertEquals(
            PartResult.Complete,
            messages.applyPeerPart(part(0, byteArrayOf(1)), { ByteArray(32) }, { _, _, _ -> false }, staleUpToMs = 0) {
                false
            },
        )
    }

    @Test
    fun aPhotoThatFailsTheCheckIsBrokenAndItsLastPartNotAcked() = runTest {
        val (chats, messages) = daos()
        messages.incoming(chats.ensurePrivateChat(peer, 1))
        messages.applyPeerPart(part(0, byteArrayOf(1, 2)), { ByteArray(32) }, { _, _, _ -> false }, staleUpToMs = 0)

        assertEquals(
            PartResult.Broken,
            messages.applyPeerPart(part(1, byteArrayOf(3)), { ByteArray(32) }, { _, _, _ -> false }, staleUpToMs = 0),
        )

        assertEquals(MediaState.BROKEN, messages.media(id(1))?.state)
        assertNull(messages.mediaContent(id(1)))
        assertEquals(listOf(1), messages.pendingAcks(peer).map { it[0].toInt() }, "only the message")
    }
}
