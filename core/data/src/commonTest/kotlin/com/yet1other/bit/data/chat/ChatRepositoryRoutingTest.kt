package com.yet1other.bit.data.chat

import com.yet1other.bit.common.AppDispatchers
import com.yet1other.bit.common.bytes.toHex
import com.yet1other.bit.common.state.WallClock
import com.yet1other.bit.data.chat.history.DefaultChatHistoryRepository
import com.yet1other.bit.data.chat.history.messagesOf
import com.yet1other.bit.data.live.NoGroups
import com.yet1other.bit.data.live.NoLiveChat
import com.yet1other.bit.data.live.NoVault
import com.yet1other.bit.data.saved.SavedChat
import com.yet1other.bit.data.settings.FakeSettingsRepository
import com.yet1other.bit.data.space
import com.yet1other.bit.database.AppDatabase
import com.yet1other.bit.database.di.DatabaseDaos
import com.yet1other.bit.database.driver.DriverResult
import com.yet1other.bit.database.message.model.MessageStatus
import com.yet1other.bit.database.message.model.NewIncoming
import com.yet1other.bit.database.message.model.NewMedia
import com.yet1other.bit.database.message.model.NewOutgoing
import com.yet1other.bit.database.message.model.NewPhoto
import com.yet1other.bit.database.message.model.OwnEdit
import com.yet1other.bit.database.message.model.PeerPart
import com.yet1other.bit.domain.audio.EncodedVoice
import com.yet1other.bit.domain.chat.model.ChatHeader
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.domain.chat.model.ChatMessage
import com.yet1other.bit.domain.chat.model.DeleteMessagesResult
import com.yet1other.bit.domain.chat.model.EditResult
import com.yet1other.bit.domain.chat.model.MessageKey
import com.yet1other.bit.domain.chat.model.MessageVoice
import com.yet1other.bit.domain.chat.model.SendResult
import com.yet1other.bit.domain.chat.model.SetReactionsResult
import com.yet1other.bit.domain.chat.model.VoiceState
import com.yet1other.bit.domain.photo.Photo
import com.yet1other.bit.messaging.Messaging
import com.yet1other.bit.messaging.model.DeleteMessagesResult as Deleted
import com.yet1other.bit.messaging.model.EditTextResult
import com.yet1other.bit.messaging.model.MessageId
import com.yet1other.bit.messaging.model.SendFileResult
import com.yet1other.bit.messaging.model.SendPhotosResult
import com.yet1other.bit.messaging.model.SendTextResult
import com.yet1other.bit.messaging.model.SendVoiceResult
import com.yet1other.bit.messaging.model.SetReactionsResult as Reacted
import com.yet1other.bit.messaging.model.VoiceNote
import com.yet1other.bit.testing.inMemoryDatabaseDriverFactory
import com.yet1other.bit.transport.PeerId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Instant
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

/**
 * Where a call for one chat goes: Saved messages stay in their own store, a private chat goes to messaging, and a
 * message of another chat goes nowhere. The chats and messages are in a real database.
 */
class ChatRepositoryRoutingTest {
    private val saved = FakeSavedChat()
    private val messaging = FakeMessaging()

    private class Fixture(
        val repository: DefaultChatRepository,
        val chatA: ChatId,
        val chatB: ChatId,
        val daos: DatabaseDaos,
        val history: DefaultChatHistoryRepository,
    )

    /** Two private chats, each with one own message: [KEY_A] in A and [KEY_B] in B. */
    private suspend fun TestScope.fixture(): Fixture {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val dispatchers = AppDispatchers(default = dispatcher, io = dispatcher, unconfined = dispatcher)
        val database = AppDatabase((inMemoryDatabaseDriverFactory().create() as DriverResult.Ok).driver)
        val daos = DatabaseDaos.create(database, dispatchers)
        suspend fun chatWith(n: Int): ChatId {
            val peer = ByteArray(8) { n.toByte() }
            val chat = daos.chats.ensurePrivateChat(peer, 1)
            daos.messages.insertOutgoing(NewOutgoing(id(n), chat, peer, "mine", 10, 999, MessageStatus.SENDING))
            return ChatId(chat)
        }
        val chatA = chatWith(1)
        val chatB = chatWith(2)
        val repository =
            DefaultChatRepository(
                daos.chats,
                daos.messages,
                messaging,
                FakeSettingsRepository(),
                saved,
                NoLiveChat,
                NoGroups,
                NoVault,
                dispatchers,
            ) {
                0
            }
        val history =
            DefaultChatHistoryRepository(
                daos.history,
                daos.messages,
                daos.events,
                messaging,
                FakeSettingsRepository(),
                saved,
                NoLiveChat,
                NoGroups,
                space(),
                dispatchers,
                WallClock { 1 },
            )
        return Fixture(repository, chatA, chatB, daos, history)
    }

