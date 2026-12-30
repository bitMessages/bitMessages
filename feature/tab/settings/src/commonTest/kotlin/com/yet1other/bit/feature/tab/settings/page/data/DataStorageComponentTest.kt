package com.yet1other.bit.feature.tab.settings.page.data

import com.arkivanov.decompose.DefaultComponentContext
import com.arkivanov.essenty.lifecycle.LifecycleRegistry
import com.arkivanov.essenty.lifecycle.resume
import com.arkivanov.mvikotlin.core.utils.isAssertOnMainThreadEnabled
import com.arkivanov.mvikotlin.main.store.DefaultStoreFactory
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.domain.file.FileLimits
import com.yet1other.bit.domain.settings.SettingsRepository
import com.yet1other.bit.domain.settings.model.AboutInfo
import com.yet1other.bit.domain.settings.model.LiveHistory
import com.yet1other.bit.domain.settings.model.ThemeMode
import com.yet1other.bit.domain.storage.NotStoredException
import com.yet1other.bit.domain.storage.model.FileDownloads
import com.yet1other.bit.domain.storage.model.MediaKeeping
import com.yet1other.bit.domain.storage.model.StoredAmount
import com.yet1other.bit.domain.storage.model.StoredKind
import com.yet1other.bit.feature.tab.settings.FakeChats
import com.yet1other.bit.feature.tab.settings.FakeStorage
import com.yet1other.bit.feature.tab.settings.page.data.DataStorageComponent.Dialog
import com.yet1other.bit.feature.tab.settings.page.data.storage.DefaultStorageComponentFactory
import com.yet1other.bit.feature.tab.settings.page.data.storage.store.StorageStoreFactory
import com.yet1other.bit.feature.tab.settings.page.data.store.DataStorageStoreFactory
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain

@OptIn(ExperimentalCoroutinesApi::class)
class DataStorageComponentTest {

    /** No room left on the phone: every write throws. */
    private var full = false
    private val storage = FakeStorage(StoredKind.Photos to StoredAmount(500, 400))

    private val settings =
        object : SettingsRepository {
            override val theme = MutableStateFlow(ThemeMode.System)

            override suspend fun setTheme(mode: ThemeMode) = Unit

            override val readReceipts = MutableStateFlow(true)

            override suspend fun setReadReceipts(on: Boolean) = Unit

            override val typingIndicator = MutableStateFlow(true)

            override suspend fun setTypingIndicator(on: Boolean) = Unit

            override val liveHistory = MutableStateFlow(LiveHistory.ClearOnLeave)
            val written = mutableListOf<LiveHistory>()

            override suspend fun setLiveHistory(history: LiveHistory) {
                if (full) throw NotStoredException(IllegalStateException())
                written += history
                liveHistory.value = history
            }

            override val meshOn = MutableStateFlow(true)

            override suspend fun setMeshOn(on: Boolean) {
                meshOn.value = on
            }

            override val backgroundMesh = MutableStateFlow(true)

            override suspend fun setBackgroundMesh(on: Boolean) {
                backgroundMesh.value = on
            }

            override val about = AboutInfo("1.0", 1)
        }

    private val outputs = mutableListOf<DataStorageComponent.Output>()

    private fun page(): DataStorageComponent {
        val lifecycle = LifecycleRegistry().apply { resume() }
        val stores = DefaultStoreFactory()
        val storagePage = DefaultStorageComponentFactory(StorageStoreFactory(stores, storage, FakeChats()))
        return DefaultDataStorageComponentFactory(DataStorageStoreFactory(stores, settings, storage), storagePage)(
            DefaultComponentContext(lifecycle),
        ) {
            outputs += it
        }
    }

    private fun DataStorageComponent.liveDialog() =
        assertIs<DataStorageComponent.Dialog.LiveHistoryChoice>(dialogSlot.value.child?.instance).component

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
    fun thePageShowsWhatIsStored() {
        settings.liveHistory.value = LiveHistory.OneDay
        storage.keeping.value = MediaKeeping.Week
        storage.fileDownloads.value = FileDownloads.Known
        storage.passedOn.value = 312
        val page = page()

        val expected =
            DataStorageComponent.Model(
                storage.usage,
                low = false,
                FileDownloads.Known,
                MediaKeeping.Week,
                LiveHistory.OneDay,
                passedOn = 312,
            )
        assertEquals(expected, page.model.value)
        storage.passedOn.value = 313
        assertEquals(313, page.model.value.passedOn)
    }

    @Test
    fun lowSaysSoFrom200MegabytesDownAndNotWhenThePhoneDoesNotKnow() {
        for ((free, low) in
            listOf(FileLimits.MIN_FREE_BYTES - 1 to true, FileLimits.MIN_FREE_BYTES to false, null to false)) {
            storage.usage = storage.usage.copy(free = free)
            assertEquals(low, page().model.value.low, "$free")
        }
    }

    @Test
    fun aPhoneThatCannotCountStillShowsTheChoices() {
        storage.broken = true

        assertNull(page().model.value.usage)
    }

