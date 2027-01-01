package com.yet1other.bit.data.saved

import com.yet1other.bit.common.AppDispatchers
import com.yet1other.bit.common.bytes.hexToBytes
import com.yet1other.bit.common.state.RandomBytes
import com.yet1other.bit.common.state.WallClock
import com.yet1other.bit.data.NoFiles
import com.yet1other.bit.data.chat.DefaultChatRepository
import com.yet1other.bit.data.chat.history.DefaultChatHistoryRepository
import com.yet1other.bit.data.chat.history.messagesOf
import com.yet1other.bit.data.live.NoGroups
import com.yet1other.bit.data.live.NoLiveChat
import com.yet1other.bit.data.live.NoVault
import com.yet1other.bit.data.space
import com.yet1other.bit.database.AppDatabase
import com.yet1other.bit.database.di.DatabaseDaos
import com.yet1other.bit.database.driver.DriverResult
import com.yet1other.bit.database.setting.SettingDao
import com.yet1other.bit.domain.audio.EncodedVoice
import com.yet1other.bit.domain.chat.model.ChatKind
import com.yet1other.bit.domain.chat.model.DeleteMessagesResult
import com.yet1other.bit.domain.chat.model.EditResult
import com.yet1other.bit.domain.chat.model.FileState
import com.yet1other.bit.domain.chat.model.MessageFile
import com.yet1other.bit.domain.chat.model.MessageKey
import com.yet1other.bit.domain.chat.model.MessagePhoto
import com.yet1other.bit.domain.chat.model.MessageVoice
import com.yet1other.bit.domain.chat.model.PhotoAlbum
import com.yet1other.bit.domain.chat.model.PhotoState
import com.yet1other.bit.domain.chat.model.QuotedMessage
import com.yet1other.bit.domain.chat.model.SendResult
import com.yet1other.bit.domain.chat.model.SetReactionsResult
import com.yet1other.bit.domain.chat.model.VoiceState
import com.yet1other.bit.domain.photo.Photo
import com.yet1other.bit.domain.saved.SavedItem
import com.yet1other.bit.domain.settings.SettingsRepository
import com.yet1other.bit.media.file.FileStore
import com.yet1other.bit.media.file.KeptFile
import com.yet1other.bit.media.file.StoredFile
import com.yet1other.bit.messaging.Messaging
import com.yet1other.bit.testing.inMemoryDatabaseDriverFactory
import java.lang.reflect.Proxy
import kotlin.io.encoding.Base64
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.test.runTest

/** Saved messages over a real database: notes and copies stay on this phone; nothing reaches messaging. */
class SavedMessagesRepositoryTest {
    private val database = AppDatabase((inMemoryDatabaseDriverFactory().create() as DriverResult.Ok).driver)
    private val dao =
        DatabaseDaos.create(
                database,
                AppDispatchers(io = Dispatchers.Unconfined),
            )
            .saved
    private val values = MutableStateFlow(emptyMap<String, String>())
    private val settingDao =
        object : SettingDao {
            override fun value(key: String): Flow<String?> = values.map { it[key] }

            override suspend fun put(key: String, value: String) {
                values.value += key to value
            }
        }
    private var next = 0

    /** The names kept on the disk; a path names its content's size. */
    private val onDisk = mutableSetOf<String>()
    private val files =
        object : FileStore by NoFiles {
            override suspend fun keep(path: String, maxBytes: Long): KeptFile? {
                val size = path.substringAfterLast('/').toLong().takeIf { it in 1..maxBytes } ?: return null
                val name = "s${onDisk.size}".also { onDisk += it }
                return KeptFile(StoredFile(name, ByteArray(32) { 5 }, size), ByteArray(32))
            }

            override suspend fun copy(file: StoredFile, name: String) =
                "open/${file.name}/$name ${file.size}".takeIf { file.name in onDisk && file.key[0] == 5.toByte() }