    @Test
    fun aDeleteTakesOnlyMessagesOfItsChat() = runTest {
        val f = fixture()

        assertEquals(
            DeleteMessagesResult.Committed(0),
            f.repository.deleteMessages(f.chatA, listOf(KEY_B), forEveryone = true),
        )
        assertEquals(emptyList(), messaging.deletes, "a message of B does not reach messaging through A")

        f.repository.deleteMessages(f.chatA, listOf(KEY_A, KEY_B, MessageKey("no id"), KEY_A), forEveryone = false)
        assertEquals(listOf(listOf(MessageId.of(id(1))) to false), messaging.deletes)
        assertEquals(emptyList(), saved.deletes, "a private delete does not touch Saved messages")
    }

    @Test
    fun aDeleteSaysWhatMessagingSaid() = runTest {
        val f = fixture()

        messaging.deleted = Deleted.Committed(1)
        assertEquals(
            DeleteMessagesResult.Committed(1),
            f.repository.deleteMessages(f.chatA, listOf(KEY_A), forEveryone = true),
        )
        messaging.deleted = Deleted.NotOwn
        assertEquals(
            DeleteMessagesResult.NotOwn,
            f.repository.deleteMessages(f.chatA, listOf(KEY_A), forEveryone = true),
        )
    }

    @Test
    fun aSavedDeleteNeverReachesMessaging() = runTest {
        val f = fixture()

        assertEquals(
            DeleteMessagesResult.Committed(1),
            f.repository.deleteMessages(SAVED, listOf(KEY_A, KEY_B), forEveryone = true),
        )

        assertEquals(listOf(listOf(KEY_A, KEY_B)), saved.deletes)
        assertEquals(emptyList(), messaging.deletes)
    }

    @Test
    fun reactionsGoOnlyToAMessageOfTheirChat() = runTest {
        val f = fixture()
        messaging.reacted = Reacted.Unchanged

        for (key in listOf(KEY_B, MessageKey("no id"), MessageKey("7f".repeat(16)))) {
            assertEquals(SetReactionsResult.NoSuchMessage, f.repository.setReactions(f.chatA, key, listOf("👍")))
        }
        assertEquals(SetReactionsResult.Committed, f.repository.setReactions(SAVED, KEY_A, listOf("👍")))
        assertEquals(listOf(KEY_A to listOf("👍")), saved.reactions)
        assertEquals(emptyList(), messaging.reactions, "none of them reaches messaging")

        assertEquals(SetReactionsResult.Unchanged, f.repository.setReactions(f.chatA, KEY_A, listOf("👍")))
        assertEquals(listOf(MessageId.of(id(1)) to listOf("👍")), messaging.reactions)
    }

    @Test
    fun reactionsSayWhatMessagingSaid() = runTest {
        val f = fixture()
        val said =
            mapOf(
                Reacted.Committed(MessageId(0, 1)) to SetReactionsResult.Committed,
                Reacted.Unchanged to SetReactionsResult.Unchanged,
                Reacted.NoSuchMessage to SetReactionsResult.NoSuchMessage,
                Reacted.Invalid to SetReactionsResult.Invalid,
            )
        for ((from, to) in said) {
            messaging.reacted = from
            assertEquals(to, f.repository.setReactions(f.chatA, KEY_A, listOf("👍")))
        }
    }

