package com.yet1other.bit.feature.chat.viewer

import com.arkivanov.decompose.DefaultComponentContext
import com.arkivanov.essenty.backhandler.BackDispatcher
import com.arkivanov.essenty.lifecycle.LifecycleRegistry
import com.arkivanov.essenty.lifecycle.destroy
import com.arkivanov.essenty.lifecycle.resume
import com.arkivanov.mvikotlin.main.store.DefaultStoreFactory
import com.yet1other.bit.common.AppDispatchers
import com.yet1other.bit.common.state.WallClock
import com.yet1other.bit.domain.chat.ChatRepository
import com.yet1other.bit.domain.chat.model.ChatHeader
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.domain.chat.model.ChatMessage
import com.yet1other.bit.domain.chat.model.ChatSummary
import com.yet1other.bit.domain.chat.model.DeleteMessagesResult
import com.yet1other.bit.domain.chat.model.MessageDetails
import com.yet1other.bit.domain.chat.model.MessageKey
import com.yet1other.bit.domain.chat.model.MessagePhoto
import com.yet1other.bit.domain.chat.model.PhotoAlbum
import com.yet1other.bit.domain.chat.model.PhotoState
import com.yet1other.bit.domain.chat.model.SendResult
import com.yet1other.bit.domain.chat.model.SetReactionsResult
import com.yet1other.bit.domain.peer.model.PeerName
import com.yet1other.bit.domain.storage.NotStoredException
import com.yet1other.bit.feature.chat.TestHistory
import com.yet1other.bit.feature.chat.share.CopyTimer
import com.yet1other.bit.feature.chat.sheet.forward.ForwardComponent
import com.yet1other.bit.feature.chat.sheet.forward.ForwardResult
import com.yet1other.bit.feature.chat.sheet.forward.PreviewForwardComponent
import com.yet1other.bit.feature.chat.viewer.PhotoViewerComponent.Event
import com.yet1other.bit.feature.chat.viewer.store.PhotoViewerStoreFactory
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Instant
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain

@OptIn(ExperimentalCoroutinesApi::class)
class PhotoViewerComponentTest {

    private val at = Instant.parse("2026-12-25T10:00:00Z")
    private val entries = MutableStateFlow(emptyList<ChatMessage>())
    private val history = TestHistory { entries }
    private val exported = mutableListOf<Byte>()
    private val deleted = mutableListOf<String>()
    private var saving: suspend () -> SaveResult = { SaveResult.Saved }
    private var copyFails = false
    private var writing: CompletableDeferred<Unit>? = null
    private val time = TestCoroutineScheduler()
    private var unreadable = false
    private var forwardOutput: ((ForwardComponent.Output) -> Unit)? = null
    private val forwardKeys = mutableListOf<MessageKey>()
    private var closed = 0
    private val lifecycle = LifecycleRegistry()
    private val back = BackDispatcher()
    private val events = mutableListOf<Event>()

    private val chats =
        object : ChatRepository {
            override fun chats(): Flow<List<ChatSummary>> = flowOf(emptyList())

            override fun chat(id: ChatId): Flow<ChatHeader?> = flowOf(null)

            override suspend fun sendText(chat: ChatId, text: String, replyTo: MessageKey?): SendResult =
                SendResult.Committed

            override suspend fun photoContent(chat: ChatId, key: MessageKey): ByteArray? {
                if (unreadable) throw NotStoredException(IllegalStateException())
                return byteArrayOf(key.value.last().code.toByte())
            }

            override suspend fun setReactions(chat: ChatId, key: MessageKey, emoji: List<String>) =
                SetReactionsResult.Committed

            override suspend fun setTyping(chat: ChatId, typing: Boolean) = Unit

            override suspend fun setPinned(chats: Set<ChatId>, on: Boolean) = Unit

            override suspend fun setArchived(chats: Set<ChatId>, on: Boolean) = Unit

            override suspend fun setMuted(chats: Set<ChatId>, on: Boolean) = Unit

            override suspend fun messageDetails(chat: ChatId, key: MessageKey): MessageDetails? = null

            override suspend fun deleteMessages(chat: ChatId, keys: List<MessageKey>, forEveryone: Boolean) =
                DeleteMessagesResult.Committed(0)
        }

    private val export =
        object : PhotoExport {
            override suspend fun save(jpeg: ByteArray): SaveResult {
                exported += jpeg.single()
                return saving()
            }

            override suspend fun copy(jpeg: ByteArray): String? {
                exported += jpeg.single()
                writing?.await()
                return "copy".takeUnless { copyFails }
            }

            override fun delete(path: String) {
                deleted += path
            }

            override fun clean() = Unit
        }

