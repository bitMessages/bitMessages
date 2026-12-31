package com.yet1other.bit.feature.chat.sendfile

import com.arkivanov.decompose.DefaultComponentContext
import com.arkivanov.essenty.backhandler.BackDispatcher
import com.arkivanov.essenty.lifecycle.LifecycleRegistry
import com.arkivanov.essenty.lifecycle.destroy
import com.arkivanov.essenty.lifecycle.resume
import com.arkivanov.mvikotlin.core.utils.isAssertOnMainThreadEnabled
import com.arkivanov.mvikotlin.main.store.DefaultStoreFactory
import com.yet1other.bit.common.AppDispatchers
import com.yet1other.bit.domain.chat.ChatRepository
import com.yet1other.bit.domain.chat.model.ChatHeader
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.domain.chat.model.ChatSummary
import com.yet1other.bit.domain.chat.model.DeleteMessagesResult
import com.yet1other.bit.domain.chat.model.MessageDetails
import com.yet1other.bit.domain.chat.model.MessageKey
import com.yet1other.bit.domain.chat.model.SendResult
import com.yet1other.bit.domain.chat.model.SetReactionsResult
import com.yet1other.bit.domain.file.FileLimits
import com.yet1other.bit.domain.storage.NotStoredException
import com.yet1other.bit.feature.chat.files.ChatFiles
import com.yet1other.bit.feature.chat.photos.TestPhotoCopies
import com.yet1other.bit.feature.chat.sendfile.SendFileComponent.File
import com.yet1other.bit.feature.chat.sendfile.SendFileComponent.Output
import com.yet1other.bit.feature.chat.sendfile.store.SendFileStoreFactory
import com.yet1other.bit.feature.chat.store.ChatOpener
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain

class SendFileComponentTest {
    private data class Sent(val path: String, val name: String, val caption: String, val replyTo: MessageKey?)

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

            override suspend fun sendFile(
                chat: ChatId,
                path: String,
                name: String,
                caption: String,
                replyTo: MessageKey?,
            ): SendResult {
                sent += Sent(path, name, caption, replyTo)
                gate?.await()
                if (full) throw NotStoredException(IllegalStateException())
                return result
            }
        }
    private val lifecycle = LifecycleRegistry()
    private val back = BackDispatcher()
    private val outputs = mutableListOf<Output>()
    private val copies = TestPhotoCopies()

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

    private fun page(
        name: String? = "trail-map.pdf",
        size: Long = 840_000,
        copy: suspend () -> FileCopy = { FileCopy.Done(name, size) },
    ): SendFileComponent {
        val dispatchers = AppDispatchers(io = Dispatchers.Unconfined)
        val files = ChatFiles(repository, ChatOpener(repository, dispatchers), dispatchers)
        val picked = PickedFile { path ->
            copies.files += path
            copy()
        }
        return DefaultSendFileComponentFactory(SendFileStoreFactory(DefaultStoreFactory(), copies, files, dispatchers))
            .invoke(
                DefaultComponentContext(lifecycle, backHandler = back),
                ChatId(1),
                picked,
                MessageKey("r"),
                outputs::add,
            )
    }

    @Test
    fun theFileGoesWithItsNameTheCaptionAndTheReply() {
        val page = page()
        assertEquals(File.Ready("trail-map.pdf", 840_000), page.model.value.file)
        page.onCaptionChanged("  Camp ")
        page.onSendClicked()

        assertEquals(Sent("copy-1", "trail-map.pdf", "Camp", MessageKey("r")), sent.single())
        assertEquals(listOf<Output>(Output.Sent), outputs)
        assertEquals(setOf("copy-1"), copies.files, "the page still has it")
        lifecycle.destroy()
        assertEquals(emptySet(), copies.files)
    }

    @Test
    fun aNameFromOutsideIsOnlyAName() {
        assertEquals(File.Ready("a.pdf", 1), page("../../databases/a.pdf", 1).model.value.file)
        assertEquals(File.Ready("file", 1), page("..", 1).model.value.file)
        assertEquals(File.Ready("file", 1), page(null, 1).model.value.file)
        assertEquals(setOf("copy-1", "copy-2", "copy-3"), copies.files, "no path is made of it")
    }

    @Test
    fun whatCannotBeSentIsSaidAndLeavesNoCopy() {
        for ((copy, shown) in
            listOf(
                FileCopy.TooLarge to File.TooLarge,
                FileCopy.Unreadable to File.Unreadable,
                FileCopy.Done("a", 0) to File.Unreadable,
            )) {
            val page = page { copy }
            assertEquals(shown, page.model.value.file)
            assertFalse(page.model.value.canSend)
            page.onSendClicked()
        }
        assertEquals(emptySet(), copies.files)
        assertEquals(emptyList(), sent)
    }

    @Test
    fun leavingWhileItIsReadDeletesTheCopy() {
        val reading = CompletableDeferred<FileCopy>()
        val page = page { reading.await() }
        assertEquals(File.Reading, page.model.value.file)
        assertFalse(page.model.value.canSend)
        lifecycle.destroy()
        assertEquals(emptySet(), copies.files)
    }

    @Test
    fun aCaptionHasItsOwnLimit() {
        val page = page()
        page.onCaptionChanged("a".repeat(FileLimits.MAX_CAPTION_BYTES) + " ")
        assertTrue(page.model.value.canSend)
        page.onCaptionChanged("a".repeat(FileLimits.MAX_CAPTION_BYTES + 1))
        assertFalse(page.model.value.canSend)
        assertEquals(true, page.model.value.counter?.over)
    }

    @Test
    fun whatIsNotStoredStaysOnThePageAndCanBeSentAgain() {
        val page = page()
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

        full = false
        result = SendResult.Committed
        page.onSendClicked()
        assertEquals(listOf<Output>(Output.Sent), outputs)
        assertEquals(setOf("copy-1"), sent.map { it.path }.toSet())
    }

    @Test
    fun whileItSendsThePageStaysOpenAndSendGoesOnce() {
        gate = CompletableDeferred()
        val page = page()
        page.onSendClicked()
        page.onSendClicked()
        page.onCloseClicked()
        assertTrue(back.back(), "Back goes no further")
        assertEquals(emptyList(), outputs)
        assertEquals(1, sent.size)

        full = true
        gate!!.complete(Unit)
        assertFalse(back.isEnabled)
        page.onCloseClicked()
        assertEquals(listOf<Output>(Output.Closed), outputs)
    }

    @Test
    fun aSendGoesOnWithoutThePageAndKeepsItsCopyUntilItEnds() {
        gate = CompletableDeferred()
        page().onSendClicked()
        lifecycle.destroy()
        assertEquals(setOf("copy-1"), copies.files)
        gate!!.complete(Unit)
        assertEquals(emptySet(), copies.files)
        assertEquals(emptyList(), outputs)
    }
}
