package com.yet1other.bit.data.outbox

import app.cash.turbine.test
import com.yet1other.bit.common.AppDispatchers
import com.yet1other.bit.common.bytes.toHex
import com.yet1other.bit.data.peer.toDomain
import com.yet1other.bit.database.AppDatabase
import com.yet1other.bit.database.di.DatabaseDaos
import com.yet1other.bit.database.driver.DriverResult
import com.yet1other.bit.database.file.model.FileEventSource
import com.yet1other.bit.database.file.model.NewFile
import com.yet1other.bit.database.file.model.StoredAt
import com.yet1other.bit.database.message.model.AlbumPlace
import com.yet1other.bit.database.message.model.MessageStatus
import com.yet1other.bit.database.message.model.NewMedia
import com.yet1other.bit.database.message.model.NewOutgoing
import com.yet1other.bit.database.message.model.NewOwnPhoto
import com.yet1other.bit.database.message.model.NewPart
import com.yet1other.bit.database.message.model.NewPhoto
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.domain.chat.model.DeliveryStatus
import com.yet1other.bit.domain.chat.model.MessageKey
import com.yet1other.bit.domain.outbox.OutboxContent
import com.yet1other.bit.domain.outbox.OutboxItem
import com.yet1other.bit.domain.outbox.SendAgainResult
import com.yet1other.bit.messaging.Messaging
import com.yet1other.bit.messaging.OutboxControl
import com.yet1other.bit.messaging.model.MessageId
import com.yet1other.bit.messaging.model.VoiceNote
import com.yet1other.bit.testing.inMemoryDatabaseDriverFactory
import com.yet1other.bit.transport.PeerId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest

/** Over a real database, on the JVM and on iOS. */
class DefaultOutboxRepositoryTest {
    private val peer = PeerId(7)
    private val nearby = MutableStateFlow(emptySet<PeerId>())
    private val asked = mutableListOf<Pair<Long, MessageId>>()
    private var answer = SendAgainResult.Queued

    private val messaging =
        object : Messaging {
            override val nearby = this@DefaultOutboxRepositoryTest.nearby
            override val typing = MutableStateFlow(emptySet<PeerId>())

            override suspend fun sendText(chatId: Long, text: String, replyTo: MessageId?) = error("sendText")

            override suspend fun sendVoice(chatId: Long, note: VoiceNote, replyTo: MessageId?) = error("sendVoice")

            override suspend fun setReactions(target: MessageId, emoji: List<String>) = error("setReactions")

            override suspend fun deleteMessages(ids: List<MessageId>, forEveryone: Boolean) = error("deleteMessages")

            override suspend fun markReadUpTo(chatId: Long, upTo: MessageId) = error("markReadUpTo")

            override suspend fun setTyping(chatId: Long, typing: Boolean) = error("setTyping")

            override suspend fun chatWith(peer: PeerId) = error("chatWith")
        }
    private val control =
        object : OutboxControl {
            override suspend fun sendAgain(chatId: Long, id: MessageId): SendAgainResult {
                asked += chatId to id
                return answer
            }
        }

    private fun id(n: Int) = ByteArray(16) { n.toByte() }

    private fun at(ms: Long) = Instant.fromEpochMilliseconds(ms)