            override suspend fun delete(names: Collection<String>): Set<String> {
                onDisk -= names.toSet()
                return names.toSet()
            }
        }
    private val saved =
        DefaultSavedMessagesRepository(
            saved = dao,
            settings = settingDao,
            wall = WallClock { 1_000 },
            random = RandomBytes { size -> ByteArray(size) { (++next).toByte() } },
            files = files,
        )

    /** Any call to messaging, the other DAOs or the settings fails the test. */
    private val chats =
        DefaultChatRepository(
            chats = forbidden(),
            messages = forbidden(),
            messaging = forbidden<Messaging>(),
            settings = forbidden<SettingsRepository>(),
            saved = saved,
            live = NoLiveChat,
            groups = NoGroups,
            vault = NoVault,
            dispatchers = AppDispatchers(),
            wall = WallClock { 0 },
        )

    private val history =
        DefaultChatHistoryRepository(
            dao = forbidden(),
            messages = forbidden(),
            events = forbidden(),
            messaging = forbidden<Messaging>(),
            settings = forbidden<SettingsRepository>(),
            saved = saved,
            live = NoLiveChat,
            groups = NoGroups,
            space = space(),
            dispatchers = AppDispatchers(),
            wall = WallClock { 1_000 },
        )

    @Test
    fun aNoteIsStoredAndNeverSent() = runTest {
        val id = saved.chat()

        assertEquals(SendResult.Committed, chats.sendText(id, "  buy bread  ", replyTo = MessageKey("00")))
        assertEquals(SendResult.Invalid, chats.sendText(id, "   ", replyTo = null))

        val message = history.messagesOf(id).single()
        assertEquals("buy bread", message.text)
        assertTrue(message.mine)
        assertNull(message.status)
        assertNull(message.replyTo)
        val header = chats.chat(id).first()!!
        assertEquals(ChatKind.Saved, header.kind)
        assertFalse(header.nearby)
        history.markRead(id, message.key)
        chats.setTyping(id, typing = true)
    }

    @Test
    fun aReplyShowsItsQuoteUntilTheQuotedRowIsGone() = runTest {
        val id = saved.chat()
        saved.save(listOf(SavedItem("from the gate", from = "3F2A")))
        chats.sendText(id, "buy bread", replyTo = null)
        val (copy, note) = history.messagesOf(id)

        chats.sendText(id, "call back", replyTo = copy.key)
        chats.sendText(id, "done", replyTo = note.key)

        val (toCopy, toNote) = history.messagesOf(id).takeLast(2)
        assertEquals(QuotedMessage(copy.key, "from the gate", mine = false, from = "3F2A"), toCopy.replyTo)
        assertEquals(QuotedMessage(note.key, "buy bread", mine = true), toNote.replyTo)
        assertNull(toCopy.forwardedFrom, "the reply is a note")

        chats.deleteMessages(id, listOf(copy.key), forEveryone = false)
        val left = history.messagesOf(id).single { it.text == "call back" }
        assertEquals(QuotedMessage(copy.key, text = null, mine = null), left.replyTo)
    }

    @Test
    fun aNoteCanBeEditedAtAnyTimeAndIsNeverSent() = runTest {
        val id = saved.chat()
        chats.sendText(id, "buy bread", replyTo = null)
        val note = history.messagesOf(id).single()
        chats.sendText(id, "done", replyTo = note.key)

        assertEquals(EditResult.Done, chats.editText(id, note.key, "buy bread"))
        assertFalse(history.messagesOf(id).first().edited, "the same text writes nothing")
        assertEquals(EditResult.Done, chats.editText(id, note.key, " buy milk "))
        assertEquals(EditResult.Invalid, chats.editText(id, note.key, "  "))
        assertEquals(EditResult.Invalid, chats.editText(id, note.key, "x".repeat(4_097)))

        val (edited, reply) = history.messagesOf(id)
        assertEquals(note.copy(text = "buy milk", edited = true), edited, "in its place")
        assertEquals("buy milk", reply.replyTo?.text)
        assertFalse(reply.edited)
        assertEquals(listOf(note.key), history.search(id, "milk").first())
        assertEquals(emptyList(), history.search(id, "bread").first())
        assertEquals(emptyList(), database.outboxQueries.openEntries().executeAsList())

        chats.editText(id, reply.key, "really done")
        assertEquals("really done", saved.summary.first().lastText)
    }