    @Test
    fun anEditGoesToItsOwnStoreAndSaysWhatItSaid() = runTest {
        val f = fixture()
        val said =
            mapOf(
                EditTextResult.Done to EditResult.Done,
                EditTextResult.Invalid to EditResult.Invalid,
                EditTextResult.NotAllowed to EditResult.NotAllowed,
                EditTextResult.NoSuchMessage to EditResult.Gone,
            )
        assertEquals(EditTextResult.entries.toSet(), said.keys)
        for ((from, to) in said) {
            messaging.edited = from
            assertEquals(to, f.repository.editText(f.chatA, KEY_A, "new"))
        }
        assertEquals(
            Triple(f.chatA.value, MessageId.of(id(1)), "new"),
            messaging.edits.distinct().single(),
            "with its chat: messaging checks it",
        )
        messaging.edits.clear()

        assertEquals(EditResult.Gone, f.repository.editText(f.chatA, MessageKey("no id"), "new"))
        assertEquals(EditResult.Done, f.repository.editText(SAVED, KEY_A, "new"))
        assertEquals(listOf(KEY_A to "new"), saved.edits)
        assertEquals(emptyList(), messaging.edits)
    }

    /** What a screen shows of an edit: the chat row, the bubble, its info and the Outbox. */
    @Test
    fun anOwnEditShowsEverywhereAndWaitsUntilItIsAcked() = runTest {
        val f = fixture()
        val rows = mutableListOf<String?>()
        backgroundScope.launch {
            f.repository.chats().collect { list -> rows += list.single { it.id == f.chatA }.lastMessage?.text }
        }
        runCurrent()
        f.daos.messages.markDelivered(id(1), atMs = 15)
        val event = id(0x60)

        f.daos.messages.editOwn(OwnEdit(f.chatA.value, id(1), "new", event, 20, 999), { true }, { 20 }) { _, _ ->
            byteArrayOf(1)
        }
        runCurrent()

        assertEquals(listOf<String?>("mine", "new"), rows.distinct())
        assertEquals("new" to true, f.history.messagesOf(f.chatA).single().let { it.text to it.edited })
        suspend fun details() = f.repository.messageDetails(f.chatA, KEY_A)!!
        assertEquals(Instant.fromEpochMilliseconds(20) to true, details().let { it.editedAt to it.editWaiting })
        f.daos.messages.markDelivered(event, atMs = 30)
        assertEquals(Instant.fromEpochMilliseconds(20) to false, details().let { it.editedAt to it.editWaiting })
        assertEquals(null to false, f.repository.messageDetails(f.chatB, KEY_B)!!.let { it.editedAt to it.editWaiting })
        assertEquals(false, f.history.messagesOf(f.chatB).single().edited)
    }

    @Test
    fun aVoiceNoteGoesToMessagingOnlyFromAPrivateChatAndStaysHereInSaved() = runTest {
        val f = fixture()
        val voice = EncodedVoice(byteArrayOf(2, 0x11, 0x22), durationMs = 20, waveform = listOf(0, 255))

        assertEquals(SendResult.Committed, f.repository.sendVoice(SAVED, voice, replyTo = KEY_A))
        assertEquals(emptyList(), messaging.voices, "a voice note in Saved messages is never sent")
        assertEquals(listOf<Pair<EncodedVoice, MessageKey?>>(voice to KEY_A), saved.voices)

        assertEquals(SendResult.Committed, f.repository.sendVoice(f.chatA, voice, replyTo = KEY_A))
        val (chat, note, replyTo) = messaging.voices.single()
        assertEquals(f.chatA.value, chat)
        assertEquals(listOf<Byte>(2, 0x11, 0x22), note.frames.toList())
        assertEquals(20L to listOf(0, 255), note.durationMs to note.waveform)
        assertEquals(MessageId.of(id(1)), replyTo)
    }