    @Test
    fun theItemsFollowTheMessagesAndThePeer() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val dispatchers = AppDispatchers(default = dispatcher, io = dispatcher, unconfined = dispatcher)
        val daos =
            DatabaseDaos.create(
                AppDatabase((inMemoryDatabaseDriverFactory().create() as DriverResult.Ok).driver),
                dispatchers,
            )
        val chat = daos.chats.ensurePrivateChat(peer.toBytes(), 1)
        DefaultOutboxRepository(daos.messages, messaging, control, dispatchers).items.test {
            assertEquals(emptyList(), awaitItem())

            daos.messages.insertOutgoing(
                NewOutgoing(id(1), chat, peer.toBytes(), "hi", 10, 1_000, MessageStatus.QUEUED),
            )
            val text =
                OutboxItem(
                    MessageKey(id(1).toHex()),
                    ChatId(chat),
                    peer.toDomain(),
                    nearby = false,
                    OutboxContent.Text("hi"),
                    DeliveryStatus.Queued,
                    at(10),
                    at(1_000),
                )
            assertEquals(listOf(text), awaitItem())
            nearby.value = setOf(peer)
            assertEquals(listOf(text.copy(nearby = true)), awaitItem())

            daos.messages.insertOutgoingMedia(
                NewOutgoing(id(2), chat, peer.toBytes(), "", 20, 2_000, MessageStatus.SENDING),
                NewMedia("audio/opus", 1, 1, ByteArray(32), codec = 2, durationMs = 3_000, waveform = byteArrayOf(1)),
                listOf(NewPart(0, id(3), byteArrayOf(1))),
                encodeMessage = { byteArrayOf(1) },
                encodePart = { byteArrayOf(1) },
            )
            val voice =
                text.copy(
                    key = MessageKey(id(2).toHex()),
                    nearby = true,
                    content = OutboxContent.Voice(3.seconds),
                    status = DeliveryStatus.Sending,
                    sentAt = at(20),
                    expiresAt = at(2_000),
                )
            assertEquals(listOf(text.copy(nearby = true), voice), awaitItem())

            daos.messages.markDelivered(id(3), 30) // the part: nothing shown changes
            daos.chats.setMuted(listOf(chat), true)
            testScheduler.advanceUntilIdle()
            expectNoEvents()

            daos.messages.expireOwn(1_000)
            assertEquals(listOf(DeliveryStatus.Failed, DeliveryStatus.Sending), awaitItem().map { it.status })
            daos.messages.markDelivered(id(2), 40)
            assertEquals(listOf("Text(***)"), awaitItem().map { it.content.toString() })
        }
    }

    @Test
    fun aPhotoIsAPhotoWithAndWithoutACaption() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val dispatchers = AppDispatchers(default = dispatcher, io = dispatcher, unconfined = dispatcher)
        val daos =
            DatabaseDaos.create(
                AppDatabase((inMemoryDatabaseDriverFactory().create() as DriverResult.Ok).driver),
                dispatchers,
            )
        val chat = daos.chats.ensurePrivateChat(peer.toBytes(), 1)
        val album =
            listOf("the sea", "").mapIndexed { n, caption ->
                NewOwnPhoto(
                    NewOutgoing(id(1 + n), chat, peer.toBytes(), caption, 10, 1_000, MessageStatus.QUEUED),
                    NewMedia(
                        "image/jpeg",
                        1,
                        1,
                        ByteArray(32),
                        photo = NewPhoto(24, 16, "LEHV6nWB2yk8", AlbumPlace(5, n, 2)),
                    ),
                    listOf(NewPart(0, id(11 + n), byteArrayOf(1))),
                )
            }
        daos.messages.insertOutgoingPhotos(album) { _, _ -> byteArrayOf(1) }
        DefaultOutboxRepository(daos.messages, messaging, control, dispatchers).items.test {
            assertEquals(
                listOf(OutboxContent.Photo("the sea"), OutboxContent.Photo("")),
                awaitItem().map { it.content },
            )

            daos.messages.markDelivered(id(12), 30) // the part of the second, whose message still waits
            daos.messages.expireOwn(1_000)
            val failed = awaitItem()
            assertEquals(List(2) { DeliveryStatus.Failed }, failed.map { it.status })
            assertEquals(OutboxContent.Photo(""), failed.last().content)
        }
    }

    @Test
    fun aFileIsThereWithItsNameUntilItsOfferArrivedOrWasTakenBack() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val dispatchers = AppDispatchers(default = dispatcher, io = dispatcher, unconfined = dispatcher)
        val daos =
            DatabaseDaos.create(
                AppDatabase((inMemoryDatabaseDriverFactory().create() as DriverResult.Ok).driver),
                dispatchers,
            )
        val chat = daos.chats.ensurePrivateChat(peer.toBytes(), 1)
        for ((n, caption) in listOf("read this", "", "").withIndex()) {
            daos.files.offer(
                NewOutgoing(id(1 + n), chat, peer.toBytes(), caption, 10L + n, 1_000, MessageStatus.QUEUED),
                NewFile(
                    id(11 + n),
                    "$n.pdf",
                    10,
                    ByteArray(32),
                    ByteArray(32),
                    1_024,
                    version = 1,
                    expiresAtMs = 1_000,
                ),
                StoredAt("s$n", ByteArray(32)),
            ) {
                byteArrayOf(1)
            }
        }
        val events = FileEventSource(1, 1_000, { id(9) }) { _, _, _, _ -> byteArrayOf(1) }
        DefaultOutboxRepository(daos.messages, messaging, control, dispatchers).items.test {
            val waiting = awaitItem()
            assertEquals(
                listOf(
                    OutboxContent.File("0.pdf", "read this"),
                    OutboxContent.File("1.pdf", ""),
                    OutboxContent.File("2.pdf", ""),
                ),
                waiting.map { it.content },
            )
            assertEquals(at(1_000), waiting.first().expiresAt)

            daos.messages.markDelivered(id(11), 30)
            assertEquals(2, awaitItem().size)
            daos.files.cancel(chat, id(2), events)
            assertEquals(
                listOf("File(***)" to DeliveryStatus.Queued),
                awaitItem().map { it.content.toString() to it.status },
            )
            daos.messages.expireOwn(1_000)
            assertEquals(DeliveryStatus.Failed, awaitItem().single().status)
        }
    }

    @Test
    fun sendAgainSaysWhatMessagingSaid() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val dispatchers = AppDispatchers(default = dispatcher, io = dispatcher, unconfined = dispatcher)
        val daos =
            DatabaseDaos.create(
                AppDatabase((inMemoryDatabaseDriverFactory().create() as DriverResult.Ok).driver),
                dispatchers,
            )
        val repository = DefaultOutboxRepository(daos.messages, messaging, control, dispatchers)

        assertEquals(SendAgainResult.Queued, repository.sendAgain(ChatId(4), MessageKey(id(1).toHex())))
        for (no in listOf(SendAgainResult.NotInOutbox, SendAgainResult.TooOld)) {
            answer = no
            assertEquals(no, repository.sendAgain(ChatId(4), MessageKey(id(1).toHex())))
        }
        assertEquals(SendAgainResult.NotInOutbox, repository.sendAgain(ChatId(4), MessageKey("no id")))
        assertEquals(List(3) { 4L to MessageId.of(id(1)) }, asked)
    }
}