    @Test
    fun aCopyAVoiceNoteAndARowThatIsGoneCannotBeEdited() = runTest {
        val id = saved.chat()
        saved.save(listOf(SavedItem("from the gate", from = "3F2A")))
        chats.sendVoice(id, EncodedVoice(byteArrayOf(2, 1, 1), 20, listOf(1)), replyTo = null)
        val before = history.messagesOf(id)

        for (row in before) assertEquals(EditResult.NotAllowed, chats.editText(id, row.key, "new"))
        for (gone in listOf(MessageKey("7f".repeat(16)), MessageKey("no id"))) assertEquals(
            EditResult.Gone,
            chats.editText(id, gone, "new"),
        )

        assertEquals(before, history.messagesOf(id))
    }

    @Test
    fun yourReactionsOnANoteStayOnThisPhoneAndGoWithIt() = runTest {
        val id = saved.chat()
        saved.save(listOf(SavedItem("one", from = null), SavedItem("two", from = "3F2A")))
        val (one, two) = history.messagesOf(id).map { it.key }
        suspend fun mine() = history.messagesOf(id).associate { it.text to it.reactions.mine }

        assertEquals(SetReactionsResult.Committed, chats.setReactions(id, one, listOf("👍", "🔥")))
        assertEquals(SetReactionsResult.Committed, chats.setReactions(id, two, listOf("😂")))
        assertEquals(mapOf("one" to listOf("👍", "🔥"), "two" to listOf("😂")), mine())

        assertEquals(SetReactionsResult.Committed, chats.setReactions(id, one, listOf("🔥")), "replaces the set")
        assertEquals(SetReactionsResult.Committed, chats.setReactions(id, two, emptyList()), "empty removes it")
        assertEquals(mapOf("one" to listOf("🔥"), "two" to emptyList()), mine())

        val reactions = history.messagesOf(id).first().reactions
        assertEquals(emptyList(), reactions.peer)
        assertEquals(emptySet(), reactions.pending, "nobody has to get it")
        assertEquals(emptyList(), database.outboxQueries.openEntries().executeAsList())

        chats.deleteMessages(id, listOf(one), forEveryone = false)
        assertEquals(
            emptyList(),
            database.reactionQueries.reactionsOf(one.value.hexToBytes(), ByteArray(0)).executeAsList(),
        )
    }

    @Test
    fun aReactionThatCannotBeIsRefused() = runTest {
        val id = saved.chat()
        saved.save(listOf(SavedItem("one", from = null)))
        val one = history.messagesOf(id).single().key

        for (bad in listOf(listOf("ok"), listOf("👍", "👍"), List(9) { "👍" })) {
            assertEquals(SetReactionsResult.Invalid, chats.setReactions(id, one, bad))
        }
        for (gone in listOf(MessageKey("7f".repeat(16)), MessageKey("no id"))) {
            assertEquals(SetReactionsResult.NoSuchMessage, chats.setReactions(id, gone, listOf("👍")))
        }
        assertEquals(emptyList(), database.savedQueries.savedReactions().executeAsList())
    }

    @Test
    fun forwardedCopiesKeepTheirOrderAndAuthorLabel() = runTest {
        assertTrue(saved.save(listOf(SavedItem("one", from = "3F2A"), SavedItem("two", from = null))))
        assertFalse(saved.save(listOf(SavedItem("x".repeat(5_000), from = null))))

        val messages = history.messagesOf(saved.chat())
        assertEquals(listOf("one", "two"), messages.map { it.text })
        assertEquals(listOf("3F2A", null), messages.map { it.forwardedFrom })
        assertEquals("two", saved.summary.first().lastText)
    }

