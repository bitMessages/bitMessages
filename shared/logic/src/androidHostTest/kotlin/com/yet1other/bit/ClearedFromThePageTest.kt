package com.yet1other.bit

import com.arkivanov.decompose.DefaultComponentContext
import com.arkivanov.essenty.lifecycle.LifecycleRegistry
import com.arkivanov.essenty.lifecycle.destroy
import com.arkivanov.essenty.lifecycle.resume
import com.arkivanov.mvikotlin.core.utils.isAssertOnMainThreadEnabled
import com.yet1other.bit.database.message.model.MessageStatus
import com.yet1other.bit.database.message.model.NewMedia
import com.yet1other.bit.database.message.model.NewOutgoing
import com.yet1other.bit.database.message.model.NewOwnPhoto
import com.yet1other.bit.database.message.model.NewPart
import com.yet1other.bit.database.message.model.NewPhoto
import com.yet1other.bit.database.saved.model.NewSaved
import com.yet1other.bit.database.saved.model.NewSavedPhoto
import com.yet1other.bit.di.SilentRadio
import com.yet1other.bit.di.TestAppGraph
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.domain.chat.model.ChatMessage
import com.yet1other.bit.domain.chat.model.HistoryPlace
import com.yet1other.bit.domain.chat.model.PhotoState
import com.yet1other.bit.domain.storage.model.MediaKeeping
import com.yet1other.bit.domain.storage.model.StoredKind
import com.yet1other.bit.feature.tab.settings.page.data.DataStorageComponent
import com.yet1other.bit.feature.tab.settings.page.data.storage.StorageComponent
import dev.zacsweers.metro.createGraphFactory
import java.util.concurrent.Executors
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.time.Clock
import kotlin.time.Duration.Companion.days
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

/**
 * From the page Data and storage down to the real database: neither Clear nor a period removes what is in Saved
 * messages or still waits in the Outbox (ADR-063). Each kind by itself is in StorageRepositoryTest.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ClearedFromThePageTest {
    private val main = Executors.newSingleThreadExecutor().asCoroutineDispatcher()
    private val lifecycle = LifecycleRegistry()
    private val graph = createGraphFactory<TestAppGraph.Factory>().create(SilentRadio)
    private val peer = ByteArray(8) { 7 }
    private var next = 0

    private fun id() = ByteArray(16).also { it[15] = (++next).toByte() }

    @BeforeTest
    fun setUp() {
        isAssertOnMainThreadEnabled = false
        Dispatchers.setMain(main)
    }

    @AfterTest
    fun tearDown() {
        runBlocking { withContext(Dispatchers.Main) { lifecycle.destroy() } }
        // Not reset: see ChatOutOfSightTest.
        Dispatchers.setMain(Dispatchers.Unconfined)
        isAssertOnMainThreadEnabled = true
        main.close()
    }

    /** Ten days old, as everything here: a photo to [peer] of [size] bytes. */
    private suspend fun photo(chat: Long, size: Int, delivered: Boolean) {
        val at = (Clock.System.now() - 10.days).toEpochMilliseconds()
        val (id, part) = id() to id()
        val message = NewOutgoing(id, chat, peer, "", at, at + 1_000.days.inWholeMilliseconds, MessageStatus.SENDING)
        val media =
            NewMedia("image/jpeg", size, parts = 1, sha256 = ByteArray(32), photo = NewPhoto(4, 3, "blur", null))
        graph.messageDao.insertOutgoingPhotos(
            listOf(NewOwnPhoto(message, media, listOf(NewPart(0, part, ByteArray(size))))),
        ) { _, _ ->
            ByteArray(1)
        }
        if (delivered) listOf(part, id).forEach { graph.messageDao.markDelivered(it, at) }
    }

    /** With one photo delivered, one waiting and one in Saved messages. [test] says when it is done. */
    private fun withThree(test: suspend (page: DataStorageComponent) -> Unit) = runBlocking {
        val chat = graph.chatDao.ensurePrivateChat(peer, 1)
        photo(chat, DELIVERED, delivered = true)
        photo(chat, WAITING, delivered = false)
        val saved = NewSaved(id(), "", (Clock.System.now() - 10.days).toEpochMilliseconds(), null)
        graph.savedDao.insertPhotos(listOf(NewSavedPhoto(saved, NewPhoto(4, 3, "blur", null), ByteArray(SAVED))))

        val page =
            withContext(Dispatchers.Main) {
                lifecycle.resume()
                graph.dataStorageFactory(DefaultComponentContext(lifecycle)) {}
            }
        withContext(Dispatchers.Main) { test(page) }

        val after = graph.storageRepository.usage().kinds
        assertEquals(WAITING.toLong(), after[StoredKind.Photos]?.bytes)
        assertEquals(SAVED.toLong(), after[StoredKind.Saved]?.bytes)
        assertEquals(1, graph.messageDao.outboxItems().first().size)
        val states = photosOf(ChatId(chat))
        assertEquals(1, states.count { it == PhotoState.Removed }, "the one that was delivered: $states")
        assertEquals(2, states.size)
        assertEquals(0, photosOf(graph.savedMessages.chat()).count { it == PhotoState.Removed })
    }

    private suspend fun photosOf(chat: ChatId): List<PhotoState?> =
        graph.chatHistory
            .history(chat, HistoryPlace.FirstUnread)
            .window
            .first()
            .entries
            .filterIsInstance<ChatMessage>()
            .map { it.photo?.state }

    private suspend fun until(what: () -> Boolean) = withTimeout(30_000) { while (!what()) delay(20) }

    @Test
    fun clearTakesOnlyWhatIsDelivered() = withThree { page ->
        page.onStorageClicked()
        val storage = assertNotNull(page.pageSlot.value.child?.instance)
        until { storage.model.value.usage != null }
        assertEquals(DELIVERED.toLong(), storage.model.value.usage?.clearable, "the button says what really goes")

        storage.onClearClicked()
        assertIs<StorageComponent.Dialog.Clear>(storage.dialogSlot.value.child?.instance)
        storage.onClearConfirmed()
        until { !storage.model.value.clearing }
        assertEquals(0, storage.model.value.usage?.clearable)
    }

    @Test
    fun aPeriodTakesOnlyWhatIsDelivered() = withThree { page ->
        until { page.model.value.usage?.kinds?.get(StoredKind.Photos)?.bytes == (DELIVERED + WAITING).toLong() }
        page.onKeepingClicked()
        assertIs<DataStorageComponent.Dialog.KeepingChoice>(page.dialogSlot.value.child?.instance).component.run {
            onOptionSelected(MediaKeeping.Week)
            onConfirmClicked()
        }
        until { page.model.value.usage?.kinds?.get(StoredKind.Photos)?.bytes == WAITING.toLong() }
        assertEquals(MediaKeeping.Week, page.model.value.keeping)
    }

    private companion object {
        const val DELIVERED = 1_000
        const val WAITING = 300
        const val SAVED = 40
    }
}
