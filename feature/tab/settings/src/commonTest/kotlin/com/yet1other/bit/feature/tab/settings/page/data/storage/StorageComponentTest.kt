package com.yet1other.bit.feature.tab.settings.page.data.storage

import com.arkivanov.decompose.DefaultComponentContext
import com.arkivanov.essenty.lifecycle.LifecycleRegistry
import com.arkivanov.essenty.lifecycle.resume
import com.arkivanov.mvikotlin.core.utils.isAssertOnMainThreadEnabled
import com.arkivanov.mvikotlin.main.store.DefaultStoreFactory
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.domain.storage.model.ChatAmount
import com.yet1other.bit.domain.storage.model.StoredAmount
import com.yet1other.bit.domain.storage.model.StoredKind
import com.yet1other.bit.feature.tab.settings.ChatTitle
import com.yet1other.bit.feature.tab.settings.FakeChats
import com.yet1other.bit.feature.tab.settings.FakeStorage
import com.yet1other.bit.feature.tab.settings.chatWith
import com.yet1other.bit.feature.tab.settings.page.data.storage.StorageComponent.Dialog
import com.yet1other.bit.feature.tab.settings.page.data.storage.StorageComponent.Notice
import com.yet1other.bit.feature.tab.settings.page.data.storage.StorageComponent.Usage
import com.yet1other.bit.feature.tab.settings.page.data.storage.store.StorageStoreFactory
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain

@OptIn(ExperimentalCoroutinesApi::class)
class StorageComponentTest {
    private val storage =
        FakeStorage(
            StoredKind.Saved to StoredAmount(47, 47),
            StoredKind.Files to StoredAmount(39, 0),
            StoredKind.Photos to StoredAmount(201, 200),
        )
    private val chats = FakeChats(chatWith(1, "Sam"))
    private val outputs = mutableListOf<StorageComponent.Output>()
    private val notices = mutableListOf<Notice>()

    private fun page(): StorageComponent {
        val lifecycle = LifecycleRegistry().apply { resume() }
        return DefaultStorageComponentFactory(StorageStoreFactory(DefaultStoreFactory(), storage, chats))(
                DefaultComponentContext(lifecycle),
            ) {
                outputs += it
            }
            .also { page -> page.notices.onEach { notices += it }.launchIn(TestScope(UnconfinedTestDispatcher())) }
    }

    private val StorageComponent.usage: Usage
        get() = assertNotNull(model.value.usage)

    private val StorageComponent.ticked: Set<StoredKind>
        get() = usage.kinds.filter { it.ticked }.mapTo(HashSet()) { it.kind }

    @BeforeTest
    fun setUp() {
        isAssertOnMainThreadEnabled = false
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
        isAssertOnMainThreadEnabled = true
    }

    @Test
    fun savedMessagesAreNotTickedAndTheButtonCountsOnlyWhatCanGo() {
        val page = page()

        assertEquals(
            listOf(StoredKind.Photos, StoredKind.Files, StoredKind.Saved),
            page.usage.kinds.map { it.kind },
            "the kinds in their order",
        )
        assertEquals(setOf(StoredKind.Photos), page.ticked, "of the files nothing can go")
        assertEquals(200, page.usage.clearable)
        assertEquals(387, page.usage.total)

        page.onKindClicked(StoredKind.Files)
        assertEquals(setOf(StoredKind.Photos), page.ticked)
        page.onKindClicked(StoredKind.Photos)
        assertEquals(0, page.usage.clearable)
        page.onClearClicked()
        assertNull(page.dialogSlot.value.child, "nothing is ticked")
    }

    @Test
    fun nothingGoesBeforeTheQuestionIsAnswered() {
        val page = page()
        page.onClearClicked()
        assertEquals(Dialog.Clear(200, setOf(StoredKind.Photos)), page.dialogSlot.value.child?.instance)
        page.onDialogDismissed()
        assertEquals(emptyList(), storage.cleared)

        page.onClearClicked()
        page.onClearConfirmed()

        assertEquals(listOf(setOf(StoredKind.Photos)), storage.cleared, "neither Saved messages nor what cannot go")
        assertNull(page.dialogSlot.value.child)
        assertEquals(listOf<Notice>(Notice.Cleared(200)), notices)
        assertEquals(187, page.usage.total)
        assertFalse(page.model.value.clearing)
    }