    @Test
    fun aTextThatCannotBeStoredDoesNotStopTheOthers() = runTest {
        assertFalse(
            saved.save(
                listOf(SavedItem("one", from = null), SavedItem("  ", from = "3F2A"), SavedItem("two", from = null)),
            ),
        )
        assertFalse(saved.save(listOf(SavedItem(" ", from = null))))

        assertEquals(listOf("one", "two"), history.messagesOf(saved.chat()).map { it.text })
    }

    @Test
    fun deletingASavedMessageStaysOnThisPhone() = runTest {
        saved.save(listOf(SavedItem("one", from = null)))
        val key = history.messagesOf(saved.chat()).single().key

        val gone = MessageKey("7f".repeat(16))
        assertEquals(
            DeleteMessagesResult.Committed(1),
            chats.deleteMessages(saved.chat(), listOf(key, gone, key), forEveryone = true),
        )
        assertTrue(history.messagesOf(saved.chat()).isEmpty())
    }

    /** 2 frames of 2 and 1 bytes, as VoiceCodec.OpusFrames has them. */
    private val frames = byteArrayOf(2, 0x11, 0x22, 1, 0x33)

    @Test
    fun aVoiceNoteIsKeptWholeAtOnceAndNeverSent() = runTest {
        val id = saved.chat()
        chats.sendText(id, "buy bread", replyTo = null)
        val text = history.messagesOf(id).single().key

        assertEquals(
            SendResult.Committed,
            chats.sendVoice(
                id,
                EncodedVoice(frames, durationMs = 1_200, waveform = listOf(0, 128, 255)),
                replyTo = text,
            ),
        )

        val note = history.messagesOf(id).last()
        assertEquals("", note.text)
        assertTrue(note.mine)
        assertNull(note.status, "no ticks: it is saved")
        assertEquals(
            MessageVoice(1_200.milliseconds, listOf(0, 128, 255), VoiceState.Complete, partsHere = 1, parts = 1),
            note.voice,
        )
        assertEquals(QuotedMessage(text, "buy bread", mine = true), note.replyTo)
        assertEquals(frames.toList(), chats.voiceContent(id, note.key)?.toList())
        assertNull(chats.voiceContent(id, text), "a text has no voice")
        assertEquals(1_200.milliseconds, saved.summary.first().lastVoice)
        assertEquals(emptyList(), database.outboxQueries.openEntries().executeAsList())
        assertEquals(emptyList(), database.mediaQueries.mediaOf(note.key.value.hexToBytes()).executeAsList())
    }

    @Test
    fun aVoiceNoteThatCannotBeIsRefusedAndNothingIsStored() = runTest {
        val id = saved.chat()
        val bad =
            listOf(
                EncodedVoice(ByteArray(0), 1_000, listOf(1)),
                EncodedVoice(byteArrayOf(3, 1, 2), 1_000, listOf(1)) /* the last frame is cut */,
                EncodedVoice(byteArrayOf(0), 1_000, listOf(1)) /* an empty frame */,
                EncodedVoice(frames, 0, listOf(1)),
                EncodedVoice(frames, 60_001, listOf(1)),
                EncodedVoice(frames, 1_000, emptyList()),
                EncodedVoice(frames, 1_000, List(65) { 1 }),
                EncodedVoice(frames, 1_000, listOf(256)),
                EncodedVoice(ByteArray(93 * 1024 + 2) { if (it % 2 == 0) 1 else 0 }, 60_000, listOf(1)), /* too big */
            )
        for (voice in bad) assertEquals(SendResult.Invalid, chats.sendVoice(id, voice))
        assertTrue(history.messagesOf(id).isEmpty())

        val longest = ByteArray(93 * 1024) { if (it % 2 == 0) 1 else 0 }
        assertEquals(SendResult.Committed, chats.sendVoice(id, EncodedVoice(longest, 60_000, List(64) { 255 })))
    }