    @BeforeTest fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @AfterTest
    fun tearDown() {
        lifecycle.destroy()
        Dispatchers.resetMain()
    }

    private fun text(key: String) = ChatMessage(MessageKey(key), "hi", mine = false, status = null, at = at)

    private fun photo(
        key: String,
        mine: Boolean = false,
        state: PhotoState = PhotoState.Complete,
        covered: Boolean = false,
    ) =
        ChatMessage(
            MessageKey(key),
            "",
            mine = mine,
            status = null,
            at = at,
            photo = MessagePhoto(1280, 960, "blur", state, 3, 3, covered = covered),
        )

    private fun viewer(
        first: String,
        known: List<ChatMessage> = entries.value,
        uncovered: Set<String> = emptySet(),
        canForward: Boolean = true,
    ): PhotoViewerComponent {
        lifecycle.resume()
        val forward = ForwardComponent.Factory { _, _, keys, onOutput ->
            forwardKeys += keys
            forwardOutput = onOutput
            PreviewForwardComponent(onOutput = onOutput)
        }
        val clock =
            object : WallClock {
                override fun nowEpochMs(): Long = at.toEpochMilliseconds()
            }
        val shared =
            SharedPhotos(
                export,
                CopyTimer(AppDispatchers(default = StandardTestDispatcher(time)), WallClock { time.currentTime }),
                AppDispatchers(default = Dispatchers.Unconfined),
            )
        val component =
            DefaultPhotoViewerComponentFactory(
                PhotoViewerStoreFactory(DefaultStoreFactory(), history, chats, export, shared),
                chats,
                shared,
                forward,
                clock,
            )(
                DefaultComponentContext(lifecycle, backHandler = back),
                ChatId(1),
                MessageKey(first),
                known,
                uncovered.mapTo(HashSet(), ::MessageKey),
                PeerName("Sam", "3F2A"),
                canForward,
            ) {
                closed++
            }
        component.events.onEach { events += it }.launchIn(TestScope(UnconfinedTestDispatcher()))
        return component
    }

    private fun PhotoViewerComponent.keys() = model.value.photos.map { it.key.value }

    @Test
    fun itShowsOnlyThePhotosThatCanBeSeen() {
        entries.value =
            listOf(
                photo("a"),
                text("t"),
                photo("r", state = PhotoState.Receiving),
                photo("x", state = PhotoState.Broken),
                photo("n", state = PhotoState.NoSpace),
                photo("c", covered = true),
                photo("u", covered = true),
                photo("m", mine = true),
            )

        val viewer = viewer("a", uncovered = setOf("u"))

        assertEquals(listOf("a", "u", "m"), viewer.keys())
        assertEquals("a", viewer.model.value.current.value)
        assertEquals(
            PeerName("Sam", "3F2A") to null,
            viewer.model.value.photos.first().sender to viewer.model.value.photos.last().sender,
        )
    }

    @Test
    fun theViewerGoesThroughAnAlbumInTheOrderOfItsGrid() {
        fun ofAlbum(key: String, index: Int) =
            photo(key).let { it.copy(photo = it.photo!!.copy(album = PhotoAlbum("x", index, count = 2))) }
        entries.value = listOf(photo("a"), ofAlbum("2", 1), ofAlbum("1", 0), photo("b"))

        assertEquals(listOf("a", "1", "2", "b"), viewer("1").keys())
    }

    @Test
    fun aSwipeToTheFirstPhotoThatIsKnownLoadsMoreOnce() {
        entries.value =
            listOf(
                photo("0"),
                text("1"),
                text("2"),
                photo("3"),
                photo("4"),
                text("5"),
                text("6"),
                text("7"),
                photo("8"),
            )
        history.side = 1
        history.more = 1

        val viewer = viewer("4")
        assertEquals(listOf("3", "4"), viewer.keys())
        viewer.onPhotoShown(MessageKey("3"))
        assertEquals(
            listOf("3", "4"),
            viewer.keys(),
            "one step only: the stretch without photos is not read to its end",
        )
        viewer.onPhotoShown(MessageKey("4"))
        viewer.onPhotoShown(MessageKey("3"))
        viewer.onPhotoShown(MessageKey("4"))
        viewer.onPhotoShown(MessageKey("3"))

        assertTrue("0" in viewer.keys())
        assertEquals("3", viewer.model.value.current.value)
        assertEquals(emptyList(), history.marks, "the viewer reads nothing as read")
    }

