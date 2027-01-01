package com.yet1other.bit.data.live

import app.cash.sqldelight.db.QueryResult
import app.cash.turbine.test
import com.yet1other.bit.common.AppDispatchers
import com.yet1other.bit.common.bytes.toHex
import com.yet1other.bit.common.state.RandomBytes
import com.yet1other.bit.common.state.WallClock
import com.yet1other.bit.data.FailingDriver
import com.yet1other.bit.data.NoFiles
import com.yet1other.bit.data.chat.DefaultChatRepository
import com.yet1other.bit.data.chat.history.DefaultChatHistoryRepository
import com.yet1other.bit.data.chat.history.entriesOf
import com.yet1other.bit.data.chat.history.messagesOf
import com.yet1other.bit.data.peer.PeerRetention
import com.yet1other.bit.data.peer.toDomain
import com.yet1other.bit.data.saved.DefaultSavedMessagesRepository
import com.yet1other.bit.data.settings.FakeSettingsRepository
import com.yet1other.bit.data.space
import com.yet1other.bit.database.AppDatabase
import com.yet1other.bit.database.chat.ProvenPeer
import com.yet1other.bit.database.di.DatabaseDaos
import com.yet1other.bit.database.driver.DriverResult
import com.yet1other.bit.database.message.model.MessageStatus
import com.yet1other.bit.database.message.model.NewIncoming
import com.yet1other.bit.database.message.model.NewOutgoing
import com.yet1other.bit.database.peer.AnnouncedPeer
import com.yet1other.bit.domain.chat.forwardText
import com.yet1other.bit.domain.chat.model.ChatEntry
import com.yet1other.bit.domain.chat.model.ChatHeader
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.domain.chat.model.ChatKind
import com.yet1other.bit.domain.chat.model.ChatMessage
import com.yet1other.bit.domain.chat.model.ChatNote
import com.yet1other.bit.domain.chat.model.DeleteMessagesResult
import com.yet1other.bit.domain.chat.model.EditResult
import com.yet1other.bit.domain.chat.model.HistoryPlace
import com.yet1other.bit.domain.chat.model.MessageDetails
import com.yet1other.bit.domain.chat.model.MessageKey
import com.yet1other.bit.domain.chat.model.QuotedMessage
import com.yet1other.bit.domain.chat.model.SendResult
import com.yet1other.bit.domain.chat.model.SetReactionsResult
import com.yet1other.bit.domain.live.LiveArea
import com.yet1other.bit.domain.peer.model.Avatar
import com.yet1other.bit.domain.photo.Photo
import com.yet1other.bit.domain.settings.model.LiveHistory
import com.yet1other.bit.domain.storage.NotStoredException
import com.yet1other.bit.testing.MemorySecretStore
import com.yet1other.bit.testing.inMemoryDatabaseDriverFactory
import com.yet1other.bit.transport.PeerId
import com.yet1other.bit.vault.DefaultKeyVault
import com.yet1other.bit.vault.KeyVault
import com.yet1other.bit.vault.KeyVaultResult
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

/** The Live area through `ChatRepository` (ADR-044 §8 and §12), over a real database, on the JVM and on iOS. */
@OptIn(ExperimentalCoroutinesApi::class)
class LiveChatTest {
    private val alex = ByteArray(16) { if (it == 0) 0x3F else 0x2A }
    private var now = 1_000_000L

    private class Source : LiveSource {
        override val events = MutableSharedFlow<LiveEvent>(extraBufferCapacity = 16)
        override val area = flowOf(LiveArea(0, bluetoothOn = null))
        val sent = mutableListOf<LiveOutgoing>()
        var accepts = true
        var takes = 0L
        var asked = 0

        override suspend fun broadcast(message: LiveOutgoing): Boolean {
            asked++
            delay(takes)
            return accepts.also { if (it) sent += message }
        }
    }

    private class Fixture(
        val scope: TestScope,
        val source: Source,
        val daos: DatabaseDaos,
        val area: DefaultLiveAreaRepository,
        val chats: DefaultChatRepository,
        val history: DefaultChatHistoryRepository,
        val live: ChatId,
        val driver: FailingDriver,
        val self: ByteArray,
        /** False: the keystore does not answer, as before the first unlock. */
        val keysReadable: MutableStateFlow<Boolean>,
        val saved: ChatId,
    ) {
        /** pinned + archived + muted + unread of the Live row itself: the Chats list would hide a wrong one. */
        fun flags(): Long? =
            driver
                .executeQuery(
                    identifier = null,
                    sql = "SELECT pinned + archived + muted FROM chat WHERE kind = 'LIVE'",
                    mapper = { cursor -> QueryResult.Value(if (cursor.next().value) cursor.getLong(0) else null) },
                    parameters = 0,
                )
                .value

        fun receive(event: LiveEvent) {
            assertTrue(source.events.tryEmit(event))
            scope.runCurrent()
        }

        suspend fun lines(): List<ChatEntry> = history.entriesOf(live)

        suspend fun messages(): List<ChatMessage> = history.messagesOf(live)

        /** As a screen collects them. */
        fun shownMessages() =
            history.history(live, HistoryPlace.Newest).window.map { it.entries.filterIsInstance<ChatMessage>() }
    }