    @Test
    fun savedMessagesGoOnlyWithTheirTickAndItHoldsForOneClear() {
        val page = page()
        page.onKindClicked(StoredKind.Saved)
        page.onClearClicked()
        assertTrue(assertIs<Dialog.Clear>(page.dialogSlot.value.child?.instance).savedToo)
        page.onClearConfirmed()
        assertEquals(listOf(setOf(StoredKind.Photos, StoredKind.Saved)), storage.cleared)

        storage.usage = storage.usage.copy(kinds = mapOf(StoredKind.Saved to StoredAmount(5, 5)))
        assertEquals(emptySet(), page().ticked)
    }

    @Test
    fun whileItClearsNothingIsTickedOrClearedAgain() {
        val hold = CompletableDeferred<Unit>()
        storage.hold = hold
        val page = page()
        page.onClearClicked()
        page.onClearConfirmed()
        assertTrue(page.model.value.clearing)

        page.onKindClicked(StoredKind.Saved)
        page.onClearClicked()
        assertNull(page.dialogSlot.value.child)
        assertEquals(setOf(StoredKind.Photos), page.ticked)

        hold.complete(Unit)
        assertFalse(page.model.value.clearing)
        assertEquals(1, storage.cleared.size)
    }

    @Test
    fun aClearThatFailsSaysSo() {
        val page = page()
        page.onClearClicked()
        storage.broken = true
        page.onClearConfirmed()

        assertEquals(listOf<Notice>(Notice.NotCleared), notices)
        assertTrue(page.model.value.unreadable)
        assertNull(page.model.value.usage)
    }

    /** The first part is gone for good, so "nothing" would not be true. */
    @Test
    fun theNoticeSaysWhatWentAndWhetherAllOfItDid() {
        for ((refusedAfter, notice) in
            listOf(null to Notice.Cleared(200), 12L to Notice.Partly(12), 0L to Notice.NotCleared)) {
            notices.clear()
            storage.refusedAfter = refusedAfter
            storage.usage = storage.usage.copy(kinds = mapOf(StoredKind.Photos to StoredAmount(200, 200)))
            page().run {
                onClearClicked()
                onClearConfirmed()
                assertFalse(model.value.clearing)
            }
            assertEquals(listOf(notice), notices)
        }
    }

    /** A period was faster than the answer to the question. */
    @Test
    fun nothingLeftIsNoFailure() {
        val page = page()
        page.onClearClicked()
        storage.usage = storage.usage.copy(kinds = emptyMap())
        page.onClearConfirmed()

        assertEquals(listOf<Notice>(Notice.NothingLeft), notices)
    }

    /** The flow of a chat that the database refuses asks again and says nothing. */
    @Test
    fun aNameThatCannotBeReadKeepsNeitherTheSizesNorTheOtherNamesNorTheButtonWaiting() {
        val largest = listOf(ChatAmount(ChatId(2), 100, 1, 0, 0), ChatAmount(ChatId(1), 90, 61, 40, 0))
        storage.usage = storage.usage.copy(largest = largest)
        chats.refused += ChatId(2)
        val page = page()

        assertEquals(387, page.usage.total)
        assertEquals(listOf(ChatId(1)), page.usage.chats.map { it.chat })

        page.onClearClicked()
        page.onClearConfirmed()
        assertFalse(page.model.value.clearing)
        assertEquals(listOf<Notice>(Notice.Cleared(200)), notices)
    }

    @Test
    fun theLargestChatsHaveTheirNamesAndOneThatIsGoneIsLeftOut() {
        storage.usage =
            storage.usage.copy(
                largest = listOf(ChatAmount(ChatId(9), 100, 1, 0, 0), ChatAmount(ChatId(1), 90, 61, 40, 0)),
            )
        val page = page()

        val chat = page.usage.chats.single()
        assertEquals("Sam", assertIs<ChatTitle.Person>(chat.title).name.nickname)
        assertEquals(listOf(61, 40, 0), listOf(chat.photos, chat.voice, chat.files))

        page.onChatClicked(chat.chat)
        page.onBackClicked()
        assertEquals(listOf(StorageComponent.Output.OpenChat(ChatId(1)), StorageComponent.Output.Back), outputs)
    }
}