    @Test
    fun aNoteShowsItsPartsAndPlaysWhatHasArrivedOnlyInItsChat() = runTest {
        val f = fixture()
        val peer = ByteArray(8) { 1 }
        val note = id(0x30)
        f.daos.messages.insertIncomingMedia(
            NewIncoming(
                note,
                f.chatA.value,
                peer,
                senderSeq = 1,
                sentAtMs = 20,
                receivedAtMs = 21,
                body = "",
                hops = 0,
            ),
            NewMedia(
                "audio/opus",
                size = 6,
                parts = 2,
                sha256 = ByteArray(32),
                codec = 2,
                durationMs = 40,
                waveform = byteArrayOf(9, -1),
            ),
        ) {
            20
        }
        f.daos.messages.applyPeerPart(
            PeerPart(id(0x31), note, peer, index = 0, data = byteArrayOf(2, 1, 2), receivedAtMs = 22),
            { ByteArray(32) },
            { _, _, _ -> true },
            staleUpToMs = 0,
        )

        val shown = f.history.messagesOf(f.chatA).single { it.key == MessageKey(note.toHex()) }
        assertEquals(
            MessageVoice(40.milliseconds, listOf(9, 255), VoiceState.Receiving, partsHere = 1, parts = 2),
            shown.voice,
        )
        assertEquals(null, f.history.messagesOf(f.chatA).single { it.key == KEY_A }.voice, "a text has none")

        assertEquals(listOf<Byte>(2, 1, 2), f.repository.voiceContent(f.chatA, MessageKey(note.toHex()))?.toList())
        assertEquals(null, f.repository.voiceContent(f.chatB, MessageKey(note.toHex())), "not through another chat")
        assertEquals(null, f.repository.voiceContent(f.chatA, KEY_A), "a text has none")
        assertEquals(
            null,
            f.repository.voiceContent(SAVED, MessageKey(note.toHex())),
            "Saved messages has its own notes only",
        )
    }

    @Test
    fun photosGoToMessagingOnlyFromAPrivateChat() = runTest {
        val f = fixture()
        val album = listOf(Photo(byteArrayOf(1), 2, 3, "LEHV6n"))

        assertEquals(SendResult.Committed, f.repository.sendPhotos(SAVED, album, "note", replyTo = KEY_A))
        assertEquals(emptyList(), messaging.photos, "a photo in Saved messages is never sent")
        assertEquals(listOf<Triple<List<Photo>, String, MessageKey?>>(Triple(album, "note", KEY_A)), saved.photos)

        assertEquals(SendResult.Committed, f.repository.sendPhotos(f.chatA, album, "hi", replyTo = KEY_A))
        assertEquals(Triple(album, "hi", MessageId.of(id(1))), messaging.photos.single())
        messaging.photosSent = SendPhotosResult.Invalid
        assertEquals(SendResult.Invalid, f.repository.sendPhotos(f.chatA, album))
        messaging.photosSent = SendPhotosResult.NoSuchChat
        assertEquals(SendResult.NoSuchChat, f.repository.sendPhotos(f.chatA, album))
    }

    @Test
    fun filesGoToMessagingOnlyFromAPrivateChat() = runTest {
        val f = fixture()

        assertEquals(SendResult.Committed, f.repository.sendFile(SAVED, "/tmp/a", "a.pdf", "note", replyTo = KEY_A))
        f.repository.acceptFile(SAVED, KEY_A)
        f.repository.cancelFile(SAVED, KEY_A)
        assertEquals("saved ${KEY_A.value}", f.repository.openableFile(SAVED, KEY_A))
        assertEquals(emptyList(), messaging.files, "a file in Saved messages is never sent")
        assertEquals(listOf(listOf<Any?>("/tmp/a", "a.pdf", "note", KEY_A)), saved.files)

        val id = MessageId.of(id(1))
        assertEquals(SendResult.Committed, f.repository.sendFile(f.chatA, "/tmp/a", "a.pdf", "hi", replyTo = KEY_A))
        f.repository.acceptFile(f.chatA, KEY_A)
        f.repository.cancelFile(f.chatA, KEY_A)
        f.repository.acceptFile(f.chatA, MessageKey("7f"))
        assertEquals<List<List<Any?>>>(
            listOf(
                listOf("send", "/tmp/a", "a.pdf", "hi", id),
                listOf("accept", f.chatA.value, id),
                listOf("cancel", f.chatA.value, id),
            ),
            messaging.files,
        )
        assertEquals("private ${f.chatA.value} $id", f.repository.openableFile(f.chatA, KEY_A))
        assertEquals(null, f.repository.openableFile(f.chatA, MessageKey("no id")))
        messaging.fileSent = SendFileResult.Invalid
        assertEquals(SendResult.Invalid, f.repository.sendFile(f.chatA, "/tmp/a", "a.pdf"))
        messaging.fileSent = SendFileResult.NoSuchChat
        assertEquals(SendResult.NoSuchChat, f.repository.sendFile(f.chatA, "/tmp/a", "a.pdf"))
    }