    private fun live(inArea: Int = 1, block: suspend Fixture.() -> Unit) =
        runTest(timeout = 20.seconds) {
            val dispatcher = StandardTestDispatcher(testScheduler)
            val dispatchers = AppDispatchers(default = dispatcher, io = dispatcher, unconfined = dispatcher)
            val driver = FailingDriver((inMemoryDatabaseDriverFactory().create() as DriverResult.Ok).driver)
            val daos = DatabaseDaos.create(AppDatabase(driver), dispatchers)
            val source = Source()
            var nextId = 100
            val random = RandomBytes { size -> ByteArray(size) { nextId.toByte() }.also { nextId++ } }
            val wall = WallClock { now }
            val area =
                DefaultLiveAreaRepository(
                    daos.live,
                    source,
                    LiveRetention(daos.live, daos.settings),
                    PeerRetention(daos.peers, NoMessaging(), daos.settings),
                    wall,
                    random,
                    dispatchers,
                )
            try {
                val stored = DefaultKeyVault(MemorySecretStore())
                val keysReadable = MutableStateFlow(true)
                val vault =
                    object : KeyVault by stored {
                        override suspend fun identity() =
                            if (keysReadable.value) stored.identity() else KeyVaultResult.Unavailable
                    }
                val self = (vault.createIdentity() as KeyVaultResult.Present).value.peerId
                val saved = DefaultSavedMessagesRepository(daos.saved, daos.settings, wall, random, NoFiles)
                val chats =
                    DefaultChatRepository(
                        daos.chats,
                        daos.messages,
                        NoMessaging(),
                        FakeSettingsRepository(),
                        saved,
                        area,
                        NoGroups,
                        vault,
                        dispatchers,
                        wall,
                    )
                val history =
                    DefaultChatHistoryRepository(
                        daos.history,
                        daos.messages,
                        daos.events,
                        NoMessaging(),
                        FakeSettingsRepository(),
                        saved,
                        area,
                        NoGroups,
                        space(),
                        dispatchers,
                        WallClock { 1 },
                    )
                area.start()
                runCurrent()
                val fixture =
                    Fixture(
                        this,
                        source,
                        daos,
                        area,
                        chats,
                        history,
                        area.chat(),
                        driver,
                        self,
                        keysReadable,
                        saved.chat(),
                    )
                if (inArea > 0) fixture.receive(LiveEvent.AreaChanged(inArea))
                fixture.block()
            } finally {
                // Its loops run in a scope of their own; runTest would follow them for ever.
                area.close()
            }
        }

    private fun id(n: Int) = ByteArray(16) { n.toByte() }

    private fun key(n: Int) = MessageKey(id(n).toHex())

    private fun at(ms: Long) = Instant.fromEpochMilliseconds(ms)

    private fun text(
        n: Int,
        text: String = "text $n",
        name: String = "Alex",
        seed: Int? = null,
        replyTo: Int? = null,
        sentAt: Long = now,
    ) = LiveEvent.Message(LiveSender(alex, name, seed), id(n), text, replyTo?.let(::id), sentAt)

    @Test
    fun theHeaderFollowsTheArea() =
        live(inArea = 0) {
            chats.chat(live).test {
                assertEquals(ChatHeader(live, ChatKind.Live, nearby = false, inArea = 0), awaitItem())
                receive(LiveEvent.AreaChanged(2))
                assertEquals(ChatHeader(live, ChatKind.Live, nearby = true, inArea = 2), awaitItem())
            }
            assertEquals(live, area.chat(), "one chat")
        }