    @Test
    fun deletingAVoiceNoteDeletesItsAudio() = runTest {
        val id = saved.chat()
        chats.sendVoice(id, EncodedVoice(frames, 1_000, listOf(1)))
        chats.sendVoice(id, EncodedVoice(frames, 2_000, listOf(2)))
        val (first, second) = history.messagesOf(id).map { it.key }

        assertEquals(DeleteMessagesResult.Committed(1), chats.deleteMessages(id, listOf(first), forEveryone = false))

        assertNull(chats.voiceContent(id, first))
        assertEquals(frames.toList(), chats.voiceContent(id, second)?.toList(), "the other note keeps its audio")
        assertEquals(listOf(2_000L), database.savedQueries.savedMessages().executeAsList().map { it.voice_duration_ms })
    }

    /** 24 x 16, written by libjpeg. */
    private val jpeg =
        Base64.decode(
            "/9j/4AAQSkZJRgABAQAAAQABAAD/2wBDABALDA4MChAODQ4SERATGCgaGBYWGDEjJR0oOjM9PDkzODdASFxOQERXRTc4UG1RV19iZ2hnPk1xeXBkeFxlZ2P/" +
                "wAALCAAQABgBAREA/8QAHwAAAQUBAQEBAQEAAAAAAAAAAAECAwQFBgcICQoL/8QAtRAAAgEDAwIEAwUFBAQAAAF9AQIDAAQRBRIhMUEGE1FhByJxFDKBkaEI" +
                "I0KxwRVS0fAkM2JyggkKFhcYGRolJicoKSo0NTY3ODk6Q0RFRkdISUpTVFVWV1hZWmNkZWZnaGlqc3R1dnd4eXqDhIWGh4iJipKTlJWWl5iZmqKjpKWmp6ip" +
                "qrKztLW2t7i5usLDxMXGx8jJytLT1NXW19jZ2uHi4+Tl5ufo6erx8vP09fb3+Pn6/9oACAEBAAA/AOUhsfar0Nh7Vdh072q1BY+1aMFh04q8loE425PpX//Z",
        )

    private fun photo(jpeg: ByteArray = this.jpeg, width: Int = 24) = Photo(jpeg, width, 16, "LEHV6nWB2yk8")

    @Test
    fun anAlbumIsKeptWholeAtOnceAndNeverSent() = runTest {
        val id = saved.chat()
        chats.sendText(id, "buy bread", replyTo = null)
        val text = history.messagesOf(id).single().key

        assertEquals(SendResult.Committed, chats.sendPhotos(id, listOf(photo(), photo()), " the sea ", replyTo = text))

        val (first, second) = history.messagesOf(id).drop(1)
        assertEquals(listOf("the sea", ""), listOf(first.text, second.text))
        assertEquals(text to null, first.replyTo?.key to second.replyTo?.key)
        val shown = assertNotNull(first.photo)
        assertEquals(
            MessagePhoto(24, 16, "LEHV6nWB2yk8", PhotoState.Complete, 1, 1, PhotoAlbum(shown.album!!.id, 0, 2)),
            shown,
        )
        assertEquals(PhotoAlbum(shown.album!!.id, 1, 2), second.photo?.album)
        assertEquals(jpeg.toList(), chats.photoContent(id, second.key)?.toList())
        assertNull(chats.photoContent(id, text), "a text has none")
        assertEquals("" to true, saved.summary.first().let { it.lastText to it.lastPhoto })
        assertEquals(emptyList(), database.outboxQueries.openEntries().executeAsList())

        chats.sendText(id, "look", replyTo = first.key)
        assertEquals(
            "look" to false,
            saved.summary.first().let { it.lastText to it.lastPhoto },
            "the newest is a text again",
        )
        assertEquals("the sea" to true, history.messagesOf(id).last().replyTo?.let { it.text to it.photo })
        chats.deleteMessages(id, listOf(second.key), forEveryone = false)
        assertNull(chats.photoContent(id, second.key))
    }