    /** ADR-060: the user blocks the peer of the chat. */
    @Test
    fun aSendToSomebodyBlockedIsNotAllowed() = runTest {
        val f = fixture()
        messaging.textSent = SendTextResult.Blocked
        messaging.voiceSent = SendVoiceResult.Blocked
        messaging.photosSent = SendPhotosResult.Blocked
        messaging.fileSent = SendFileResult.Blocked
        assertEquals(
            List(4) { SendResult.NotAllowed },
            listOf(
                f.repository.sendText(f.chatA, "hi"),
                f.repository.sendVoice(
                    f.chatA,
                    EncodedVoice(byteArrayOf(2, 0x11, 0x22), durationMs = 20, waveform = listOf(0)),
                ),
                f.repository.sendPhotos(f.chatA, listOf(Photo(byteArrayOf(1), 2, 3, "LEHV6n"))),
                f.repository.sendFile(f.chatA, "/tmp/a", "a.pdf"),
            ),
        )
    }

    @Test
    fun aPhotoIsReadOnlyWholeAndOnlyThroughItsChat() = runTest {
        val f = fixture()
        val peer = ByteArray(8) { 1 }
        val photo = id(0x30)
        val picture = id(0x33)
        val key = MessageKey(photo.toHex())
        f.daos.messages.insertIncomingMedia(
            NewIncoming(
                photo,
                f.chatA.value,
                peer,
                senderSeq = 1,
                sentAtMs = 20,
                receivedAtMs = 21,
                body = "",
                hops = 0,
            ),
            NewMedia("image/jpeg", size = 3, parts = 2, sha256 = ByteArray(32), photo = NewPhoto(2, 3, "LEHV6n")),
        ) {
            20
        }
        f.daos.messages.insertIncomingMedia(
            NewIncoming(
                picture,
                f.chatA.value,
                peer,
                senderSeq = 2,
                sentAtMs = 20,
                receivedAtMs = 21,
                body = "",
                hops = 0,
            ),
            NewMedia("image/jpeg", size = 1, parts = 1, sha256 = ByteArray(32)),
        ) {
            20
        }
        suspend fun part(n: Int, message: ByteArray, index: Int, vararg data: Byte) =
            f.daos.messages.applyPeerPart(
                PeerPart(id(n), message, peer, index, data, receivedAtMs = 22),
                { ByteArray(32) },
                { _, _, _ -> true },
                staleUpToMs = 0,
            )

        part(0x31, photo, 0, 1, 2)
        assertEquals(null, f.repository.photoContent(f.chatA, key), "a part is still missing")
        part(0x32, photo, 1, 3)
        part(0x34, picture, 0, 1)

        assertEquals(listOf<Byte>(1, 2, 3), f.repository.photoContent(f.chatA, key)?.toList())
        assertEquals(null, f.repository.photoContent(f.chatB, key), "not through another chat")
        assertEquals(null, f.repository.photoContent(SAVED, key))
        assertEquals(null, f.repository.photoContent(f.chatA, KEY_A), "a text")
        assertEquals(
            null,
            f.repository.photoContent(f.chatA, MessageKey(picture.toHex())),
            "a picture without the photo fields was not checked",
        )
        assertEquals(true, f.repository.chats().first().single { it.id == f.chatA }.lastMessage?.needsUpdate)
    }