    @Test
    fun aDeletedPhotoGivesItsPlaceToTheNextAndTheLastOneCloses() {
        entries.value = listOf(photo("a"), photo("b"), photo("c"))
        val viewer = viewer("b")

        entries.value = listOf(photo("a"), photo("c"))
        assertEquals("c", viewer.model.value.current.value)
        entries.value = listOf(photo("a"))
        assertEquals("a", viewer.model.value.current.value)
        assertEquals(0, closed)

        entries.value = listOf(text("t"))
        assertEquals(1, closed)
        assertEquals(listOf("a"), viewer.keys(), "never empty while it closes")
    }

    @Test
    fun aPhotoRemovedFromThePhoneWhileItIsOpenGivesItsPlaceToTheNextAndTheLastOneCloses() {
        entries.value = listOf(photo("a"), photo("b"))
        val viewer = viewer("a")

        entries.value = listOf(photo("a", state = PhotoState.Removed), photo("b"))
        assertEquals(listOf("b"), viewer.keys())
        assertEquals("b", viewer.model.value.current.value)

        entries.value = listOf(photo("a", state = PhotoState.Removed), photo("b", state = PhotoState.Removed))
        assertEquals(1, closed)
    }

    @Test
    fun saveIsForThePhotoOnTheScreenAndOnlyOnceAtATime() {
        entries.value = listOf(photo("a"), photo("b"))
        val viewer = viewer("a")
        viewer.onPhotoShown(MessageKey("b"))
        val gate = CompletableDeferred<SaveResult>()
        saving = { gate.await() }

        viewer.onSaveClicked()
        viewer.onSaveClicked()
        viewer.onShareClicked()
        assertTrue(viewer.model.value.busy)
        gate.complete(SaveResult.NotAllowed)

        assertEquals(listOf('b'.code.toByte()), exported)
        assertEquals(listOf<Event>(Event.SaveNotAllowed), events)
        assertFalse(viewer.model.value.busy)
        saving = { SaveResult.Saved }
        viewer.onSaveClicked()
        saving = { SaveResult.Failed }
        viewer.onSaveClicked()
        assertEquals(listOf<Event>(Event.SaveNotAllowed, Event.Saved, Event.SaveFailed), events)
    }

    @Test
    fun shareGivesAFileThatIsDeletedAfterwards() {
        entries.value = listOf(photo("a"))
        val viewer = viewer("a")

        viewer.onShareClicked()
        assertEquals(listOf<Event>(Event.Share("copy")), events)
        viewer.onShareEnded("copy")
        assertEquals(listOf("copy"), deleted)

        copyFails = true
        viewer.onShareClicked()
        copyFails = false
        unreadable = true
        viewer.onShareClicked()
        viewer.onSaveClicked()
        assertEquals(listOf<Event>(Event.Share("copy"), Event.ShareFailed, Event.ShareFailed, Event.SaveFailed), events)
    }

    @Test
    fun aFileNobodySpeaksOfGoesInTenMinutes() {
        entries.value = listOf(photo("a"))
        viewer("a").onShareClicked()

        time.advanceTimeBy(CopyTimer.LIFE_MS - 1)
        assertEquals(emptyList(), deleted)
        time.advanceTimeBy(2)
        assertEquals(listOf("copy"), deleted)
    }

    @Test
    fun aViewerThatClosesWhileTheFileIsWrittenLeavesNone() {
        entries.value = listOf(photo("a"))
        writing = CompletableDeferred()
        viewer("a").onShareClicked()
        lifecycle.destroy()
        writing!!.complete(Unit)
        assertEquals(emptyList(), events)

        time.advanceTimeBy(CopyTimer.LIFE_MS + 1)
        assertEquals(listOf("copy"), deleted)
    }

    @Test
    fun forwardOpensOverThePhotoAndSaysHowItEnded() {
        entries.value = listOf(photo("a"), photo("b"))
        val viewer = viewer("b")

        viewer.onForwardClicked()
        assertNotNull(viewer.sheetSlot.value.child)
        assertEquals(listOf(MessageKey("b")), forwardKeys)
        back.back()
        assertNull(viewer.sheetSlot.value.child, "Back closes the sheet first")

        viewer.onForwardClicked()
        forwardOutput?.invoke(
            ForwardComponent.Output.Sent(
                CompletableDeferred(ForwardResult(chats = 2, asked = 2, stored = 2, toSavedOnly = false)),
            ),
        )
        assertNull(viewer.sheetSlot.value.child)
        viewer.onForwardClicked()
        forwardOutput?.invoke(
            ForwardComponent.Output.Sent(
                CompletableDeferred(ForwardResult(chats = 1, asked = 0, stored = 0, toSavedOnly = true)),
            ),
        )
        assertEquals(listOf(Event.Forwarded(2, toSavedOnly = false), Event.ForwardFailed(toSavedOnly = true)), events)

        val other = viewer("a", canForward = false)
        other.onForwardClicked()
        assertNull(other.sheetSlot.value.child)
    }
}