    @Test
    fun messagesAndNotesComeInOneOrder() = live {
        now = 1_000_010
        receive(LiveEvent.Joined(LiveSender(alex, "Alex")))
        now = 1_000_020
        receive(text(2))
        now = 1_000_030
        receive(text(1, sentAt = 1_000_015))
        now = 1_000_040
        receive(LiveEvent.AreaChanged(0))

        val lines = lines()
        assertEquals("Alex", assertIs<ChatNote.Joined>(lines[0]).peer.nickname)
        assertEquals(listOf("text 1", "text 2"), lines.subList(1, 3).map { assertIs<ChatMessage>(it).text })
        assertEquals(at(1_000_040), assertIs<ChatNote.YouLeft>(lines[3]).at)
        assertEquals(4, lines.size)
        assertEquals(lines.subList(1, 3), messages(), "the messages alone")
        assertTrue(messages().none { it.mine || it.status != null })
    }

    @Test
    fun aStrangerIsShownAsTheRowSaysAndGetsNoPeerRow() = live {
        receive(text(1, name = "Alex", seed = 0x100501))
        receive(text(2, name = "Alex 2", seed = null))
        receive(text(3, name = "#3F2A", seed = 0x200012))

        val (first, second, nameless) = messages().map { checkNotNull(it.author) }
        assertEquals("Alex" to Avatar.Emoji(5, 1), first.nickname to first.avatar)
        assertEquals("3F2A", first.name.code)
        assertEquals("Alex 2", second.nickname)
        assertIs<Avatar.Shape>(second.avatar, "the default of the key")
        assertNull(nameless.nickname, "the code alone is the name")
        assertEquals(second.avatar, nameless.avatar, "no letter to draw")
        assertNull(first.lastSeen)
        assertTrue(messages().none { it.author!!.known })
        assertNull(daos.peers.peer(alex.copyOf(8)).first())
    }

    /** ADR-055 §7: the name now, not the one of that day; both come from one announce. */
    @Test
    fun aPeerWithARowIsShownAsItIsNow() = live {
        receive(text(1, seed = 0x100501))
        shownMessages().test {
            assertEquals("Alex", awaitItem().single().author?.nickname)
            daos.chats.ensurePrivateChat(alex.copyOf(8), nowMs = 7)
            val met = awaitItem().single().author!!
            assertEquals(
                "Alex" to Avatar.Emoji(5, 1),
                met.nickname to met.avatar,
                "a row without an announce says nothing yet",
            )
            assertEquals(at(7), met.lastSeen)

            daos.peers.setAnnounced(AnnouncedPeer(alex.copyOf(32), "Sasha", 0x000C03, sequence = 1))
            assertEquals("Sasha" to Avatar.Shape(12, 3), awaitItem().single().author!!.let { it.nickname to it.avatar })

            daos.peers.setAnnounced(AnnouncedPeer(alex.copyOf(32), "Sasha", null, sequence = 2))
            assertNotEquals<Avatar>(
                Avatar.Emoji(5, 1),
                awaitItem().single().author!!.avatar,
                "no choice: not the old one of the message",
            )

            daos.chats.ensurePrivateChat(ByteArray(8) { 9 }, nowMs = 8) // somebody else: nothing to show
            scope.runCurrent()
            expectNoEvents()
        }
    }

    @Test
    fun aQuoteHasItsTextAndAuthorOrSaysThatItIsNotHere() = live {
        receive(LiveEvent.Joined(LiveSender(alex, "Alex")))
        val note = lines().single().key
        now++
        receive(text(1))
        now++
        assertEquals(SendResult.Committed, chats.sendText(live, "mine", key(1)))
        val mine = messages().last()
        now++
        receive(LiveEvent.Message(LiveSender(alex, "Alex"), id(3), "to you", source.sent.single().messageId, now))
        now++
        receive(text(4, replyTo = 77))
        now++
        receive(LiveEvent.Message(LiveSender(alex, "Alex"), id(5), "to a note", note.value.hexToByteArray(), now))

        val byKey = messages().associateBy { it.key }
        assertEquals(
            QuotedMessage(key(1), "text 1", mine = false, author = byKey.getValue(key(1)).author),
            mine.replyTo,
        )
        assertEquals("Alex", mine.replyTo?.author?.nickname)
        assertEquals(QuotedMessage(mine.key, "mine", mine = true), byKey.getValue(key(3)).replyTo)
        assertEquals(QuotedMessage(key(77), text = null, mine = null), byKey.getValue(key(4)).replyTo)
        assertEquals(QuotedMessage(note, text = null, mine = null), byKey.getValue(key(5)).replyTo)
    }