    @Test
    fun contentThisBuildCannotOpenAsksForAnUpdateAndIsNoVoiceNote() = runTest {
        val f = fixture()
        val peer = ByteArray(8) { 1 }
        val laterCodec = id(0x40)
        val laterKind = id(0x41)
        f.daos.messages.insertIncomingMedia(
            NewIncoming(
                laterCodec,
                f.chatA.value,
                peer,
                senderSeq = 1,
                sentAtMs = 20,
                receivedAtMs = 21,
                body = "",
                hops = 0,
            ),
            NewMedia(
                "audio/opus",
                size = 6,
                parts = 2,
                sha256 = ByteArray(32),
                codec = 9,
                durationMs = 40,
                waveform = byteArrayOf(9),
            ),
        ) {
            20
        }
        f.daos.messages.insertIncomingMedia(
            NewIncoming(
                laterKind,
                f.chatA.value,
                peer,
                senderSeq = 2,
                sentAtMs = 22,
                receivedAtMs = 23,
                body = "",
                hops = 0,
            ),
            NewMedia("image/webp", size = 6, parts = 2, sha256 = ByteArray(32)),
        ) {
            22
        }

        val shown = f.history.messagesOf(f.chatA).associateBy { it.key }
        for (id in listOf(laterCodec, laterKind)) {
            val message = shown.getValue(MessageKey(id.toHex()))
            assertEquals(null, message.voice)
            assertEquals(true, message.needsUpdate)
        }
        assertEquals(false, shown.getValue(KEY_A).needsUpdate, "a text opens")
    }

    @Test
    fun theChatListRowOfContentThisBuildCannotOpenAsksForAnUpdate() = runTest {
        val f = fixture()
        val peer = ByteArray(8) { 1 }
        suspend fun last() = f.repository.chats().first().single { it.id == f.chatA }.lastMessage!!

        f.daos.messages.insertIncomingMedia(
            NewIncoming(
                id(0x50),
                f.chatA.value,
                peer,
                senderSeq = 1,
                sentAtMs = 20,
                receivedAtMs = 21,
                body = "",
                hops = 0,
            ),
            NewMedia(
                "audio/opus",
                size = 6,
                parts = 2,
                sha256 = ByteArray(32),
                codec = 2,
                durationMs = 40,
                waveform = byteArrayOf(9),
            ),
        ) {
            20
        }
        assertEquals(40.milliseconds to false, last().let { it.voice to it.needsUpdate }, "a voice note it plays")

        f.daos.messages.insertIncomingMedia(
            NewIncoming(
                id(0x51),
                f.chatA.value,
                peer,
                senderSeq = 2,
                sentAtMs = 22,
                receivedAtMs = 23,
                body = "",
                hops = 0,
            ),
            NewMedia(
                "audio/opus",
                size = 6,
                parts = 2,
                sha256 = ByteArray(32),
                codec = 9,
                durationMs = 40,
                waveform = byteArrayOf(9),
            ),
        ) {
            22
        }
        assertEquals(null to true, last().let { it.voice to it.needsUpdate }, "a voice note in a later codec")

        f.daos.messages.insertIncomingMedia(
            NewIncoming(
                id(0x52),
                f.chatA.value,
                peer,
                senderSeq = 3,
                sentAtMs = 24,
                receivedAtMs = 25,
                body = "",
                hops = 0,
            ),
            NewMedia("image/webp", size = 6, parts = 2, sha256 = ByteArray(32)),
        ) {
            24
        }
        assertEquals(null to true, last().let { it.voice to it.needsUpdate }, "a kind it does not know")
    }

    private class FakeSavedChat : SavedChat {
        val deletes = mutableListOf<List<MessageKey>>()

        override suspend fun isSaved(chat: ChatId) = chat == SAVED

        override fun header(chat: ChatId): ChatHeader = error("not asked")

        override fun messages(): Flow<List<ChatMessage>> = emptyFlow()

        override suspend fun note(text: String, replyTo: MessageKey?): SendResult = error("not asked")

        val voices = mutableListOf<Pair<EncodedVoice, MessageKey?>>()

        override suspend fun voice(voice: EncodedVoice, replyTo: MessageKey?): SendResult {
            voices += voice to replyTo
            return SendResult.Committed
        }

        override suspend fun voiceContent(key: MessageKey): ByteArray? = null

        val photos = mutableListOf<Triple<List<Photo>, String, MessageKey?>>()

        override suspend fun photos(photos: List<Photo>, caption: String, replyTo: MessageKey?): SendResult {
            this.photos += Triple(photos, caption, replyTo)
            return SendResult.Committed
        }

        override suspend fun photoContent(key: MessageKey): ByteArray? = null

