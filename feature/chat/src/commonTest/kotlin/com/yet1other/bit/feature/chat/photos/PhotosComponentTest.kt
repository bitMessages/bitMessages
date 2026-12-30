package com.yet1other.bit.feature.chat.photos

import com.arkivanov.decompose.DefaultComponentContext
import com.arkivanov.essenty.backhandler.BackDispatcher
import com.arkivanov.essenty.lifecycle.LifecycleRegistry
import com.arkivanov.essenty.lifecycle.destroy
import com.arkivanov.essenty.lifecycle.resume
import com.arkivanov.mvikotlin.core.utils.isAssertOnMainThreadEnabled
import com.yet1other.bit.domain.chat.ChatRepository
import com.yet1other.bit.domain.chat.model.ChatHeader
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.domain.chat.model.ChatSummary
import com.yet1other.bit.domain.chat.model.DeleteMessagesResult
import com.yet1other.bit.domain.chat.model.MessageDetails
import com.yet1other.bit.domain.chat.model.MessageKey
import com.yet1other.bit.domain.chat.model.SendResult
import com.yet1other.bit.domain.chat.model.SetReactionsResult
import com.yet1other.bit.domain.photo.Photo
import com.yet1other.bit.domain.photo.PhotoLimits
import com.yet1other.bit.domain.photo.PhotoResult
import com.yet1other.bit.domain.storage.NotStoredException
import com.yet1other.bit.feature.chat.photos.PhotosComponent.Output
import com.yet1other.bit.feature.chat.photos.PhotosComponent.PhotoStatus
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain

class PhotosComponentTest {
    private class Sent(val photos: List<Photo>, val caption: String, val replyTo: MessageKey?)

    private val sent = mutableListOf<Sent>()
    private var result: SendResult = SendResult.Committed
    private var full = false
    private var gate: CompletableDeferred<Unit>? = null
    private val repository =
        object : ChatRepository {
            override fun chats(): Flow<List<ChatSummary>> = emptyFlow()

            override fun chat(id: ChatId): Flow<ChatHeader?> = emptyFlow()

            override suspend fun messageDetails(chat: ChatId, key: MessageKey): MessageDetails? = null

            override suspend fun sendText(chat: ChatId, text: String, replyTo: MessageKey?) = SendResult.NotAllowed

            override suspend fun setReactions(chat: ChatId, key: MessageKey, emoji: List<String>) =
                SetReactionsResult.Invalid

            override suspend fun deleteMessages(chat: ChatId, keys: List<MessageKey>, forEveryone: Boolean) =
                DeleteMessagesResult.NotOwn

            override suspend fun setTyping(chat: ChatId, typing: Boolean) = Unit

            override suspend fun setPinned(chats: Set<ChatId>, on: Boolean) = Unit

            override suspend fun setArchived(chats: Set<ChatId>, on: Boolean) = Unit

            override suspend fun setMuted(chats: Set<ChatId>, on: Boolean) = Unit

            override suspend fun markOpened(chat: ChatId) = Unit

            override suspend fun sendPhotos(
                chat: ChatId,
                photos: List<Photo>,
                caption: String,
                replyTo: MessageKey?,
            ): SendResult {
                sent += Sent(photos, caption, replyTo)
                gate?.await()
                if (full) throw NotStoredException(IllegalStateException())
                return result
            }
        }
    private val lifecycle = LifecycleRegistry()
    private val back = BackDispatcher()
    private val outputs = mutableListOf<Output>()
    private val copies = TestPhotoCopies()
    private val encoded = mutableListOf<String>()
    private var encoding: CompletableDeferred<Unit>? = null

    @BeforeTest
    fun setUp() {
        isAssertOnMainThreadEnabled = false
        Dispatchers.setMain(UnconfinedTestDispatcher())
        lifecycle.resume()
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
        isAssertOnMainThreadEnabled = true
    }

    private val good = PickedPhoto { path -> copies.files.add(path) }

    /** What the system gives in part, as a photo of the cloud without a connection. */
    private val cutOff = PickedPhoto { path ->
        copies.files.add(path)
        false
    }

    private fun page(
        vararg picked: PickedPhoto,
        encode: (String) -> PhotoResult = { PhotoResult.Done(testPhoto(encoded.size)) },
    ): PhotosComponent =
        testPhotos(repository, copies) { path ->
                assertEquals(setOf(path), copies.files, "one copy at a time")
                encoding?.await()
                encoded += path
                encode(path)
            }
            .invoke(
                DefaultComponentContext(lifecycle, backHandler = back),
                ChatId(1),
                picked.toList(),
                MessageKey("r"),
                outputs::add,
            )

    private fun PhotosComponent.statuses() = model.value.photos.map { it.status }

    @Test
    fun thePhotosArePreparedAndTheirCopiesDeleted() {
        val page = page(good, cutOff, good)

        assertEquals(listOf(PhotoStatus.Ready, PhotoStatus.Unreadable, PhotoStatus.Ready), page.statuses())
        assertEquals(emptySet(), copies.files)
        assertEquals(2, encoded.size, "what did not copy is not read")
        assertEquals(1280 to 960, page.model.value.photos.first().run { width to height })
        assertContentEquals(byteArrayOf(1), page.photo("0"))
        assertNull(page.photo("1"))
    }