    @Test
    fun aPhotoThatIsNotCleanIsRefusedAndNothingIsStored() = runTest {
        val id = saved.chat()
        val comment = jpeg.copyOf(2) + byteArrayOf(-1, 0xFE.toByte(), 0, 4, 65, 65) + jpeg.copyOfRange(2, jpeg.size)
        val bad =
            mapOf(
                "none" to emptyList(),
                "eleven" to List(11) { photo() },
                "a comment" to listOf(photo(), photo(comment)),
                "another size" to listOf(photo(width = 25)),
            )
        for ((what, photos) in bad) assertEquals(SendResult.Invalid, chats.sendPhotos(id, photos), what)
        assertEquals(SendResult.Invalid, chats.sendPhotos(id, listOf(photo()), "a".repeat(1_025)))
        assertTrue(history.messagesOf(id).isEmpty())
    }

    @Test
    fun aFileIsKeptWholeAtOnceAndNeverSent() = runTest {
        val id = saved.chat()

        assertEquals(SendResult.Committed, chats.sendFile(id, "/tmp/900", "../a.pdf", " read this "))
        assertEquals("read this" to "a.pdf", saved.summary.first().let { it.lastText to it.lastFile })

        val message = history.messagesOf(id).single()
        assertEquals(MessageFile("a.pdf", 900, FileState.Complete, 900) to "read this", message.file to message.text)
        assertEquals("open/s0/a.pdf 900", chats.openableFile(id, message.key))
        assertEquals(EditResult.NotAllowed, chats.editText(id, message.key, "other"))
        assertEquals(emptyList(), database.outboxQueries.openEntries().executeAsList())

        chats.deleteMessages(id, listOf(message.key), forEveryone = false)
        assertNull(chats.openableFile(id, message.key))
    }

    @Test
    fun aFileThatCannotBeKeptIsRefused() = runTest {
        val id = saved.chat()
        assertEquals(SendResult.Invalid, chats.sendFile(id, "/tmp/0", "a.pdf"), "empty")
        assertEquals(SendResult.Invalid, chats.sendFile(id, "/tmp/${1024 * 1024 + 1}", "a.pdf"), "too big")
        assertEquals(SendResult.Invalid, chats.sendFile(id, "/tmp/9", ".."), "no name")
        assertEquals(SendResult.Invalid, chats.sendFile(id, "/tmp/9", "a.pdf", "a".repeat(1_025)), "a long caption")
        assertEquals(emptySet(), onDisk)
        assertTrue(history.messagesOf(id).isEmpty())
    }

    @Test
    fun aCaptionInSavedIsEditedAndTakenAwayButATextNeverEmptied() = runTest {
        val id = saved.chat()
        chats.sendPhotos(id, listOf(photo()), "first")
        chats.sendText(id, "a text", replyTo = null)
        val (picture, text) = history.messagesOf(id).map { it.key }

        assertEquals(EditResult.Done, chats.editText(id, picture, " second "))
        assertEquals(EditResult.Invalid, chats.editText(id, picture, "a".repeat(1_025)))
        assertEquals("second" to true, history.messagesOf(id).first().let { it.text to it.edited })
        assertEquals(EditResult.Done, chats.editText(id, picture, " "))
        assertEquals(EditResult.Invalid, chats.editText(id, text, " "))
        assertEquals(EditResult.Gone, chats.editText(id, MessageKey("7f".repeat(16)), " "))

        assertEquals(listOf("", "a text"), history.messagesOf(id).map { it.text })
    }

    @Test
    fun theWipeSwitchIsOnByDefault() = runTest {
        assertTrue(saved.eraseOnWipe.first())
        saved.setEraseOnWipe(false)
        assertFalse(saved.eraseOnWipe.first())
    }

    private inline fun <reified T : Any> forbidden(): T =
        Proxy.newProxyInstance(T::class.java.classLoader, arrayOf(T::class.java)) { _, method, _ ->
            error("unexpected ${method.name}")
        } as T
}