        val files = mutableListOf<List<Any?>>()

        override suspend fun file(path: String, name: String, caption: String, replyTo: MessageKey?): SendResult {
            files += listOf(path, name, caption, replyTo)
            return SendResult.Committed
        }

        override suspend fun openableFile(key: MessageKey): String? = "saved ${key.value}"

        val reactions = mutableListOf<Pair<MessageKey, List<String>>>()

        override suspend fun setReactions(key: MessageKey, emoji: List<String>): SetReactionsResult {
            reactions += key to emoji
            return SetReactionsResult.Committed
        }

        val edits = mutableListOf<Pair<MessageKey, String>>()

        override suspend fun edit(key: MessageKey, text: String): EditResult {
            edits += key to text
            return EditResult.Done
        }

        /** One of them was already gone. */
        override suspend fun delete(keys: List<MessageKey>): Int {
            deletes += keys
            return keys.size - 1
        }
    }

    private class FakeMessaging : Messaging {
        val deletes = mutableListOf<Pair<List<MessageId>, Boolean>>()
        val reactions = mutableListOf<Pair<MessageId, List<String>>>()
        var reacted: Reacted = Reacted.Unchanged
        var deleted: Deleted = Deleted.Committed(0)
        override val nearby = MutableStateFlow(emptySet<PeerId>())
        override val typing = MutableStateFlow(emptySet<PeerId>())

        override suspend fun sendText(chatId: Long, text: String, replyTo: MessageId?) = textSent

        var textSent: SendTextResult = SendTextResult.NoSuchChat
        var voiceSent: SendVoiceResult = SendVoiceResult.Committed(MessageId(0, 2))
        val voices = mutableListOf<Triple<Long, VoiceNote, MessageId?>>()

        override suspend fun sendVoice(chatId: Long, note: VoiceNote, replyTo: MessageId?): SendVoiceResult {
            voices += Triple(chatId, note, replyTo)
            return voiceSent
        }

        val photos = mutableListOf<Triple<List<Photo>, String, MessageId?>>()
        var photosSent: SendPhotosResult = SendPhotosResult.Committed(emptyList())

        override suspend fun sendPhotos(
            chatId: Long,
            photos: List<Photo>,
            caption: String,
            replyTo: MessageId?,
        ): SendPhotosResult {
            this.photos += Triple(photos, caption, replyTo)
            return photosSent
        }

        val files = mutableListOf<List<Any?>>()
        var fileSent: SendFileResult = SendFileResult.Committed(MessageId(0, 3))

        override suspend fun sendFile(
            chatId: Long,
            path: String,
            name: String,
            caption: String,
            replyTo: MessageId?,
        ): SendFileResult {
            files += listOf("send", path, name, caption, replyTo)
            return fileSent
        }

        override suspend fun acceptFile(chatId: Long, id: MessageId) {
            files += listOf("accept", chatId, id)
        }

        override suspend fun cancelFile(chatId: Long, id: MessageId) {
            files += listOf("cancel", chatId, id)
        }

        override suspend fun openableFile(chatId: Long, id: MessageId): String? = "private $chatId $id"

        override suspend fun setReactions(target: MessageId, emoji: List<String>): Reacted {
            reactions += target to emoji
            return reacted
        }

        val edits = mutableListOf<Triple<Long, MessageId, String>>()
        var edited = EditTextResult.Done

        override suspend fun editText(chatId: Long, id: MessageId, text: String): EditTextResult {
            edits += Triple(chatId, id, text)
            return edited
        }

        override suspend fun deleteMessages(ids: List<MessageId>, forEveryone: Boolean): Deleted {
            deletes += ids to forEveryone
            return deleted
        }

        override suspend fun markReadUpTo(chatId: Long, upTo: MessageId) = Unit

        override suspend fun setTyping(chatId: Long, typing: Boolean) = Unit

        override suspend fun chatWith(peer: PeerId) = 0L
    }

    private companion object {
        val SAVED = ChatId(99)

        fun id(n: Int) = ByteArray(16) { n.toByte() }

        val KEY_A = MessageKey(id(1).toHex())
        val KEY_B = MessageKey(id(2).toHex())
    }
}