    @Test
    fun aTextIsBroadcastOnceAndKept() = live {
        assertEquals(SendResult.Committed, chats.sendText(live, "  hi  "))

        val sent = source.sent.single()
        val mine = messages().single()
        assertEquals("hi", sent.text)
        assertEquals(
            ChatMessage(MessageKey(sent.messageId.toHex()), "hi", mine = true, status = null, at = at(now)),
            mine,
        )
        assertEquals(emptyList(), daos.messages.openOutbox())
    }

    /** Stored first: the text the screen keeps in its field is one that nobody has. */
    @Test
    fun aTextThatCannotBeStoredIsNotBroadcast() = live {
        driver.full()
        assertFailsWith<NotStoredException> { chats.sendText(live, "hi") }
        assertEquals(0, source.asked)

        driver.works()
        assertEquals(emptyList(), messages())
        assertEquals(SendResult.Committed, chats.sendText(live, "hi"))
        assertEquals(1, source.sent.size)
    }

    /** Others have it, so the send is done; the row says so once it can be written, and shows it until then. */
    @Test
    fun aTextThatWentOutIsSentThoughItsMarkWaits() =
        live(inArea = 0) {
            chats.sendText(live, "anyone?")
            receive(LiveEvent.AreaChanged(1))
            val first = messages().single().key
            now++
            driver.fails = { it.trimStart().startsWith("UPDATE live_message") }

            assertEquals(SendResult.Committed, chats.sendText(live, "hi"))
            assertEquals(SendResult.Committed, chats.sendAgain(live, first))
            assertEquals(SendResult.NotAllowed, chats.sendAgain(live, first), "it went out")
            assertEquals(listOf(false, false), messages().map { it.notSent })
            assertEquals(2, source.sent.size)
            assertEquals(2, source.sent.count { daos.live.notSent(it.messageId) != null })

            driver.works()
            scope.advanceTimeBy(5_000)
            assertEquals(0, source.sent.count { daos.live.notSent(it.messageId) != null })
            assertEquals(listOf(false, false), messages().map { it.notSent })
        }

    @Test
    fun aTextNeverFlashesAsNotSentWhileItGoesOut() = live {
        source.takes = 1_000
        val shown = mutableListOf<List<Boolean>>()
        val list = scope.launch { shownMessages().collect { all -> shown += all.map { it.notSent } } }
        scope.runCurrent()

        chats.sendText(live, "hi")
        scope.runCurrent()
        assertEquals(listOf(emptyList(), listOf(false)), shown)

        source.accepts = false
        now++
        chats.sendText(live, "lost")
        scope.runCurrent()
        assertEquals(listOf(emptyList(), listOf(false), listOf(false, false), listOf(false, true)), shown)
        list.cancel()
    }

    @Test
    fun aTextThatNobodyTookIsKeptAsNotSent() =
        live(inArea = 0) {
            assertEquals(SendResult.OutOfArea, chats.sendText(live, " nobody near "))
            assertEquals(0, source.asked, "nobody is counted: the mesh is not asked")
            receive(LiveEvent.AreaChanged(1))
            source.accepts = false
            now++
            assertEquals(SendResult.OutOfArea, chats.sendText(live, "the link was just lost"))
            assertEquals(SendResult.Invalid, chats.sendText(live, " "))

            val (first, second) = messages().also { assertEquals(2, it.size) }
            assertEquals("nobody near", first.text)
            assertTrue(listOf(first, second).all { it.mine && it.notSent && it.status == null })
            assertEquals(emptyList(), daos.messages.openOutbox(), "it never goes by itself")
            source.accepts = true
            receive(LiveEvent.AreaChanged(0))
            receive(LiveEvent.AreaChanged(3))
            assertEquals(emptyList(), source.sent, "not when somebody comes either")
        }

    @Test
    fun sendAgainSendsTheSameMessageWithANewTimeAtTheEnd() =
        live(inArea = 0) {
            receive(text(1))
            now++
            chats.sendText(live, "anyone?", key(1))
            val lost = messages().last()
            now++
            receive(text(2))

            now += 40 * 60_000 // past the replay window
            assertEquals(SendResult.OutOfArea, chats.sendAgain(live, lost.key))
            assertEquals(lost, messages()[1], "still nobody: nothing changed, not the time either")
            receive(LiveEvent.AreaChanged(1))
            source.accepts = false
            assertEquals(SendResult.OutOfArea, chats.sendAgain(live, lost.key))
            assertEquals(lost, messages()[1])

            source.accepts = true
            assertEquals(SendResult.Committed, chats.sendAgain(live, lost.key))

            val sent = source.sent.single()
            assertEquals(lost.key.value to "anyone?", sent.messageId.toHex() to sent.text)
            assertContentEquals(id(1), sent.replyTo)
            assertEquals(lost.copy(at = at(now), notSent = false), messages().last())
            assertEquals(3, messages().size)
            assertEquals(MessageDetails(at(now)), chats.messageDetails(live, lost.key))
            assertEquals(SendResult.NotAllowed, chats.sendAgain(live, lost.key), "it is sent now")
            assertEquals(1, source.sent.size)
        }