    @Test
    fun thoseThatCanGoAreSentWithTheCaptionAndTheReply() {
        val page = page(good, cutOff, good)
        page.onCaptionChanged("  Camp ")
        page.onSendClicked()

        val album = sent.single()
        assertEquals(listOf<Byte>(1, 2), album.photos.map { it.jpeg.single() })
        assertEquals("Camp", album.caption)
        assertEquals(MessageKey("r"), album.replyTo)
        assertEquals(listOf<Output>(Output.Sent), outputs)
    }

    @Test
    fun nothingGoesWhileAPhotoIsPreparedOrWhenNoneCan() {
        encoding = CompletableDeferred()
        val page = page(good)
        assertEquals(listOf(PhotoStatus.Preparing), page.statuses())
        page.onSendClicked()
        assertEquals(0, sent.size)
        encoding!!.complete(Unit)
        assertTrue(page.model.value.canSend)

        val none = page(good) { PhotoResult.Unreadable }
        assertFalse(none.model.value.canSend)
        none.onSendClicked()
        assertEquals(0, sent.size)
    }

    @Test
    fun leavingThePageInTheMiddleDeletesTheCopy() {
        encoding = CompletableDeferred()
        page(good, good)
        assertEquals(1, copies.files.size)

        lifecycle.destroy()

        assertEquals(emptySet(), copies.files)
        assertEquals(emptyList(), encoded)
    }

    /** Says when it is discarded: a photo of the camera is a file of this app. */
    private class Discarded(private val copies: TestPhotoCopies, private val whole: Boolean = true) : PickedPhoto {
        var read = false
        var discarded = false

        override suspend fun copyTo(path: String): Boolean {
            read = true
            copies.files += path
            return whole
        }

        override fun discard() {
            discarded = true
        }
    }

    @Test
    fun whateverThePageDoesNotTakeIsDiscarded() {
        val (whole, cut) = Discarded(copies) to Discarded(copies, whole = false)
        page(whole, cut)
        assertTrue(whole.discarded && cut.discarded, "nothing is left of what was read either")

        val eleventh = Discarded(copies)
        page(*Array(PhotoLimits.MAX_ALBUM) { good }, eleventh)
        assertTrue(eleventh.discarded)

        encoding = CompletableDeferred()
        val (first, removed, never) = List(3) { Discarded(copies) }
        val page = page(first, removed, never)
        page.onRemoveClicked("1")
        assertTrue(removed.discarded)
        assertFalse(first.discarded || never.discarded)

        lifecycle.destroy()
        assertTrue(first.discarded && never.discarded)
        assertFalse(removed.read || never.read)
    }

    @Test
    fun aPhotoThatWasTakenOutIsNotSentAndTheLastOneClosesThePage() {
        val page = page(good, good)
        page.onRemoveClicked("0")
        assertEquals(listOf("1"), page.model.value.photos.map { it.key })
        assertEquals(emptyList(), outputs)

        page.onRemoveClicked("1")
        assertEquals(listOf<Output>(Output.Closed), outputs)
    }

    @Test
    fun anAlbumTakesTenAndSaysThatTheRestIsLeftOut() {
        assertFalse(page(*Array(PhotoLimits.MAX_ALBUM) { good }).model.value.leftOut)

        val page = page(*Array(PhotoLimits.MAX_ALBUM + 1) { good })
        assertEquals(PhotoLimits.MAX_ALBUM, page.model.value.photos.size)
        assertTrue(page.model.value.leftOut)
    }

    @Test
    fun aCaptionHasItsOwnLimit() {
        val page = page(good)
        page.onCaptionChanged("a".repeat(PhotoLimits.MAX_CAPTION_BYTES) + " ")
        assertTrue(page.model.value.canSend)

        page.onCaptionChanged("a".repeat(PhotoLimits.MAX_CAPTION_BYTES + 1))
        assertFalse(page.model.value.canSend)
        assertEquals(true, page.model.value.counter?.over)
        page.onSendClicked()
        assertEquals(0, sent.size)
    }

    @Test
    fun whatIsNotStoredStaysOnThePageAndCanBeSentAgain() {
        val page = page(good)
        page.onCaptionChanged("Camp")
        for (refused in listOf(SendResult.Invalid, SendResult.NoSuchChat, SendResult.NotAllowed)) {
            result = refused
            page.onSendClicked()
            assertTrue(page.model.value.notSent, "$refused")
        }
        full = true
        page.onSendClicked()
        assertTrue(page.model.value.notSent)
        assertEquals("Camp", page.model.value.caption)
        assertEquals(emptyList(), outputs)

        full = false
        result = SendResult.Committed
        page.onSendClicked()
        assertEquals(listOf<Output>(Output.Sent), outputs)
    }

    @Test
    fun whileItSendsThePageStaysOpen() {
        gate = CompletableDeferred()
        val page = page(good)
        assertFalse(back.isEnabled)
        page.onSendClicked()

        page.onCloseClicked()
        assertTrue(back.back(), "Back goes no further")
        assertEquals(emptyList(), outputs)

        full = true
        gate!!.complete(Unit)
        assertTrue(page.model.value.notSent)
        assertFalse(back.isEnabled)
        page.onCloseClicked()
        assertEquals(listOf<Output>(Output.Closed), outputs)
    }

    @Test
    fun sendGoesOnceAndAlsoWhenThePageIsLeft() {
        gate = CompletableDeferred()
        val page = page(good)
        page.onSendClicked()
        page.onSendClicked()
        page.onRemoveClicked("0")
        assertTrue(page.model.value.sending)
        assertEquals(1, page.model.value.photos.size)

        lifecycle.destroy()
        gate!!.complete(Unit)
        assertEquals(1, sent.size)
        assertEquals(emptyList(), outputs)
    }
}