    @Test
    fun theDialogsWriteDownloadsAndKeepingAndAShorterPeriodCountsAgain() {
        val page = page()
        page.onFileDownloadsClicked()
        assertIs<Dialog.FileDownloadsChoice>(page.dialogSlot.value.child?.instance).component.run {
            assertEquals(FileDownloads.AfterTap, model.value.selected)
            onOptionSelected(FileDownloads.Verified)
            onConfirmClicked()
        }
        assertEquals(FileDownloads.Verified, page.model.value.fileDownloads)

        page.onKeepingClicked()
        val reads = storage.reads
        assertIs<Dialog.KeepingChoice>(page.dialogSlot.value.child?.instance).component.run {
            onOptionSelected(MediaKeeping.ThreeDays)
            storage.usage = storage.usage.copy(kinds = emptyMap())
            onConfirmClicked()
        }
        assertEquals(MediaKeeping.ThreeDays, page.model.value.keeping)
        assertEquals(reads + 1, storage.reads)
        assertEquals(emptyMap(), page.model.value.usage?.kinds)
    }

    @Test
    fun storageOpensOverThePageAndWhatWasClearedThereShowsAfterIt() {
        val page = page()
        page.onStorageClicked()
        val over = assertNotNull(page.pageSlot.value.child?.instance)
        over.onClearClicked()
        over.onClearConfirmed()
        assertEquals(500, page.model.value.usage?.kinds?.get(StoredKind.Photos)?.bytes)

        over.onBackClicked()

        assertNull(page.pageSlot.value.child)
        assertEquals(100, page.model.value.usage?.kinds?.get(StoredKind.Photos)?.bytes)
        assertEquals(emptyList(), outputs)
    }

    /** Its store is gone, and the clear goes on: the page asks at once and hears the sizes from after it. */
    @Test
    fun whoLeavesStorageDuringAClearSeesTheSizesFromAfterIt() {
        val hold = CompletableDeferred<Unit>()
        storage.hold = hold
        val page = page()
        page.onStorageClicked()
        val over = assertNotNull(page.pageSlot.value.child?.instance)
        over.onClearClicked()
        over.onClearConfirmed()
        over.onBackClicked()
        assertEquals(500, page.model.value.usage?.kinds?.get(StoredKind.Photos)?.bytes, "the old ones until then")

        hold.complete(Unit)

        assertEquals(100, page.model.value.usage?.kinds?.get(StoredKind.Photos)?.bytes)
    }

    @Test
    fun aLargeChatOpensThroughTheParent() {
        val page = page()
        page.onStorageClicked()
        page.pageSlot.value.child?.instance?.onChatClicked(ChatId(7))

        assertEquals(listOf<DataStorageComponent.Output>(DataStorageComponent.Output.OpenChat(ChatId(7))), outputs)
    }

    @Test
    fun theDialogStartsOnTheStoredChoiceAndOkWritesTheNewOne() {
        val page = page()

        page.onLiveHistoryClicked()
        val dialog = page.liveDialog()
        assertEquals(LiveHistory.entries, dialog.model.value.options)
        assertEquals(LiveHistory.ClearOnLeave, dialog.model.value.selected)

        dialog.onOptionSelected(LiveHistory.OneDay)
        assertEquals(emptyList(), settings.written, "nothing is written before OK")
        dialog.onConfirmClicked()

        assertEquals(listOf(LiveHistory.OneDay), settings.written)
        assertEquals(LiveHistory.OneDay, page.model.value.liveHistory)
        assertNull(page.dialogSlot.value.child)
    }

    @Test
    fun cancelAndDismissWriteNothing() {
        val page = page()

        page.onLiveHistoryClicked()
        page.liveDialog().apply {
            onOptionSelected(LiveHistory.OneDay)
            onCancelClicked()
        }
        assertNull(page.dialogSlot.value.child)

        page.onLiveHistoryClicked()
        page.onDialogDismissed()

        assertNull(page.dialogSlot.value.child)
        assertEquals(emptyList(), settings.written)
        assertEquals(LiveHistory.ClearOnLeave, page.model.value.liveHistory)
    }

    @Test
    fun backLeavesThePage() {
        page().onBackClicked()

        assertEquals(listOf<DataStorageComponent.Output>(DataStorageComponent.Output.Back), outputs)
    }

    @Test
    fun aHistoryChoiceThePhoneCannotStoreSaysNotSavedAndThePageShowsTheStoredOne() {
        full = true
        val page = page()
        var told = 0
        page.notSaved.onEach { told++ }.launchIn(TestScope(UnconfinedTestDispatcher()))

        page.onLiveHistoryClicked()
        page.liveDialog().apply {
            onOptionSelected(LiveHistory.OneDay)
            onConfirmClicked()
        }

        assertEquals(1, told)
        assertNull(page.dialogSlot.value.child)
        assertEquals(LiveHistory.ClearOnLeave, page.model.value.liveHistory)
    }
}