    /** The id was seen when the first try was stored; that must not hold the second one back. */
    @Test
    fun theSeenWindowDoesNotBlockTheSecondTry() =
        live(inArea = 0) {
            chats.sendText(live, "anyone?")
            receive(LiveEvent.AreaChanged(1))
            assertEquals(SendResult.Committed, chats.sendAgain(live, messages().single().key))
            assertEquals(false, messages().single().notSent)
        }

    @Test
    fun twoQuickTapsSendOnce() =
        live(inArea = 0) {
            chats.sendText(live, "anyone?")
            receive(LiveEvent.AreaChanged(1))
            val key = messages().single().key
            source.takes = 1_000

            val results = List(2) { scope.async { chats.sendAgain(live, key) } }.awaitAll()

            assertEquals(listOf<SendResult>(SendResult.Committed, SendResult.NotAllowed), results)
            assertEquals(1, source.sent.size)
        }

    /** The screen closes, or the history is cleared, while the message goes out: others have it, so it is here too. */
    @Test
    fun whatWentOutIsInTheHistoryWhateverHappensMeanwhile() =
        live(inArea = 0) {
            chats.sendText(live, "anyone?")
            receive(LiveEvent.AreaChanged(1))
            val key = messages().single().key
            source.takes = 1_000

            val screen = scope.launch { chats.sendAgain(live, key) }
            scope.runCurrent()
            daos.live.deleteBefore(Long.MAX_VALUE)
            screen.cancelAndJoin()

            assertEquals(listOf(key to false), messages().map { it.key to it.notSent })
        }

    @Test
    fun onlyYourOwnMessageThatIsNotSentGoesAgain() = live {
        receive(LiveEvent.Joined(LiveSender(alex, "Alex")))
        val note = lines().single().key
        receive(text(1))
        chats.sendText(live, "sent")
        val sent = MessageKey(source.sent.single().messageId.toHex())
        for (key in listOf(note, key(1), sent, key(77), MessageKey("no id"))) {
            assertEquals(SendResult.NotAllowed, chats.sendAgain(live, key))
        }
        source.accepts = false
        chats.sendText(live, "lost")
        val lost = messages().single { it.notSent }.key
        source.accepts = true

        val peer = ByteArray(8) { 1 }
        val private = ChatId(daos.chats.ensurePrivateChat(peer, 1))
        daos.messages.insertOutgoing(NewOutgoing(id(9), private.value, peer, "secret", 10, 999, MessageStatus.QUEUED))
        assertEquals(SendResult.NotAllowed, chats.sendAgain(private, key(9)))
        assertEquals(SendResult.NotAllowed, chats.sendAgain(live, key(9)), "a private message must not become public")
        assertEquals(SendResult.NotAllowed, chats.sendAgain(private, lost), "the key of another chat")
        assertEquals(SendResult.NotAllowed, chats.sendAgain(saved, lost))
        assertEquals(SendResult.NotAllowed, chats.sendAgain(ChatId(999), lost))
        assertEquals(1, source.sent.size)
    }

    @Test
    fun aMessageThatIsNotSentGoesAfterOneDay() =
        live(inArea = 0) {
            daos.settings.put(LiveRetention.KEY, LiveHistory.OneDay.value)
            chats.sendText(live, "anyone?")
            now += LiveRetention.KEEP_MS
            assertEquals(1, messages().size)
            now++
            assertEquals(emptyList(), messages(), "one day")
            LiveRetention(daos.live, daos.settings).sweep(now)
            now--
            assertEquals(emptyList(), messages(), "the sweep deleted the row")
        }

    /** ADR-046 §7: Send again is for the moment somebody comes near, which is when "Clear on leave" clears. */
    @Test
    fun clearOnLeaveKeepsAMessageUntilItIsSent() = live {
        receive(text(1))
        source.accepts = false
        chats.sendText(live, "anyone?", key(1))
        source.accepts = true
        chats.sendText(live, "sent")
        receive(LiveEvent.AreaChanged(0))
        now += LiveRetention.CLEAR_AFTER_OUT_MS + 1
        receive(LiveEvent.AreaChanged(1))

        val lost = lines().single() as ChatMessage
        assertEquals("anyone?" to true, lost.text to lost.notSent)
        assertEquals(QuotedMessage(key(1), text = null, mine = null), lost.replyTo, "the original is not here")

        assertEquals(SendResult.Committed, chats.sendAgain(live, lost.key))
        assertContentEquals(id(1), source.sent.last().replyTo, "others may still have the original")
        receive(LiveEvent.AreaChanged(0))
        now += LiveRetention.CLEAR_AFTER_OUT_MS + 1
        receive(LiveEvent.AreaChanged(1))
        assertEquals(emptyList(), lines(), "sent, it goes with the rest")
    }

    @Test
    fun theLimitIsTheOneOfThePacket() = live {
        assertEquals(SendResult.Invalid, chats.sendText(live, "a".repeat(501)))
        assertEquals(SendResult.Invalid, chats.sendText(live, " \n "))
        assertEquals(SendResult.Committed, chats.sendText(live, "a".repeat(500)))
        assertEquals(1, source.sent.size)
    }

    /** The id of a private message is known to two phones. A reply must not tell it to everybody near. */
    @Test
    fun aReplyNamesOnlyAMessageOfTheLiveArea() = live {
        val peer = ByteArray(8) { 1 }
        val private = daos.chats.ensurePrivateChat(peer, 1)
        daos.messages.insertOutgoing(NewOutgoing(id(9), private, peer, "secret", 10, 999, MessageStatus.QUEUED))
        receive(text(1))

        for (target in listOf(key(9), MessageKey("no id"), key(1))) assertEquals(
            SendResult.Committed,
            chats.sendText(live, "re", target),
        )

        assertEquals(listOf(null, null), source.sent.take(2).map { it.replyTo })
        assertContentEquals(id(1), source.sent.last().replyTo)
    }

    @Test
    fun theDetailsNameTheSignerAndTheTimes() = live {
        receive(text(1, sentAt = now - 5))
        receive(text(2, sentAt = now + 60_000)) // a clock ahead of ours
        chats.sendText(live, "mine")

        val signedBy = alex.toHex()
        assertEquals(MessageDetails(at(now - 5), at(now), signedBy = signedBy), chats.messageDetails(live, key(1)))
        assertEquals(
            MessageDetails(at(now + 60_000), at(now), signedBy = signedBy),
            chats.messageDetails(live, key(2)),
            "their claim",
        )
        assertEquals(
            MessageDetails(at(now)),
            chats.messageDetails(live, MessageKey(source.sent.single().messageId.toHex())),
        )
        assertNull(chats.messageDetails(live, key(3)))
        assertNull(chats.messageDetails(live, MessageKey("no id")))
    }

    // What the area refuses whatever the caller does (ADR-044 §12). NoMessaging fails a test that lets something
    // through.

    @Test
    fun reactionsAreRefused() = live {
        receive(text(1))
        assertEquals(SetReactionsResult.Invalid, chats.setReactions(live, key(1), listOf("\uD83D\uDC4D")))
        assertEquals(SetReactionsResult.Invalid, chats.setReactions(live, key(1), emptyList()))
        assertEquals(EditResult.NotAllowed, chats.editText(live, key(1), "new"))
    }

    @Test
    fun nothingIsDeleted() = live {
        receive(text(1))
        chats.sendText(live, "mine")
        val before = messages()
        for (forEveryone in listOf(true, false)) {
            assertEquals(
                DeleteMessagesResult.Committed(0),
                chats.deleteMessages(live, before.map { it.key }, forEveryone),
            )
        }
        assertEquals(before, messages())
    }

    @Test
    fun noTypingAndNoReceiptIsSent() = live {
        receive(text(1))
        chats.setTyping(live, typing = true)
        chats.setTyping(live, typing = false)
        history.markRead(live, key(1))
    }

    @Test
    fun aForwardIntoTheAreaIsRefused() = live {
        assertEquals(SendResult.NotAllowed, chats.forwardText(live, "a private message"))
        assertEquals(emptyList(), source.sent)
        assertEquals(emptyList(), lines())
    }

    /** ADR-049 §6: a picture to everybody near is not wanted, whatever a screen offers. */
    @Test
    fun aPhotoIsRefused() = live {
        assertEquals(
            SendResult.NotAllowed,
            chats.sendPhotos(live, listOf(Photo(byteArrayOf(1), 2, 3, "LEHV6n")), "caption"),
        )
        assertEquals(emptyList(), source.sent)
        assertEquals(emptyList(), lines())
    }

    /** The row on Chats stays the one of the area: no second row, whatever is done to the chat. */
    @Test
    fun theChatsListHasNoLiveRowAndTheRowTakesNoFlags() = live {
        val private = ChatId(daos.chats.ensurePrivateChat(ByteArray(8) { 1 }, 1))
        receive(text(1))
        for (on in listOf(true, false)) {
            chats.setPinned(setOf(live), on)
            assertEquals(0L, flags(), "pin")
            chats.setMuted(setOf(live), on)
            assertEquals(0L, flags(), "mute")
            chats.setArchived(setOf(live), on)
            assertEquals(0L, flags(), "archive")
            assertEquals(listOf(private), chats.chats().first().map { it.id })
        }
        chats.setPinned(setOf(live, private), true)
        assertTrue(chats.chats().first().single().pinned, "the others of a selection are changed")
        assertEquals(1, messages().size)
    }

    /** The table takes any kind and status, so that a later version can add one. */
    @Test
    fun aKindOfALaterVersionIsLeftOutAndAStatusOfOneCountsAsSent() = live {
        receive(text(1))
        for ((id, kind, status) in listOf(Triple("E1", "TEXT", "LATER"), Triple("E2", "LATER", "SENT"))) {
            driver.execute(
                null,
                "INSERT INTO live_message(message_id, chat_id, sent_at, sort_key, kind, body, status) VALUES (X'$id', ${live.value}, 1, 1, '$kind', '$id', '$status')",
                0,
            )
        }

        assertEquals(listOf("E1" to false), messages().filter { it.mine }.map { it.text to it.notSent })
    }

    private fun peerId(bytes: ByteArray) = PeerId.of(bytes.copyOf(8)).toDomain()

    @Test
    fun aPrivateChatWithAStrangerIsMadeOnceAndDoesNotMakeThemKnown() = live {
        receive(text(1))
        val seen = now
        now += 60_000
        val stranger = messages().single().author!!

        val chat = checkNotNull(chats.privateChat(stranger.id))

        assertEquals(chat, chats.privateChat(stranger.id))
        assertEquals(ChatKind.Private("3F2A"), chats.chat(chat).first()?.kind)
        assertEquals(emptyList(), chats.chats().first(), "no row before a message")
        assertEquals(emptyList(), daos.chats.peersUserWroteTo().map { it.toHex() })
        val author = messages().single().author!!
        assertEquals("Alex", author.nickname, "the name stays")
        assertEquals(
            false to at(seen),
            author.known to author.lastSeen,
            "seen with their message, not by opening the chat",
        )
    }

    @Test
    fun aMessageBringsTheChatToChatsAndDeletingItKeepsItThere() = live {
        val chat = checkNotNull(chats.privateChat(peerId(alex)))
        daos.messages.insertOutgoing(
            NewOutgoing(id(9), chat.value, alex.copyOf(8), "hello", 10, 999, MessageStatus.QUEUED),
        )
        assertEquals(listOf(chat), chats.chats().first().map { it.id })
        assertEquals(1, daos.chats.peersUserWroteTo().size, "known now")

        daos.messages.deleteOnThisPhone(listOf(id(9)), 11)
        assertEquals(listOf(chat), chats.chats().first().map { it.id })
    }

    /** The sender's clock may say 1970: the message must still be found. */
    @Test
    fun aFirstMessageOfThePeerShowsTheChatWhateverItsClockSays() = live {
        val chat = checkNotNull(chats.privateChat(peerId(alex)))
        daos.messages.insertIncoming(
            NewIncoming(id(9), chat.value, alex.copyOf(8), 1, sentAtMs = 0, receivedAtMs = now, body = "hi", hops = 0),
        ) {
            0
        }
        assertEquals(listOf(chat), chats.chats().first().map { it.id })

        daos.messages.deleteOnThisPhone(listOf(id(9)), now)
        assertEquals(emptyList(), history.messagesOf(chat))
        assertEquals(listOf(chat), chats.chats().first().map { it.id }, "it does not vanish with its only message")
    }

    /** One transaction each and one row per peer, whichever comes first. */
    @Test
    fun aHandshakeAtTheSameTimeGivesOneChat() = live {
        for ((n, askFirst) in listOf(10 to true, 11 to false)) {
            val whole = ByteArray(32) { n.toByte() }
            val ids = mutableListOf<Long>()
            val ask: suspend () -> Unit = { ids += checkNotNull(chats.privateChat(peerId(whole))).value }
            val handshake: suspend () -> Unit = {
                ids +=
                    checkNotNull(
                        daos.chats.recordPeer(
                            ProvenPeer(whole.copyOf(8), whole, ByteArray(32), ByteArray(32)),
                            nowMs = now,
                        ),
                    )
            }
            val both = if (askFirst) listOf(ask, handshake) else listOf(handshake, ask)
            both.map { step -> scope.launch { step() } }.joinAll()
            assertEquals(2, ids.size)
            assertEquals(1, ids.distinct().size)
        }
    }

    @Test
    fun aChatThatAHandshakeMadeStaysOnChats() = live {
        val whole = ByteArray(32) { 12 }
        val chat =
            ChatId(
                checkNotNull(
                    daos.chats.recordPeer(ProvenPeer(whole.copyOf(8), whole, ByteArray(32), ByteArray(32)), nowMs = 5),
                ),
            )
        assertEquals(chat, chats.privateChat(peerId(whole)))
        assertEquals(listOf(chat), chats.chats().first().map { it.id })
    }

    /** Everybody near is on Chats (review W2, finding 1): also somebody whose chat was opened and left empty. */
    @Test
    fun aSessionBringsAnOpenedChatToChatsOnce() = live {
        val whole = ByteArray(32) { 12 }
        val proven = ProvenPeer(whole.copyOf(8), whole, ByteArray(32), ByteArray(32))
        val chat = checkNotNull(chats.privateChat(peerId(whole)))
        assertEquals(emptyList(), chats.chats().first())

        now += 1_000
        assertEquals(chat.value, daos.chats.recordPeer(proven, nowMs = now))
        val row = chats.chats().first().single()
        assertEquals(chat to at(now), row.id to row.lastActivity)

        daos.chats.recordPeer(proven, nowMs = now + 1_000)
        val next = row.copy(peer = row.peer?.copy(lastSeen = at(now + 1_000)))
        assertEquals(
            next,
            chats.chats().first().single(),
            "the next session moves nothing, the peer was only seen again",
        )
    }

    /** ADR-055 §7.6, by the sweep that runs in the app. */
    @Test
    fun aStrangerGoesAfterThirtyDaysAndAnOpenedChatStays() = live {
        suspend fun met(n: Int) =
            ByteArray(32) { n.toByte() }
                .let {
                    ChatId(
                        checkNotNull(
                            daos.chats.recordPeer(ProvenPeer(it.copyOf(8), it, ByteArray(32), ByteArray(32)), now),
                        ),
                    )
                }
        val stranger = met(12)
        val tapped = met(13)
        chats.markOpened(tapped)
        chats.markOpened(live) // no such mark there, and no harm

        repeat(PeerRetention.KEEP_MS.floorDiv(LiveRetention.SWEEP_EVERY_MS).toInt()) {
            now += LiveRetention.SWEEP_EVERY_MS
            scope.advanceTimeBy(LiveRetention.SWEEP_EVERY_MS)
            scope.runCurrent()
        }
        assertEquals(setOf(stranger, tapped), chats.chats().first().map { it.id }.toSet(), "exactly 30 days")
        now++
        scope.advanceTimeBy(LiveRetention.SWEEP_EVERY_MS)
        scope.runCurrent()

        assertEquals(listOf(tapped), chats.chats().first().map { it.id })
        assertEquals(1, daos.peers.ids().first().size)
    }

    @Test
    fun thereIsNoPrivateChatWithYourself() = live {
        assertNull(chats.privateChat(peerId(self)))
        assertNull(daos.peers.peer(self).first())
    }

    /** Without the keys this phone cannot tell whether the peer is itself. */
    @Test
    fun thereIsNoPrivateChatWhileTheKeysCannotBeRead() = live {
        keysReadable.value = false
        assertNull(chats.privateChat(peerId(alex)))
        assertNull(daos.peers.peer(alex.copyOf(8)).first(), "nothing was made")

        keysReadable.value = true
        assertNotNull(chats.privateChat(peerId(alex)))
    }

    @Test
    fun aPrivateChatIsStillPrivate() = live {
        val peer = ByteArray(8) { 1 }
        val private = ChatId(daos.chats.ensurePrivateChat(peer, 1))
        daos.messages.insertOutgoing(NewOutgoing(id(9), private.value, peer, "secret", 10, 999, MessageStatus.QUEUED))
        receive(text(1))

        assertIs<ChatKind.Private>(chats.chat(private).first()?.kind)
        assertEquals(listOf("secret"), history.entriesOf(private).map { (it as ChatMessage).text })
        assertNull(chats.messageDetails(live, key(9)), "a key of another chat")
        assertNull(chats.messageDetails(private, key(1)))
    }
}
