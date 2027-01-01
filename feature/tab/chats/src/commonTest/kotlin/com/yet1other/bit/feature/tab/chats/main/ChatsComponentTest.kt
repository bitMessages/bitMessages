package com.yet1other.bit.feature.tab.chats.main

import app.cash.turbine.test
import com.arkivanov.decompose.DefaultComponentContext
import com.arkivanov.decompose.value.Value
import com.arkivanov.essenty.backhandler.BackDispatcher
import com.arkivanov.essenty.lifecycle.LifecycleRegistry
import com.arkivanov.essenty.lifecycle.destroy
import com.arkivanov.essenty.lifecycle.pause
import com.arkivanov.essenty.lifecycle.resume
import com.arkivanov.essenty.lifecycle.stop
import com.arkivanov.mvikotlin.core.utils.isAssertOnMainThreadEnabled
import com.arkivanov.mvikotlin.main.store.DefaultStoreFactory
import com.yet1other.bit.domain.call.CallOutcome
import com.yet1other.bit.domain.call.OngoingCalls
import com.yet1other.bit.domain.call.PastCall
import com.yet1other.bit.domain.chat.ChatRepository
import com.yet1other.bit.domain.chat.model.ChatHeader
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.domain.chat.model.ChatSummary
import com.yet1other.bit.domain.chat.model.DeleteMessagesResult
import com.yet1other.bit.domain.chat.model.MessageDetails
import com.yet1other.bit.domain.chat.model.MessageKey
import com.yet1other.bit.domain.chat.model.SendResult
import com.yet1other.bit.domain.chat.model.SetReactionsResult
import com.yet1other.bit.domain.device.BluetoothAccess
import com.yet1other.bit.domain.device.BluetoothPermission
import com.yet1other.bit.domain.group.model.GroupMembership
import com.yet1other.bit.domain.group.model.GroupSummary
import com.yet1other.bit.domain.live.LiveArea
import com.yet1other.bit.domain.live.LiveAreaRepository
import com.yet1other.bit.domain.peer.model.Avatar
import com.yet1other.bit.domain.saved.SavedItem
import com.yet1other.bit.domain.saved.SavedMessagesRepository
import com.yet1other.bit.domain.saved.SavedSummary
import com.yet1other.bit.domain.wipe.WipeService
import com.yet1other.bit.domain.wipe.WipeState
import com.yet1other.bit.domain.wipe.WipeStep
import com.yet1other.bit.feature.tab.chats.TestCalls
import com.yet1other.bit.feature.tab.chats.TestDrafts
import com.yet1other.bit.feature.tab.chats.TestGroupCalls
import com.yet1other.bit.feature.tab.chats.TestLiveCalls
import com.yet1other.bit.feature.tab.chats.main.ChatsComponent.Bluetooth
import com.yet1other.bit.feature.tab.chats.main.ChatsComponent.ChatAction
import com.yet1other.bit.feature.tab.chats.main.ChatsComponent.Output
import com.yet1other.bit.feature.tab.chats.main.ChatsComponent.WipeCountdown
import com.yet1other.bit.feature.tab.chats.main.store.ChatsStoreFactory
import com.yet1other.bit.feature.tab.chats.page.archive.ArchiveComponent
import com.yet1other.bit.feature.tab.chats.page.archive.DefaultArchiveComponentFactory
import com.yet1other.bit.feature.tab.chats.page.archive.store.ArchiveStoreFactory
import com.yet1other.bit.feature.tab.chats.sheet.network.NetworkSheetComponent
import com.yet1other.bit.feature.tab.chats.sheet.network.PreviewNetworkSheetComponent
import com.yet1other.bit.feature.tab.chats.sheet.newchat.NewChatComponent
import com.yet1other.bit.feature.tab.chats.sheet.newchat.PreviewNewChatComponent
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.Instant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain

@OptIn(ExperimentalCoroutinesApi::class)
class ChatsComponentTest {

    private val at = Instant.parse("2026-11-27T18:00:00Z")
    private val chats =
        MutableStateFlow(
            listOf(
                ChatSummary(ChatId(1), "AAAA", nearby = true, lastMessage = null, lastActivity = at),
                ChatSummary(ChatId(2), "BBBB", nearby = true, lastMessage = null, lastActivity = at),
            ),
        )
    private val pinned = mutableListOf<Pair<Set<ChatId>, Boolean>>()
    private val archived = mutableListOf<Pair<Set<ChatId>, Boolean>>()
    private val muted = mutableListOf<Pair<Set<ChatId>, Boolean>>()

    private val repository =
        object : ChatRepository {
            override fun chats(): Flow<List<ChatSummary>> = chats

            override fun chat(id: ChatId): Flow<ChatHeader?> = emptyFlow()

            override suspend fun sendText(chat: ChatId, text: String, replyTo: MessageKey?) = SendResult.Committed

            override suspend fun setReactions(chat: ChatId, key: MessageKey, emoji: List<String>) =
                SetReactionsResult.Committed

            override suspend fun deleteMessages(chat: ChatId, keys: List<MessageKey>, forEveryone: Boolean) =
                DeleteMessagesResult.Committed(0)

            override suspend fun setTyping(chat: ChatId, typing: Boolean) = Unit

            override suspend fun setPinned(chats: Set<ChatId>, on: Boolean) {
                pinned += chats to on
            }

            override suspend fun setArchived(chats: Set<ChatId>, on: Boolean) {
                archived += chats to on
                this@ChatsComponentTest.chats.value =
                    this@ChatsComponentTest.chats.value.map {
                        if (it.id in chats) it.copy(archived = on, pinned = false) else it
                    }
            }

            override suspend fun setMuted(chats: Set<ChatId>, on: Boolean) {
                muted += chats to on
                this@ChatsComponentTest.chats.value =
                    this@ChatsComponentTest.chats.value.map { if (it.id in chats) it.copy(muted = on) else it }
            }

            override suspend fun messageDetails(chat: ChatId, key: MessageKey): MessageDetails? = null
        }

    private val bluetooth =
        object : BluetoothAccess {
            override val permission = MutableStateFlow(BluetoothPermission.Granted)

            override suspend fun request() = BluetoothPermission.Granted

            override fun openSettings() = Unit

            override fun openLocationSettings() = Unit
        }

    private val live =
        object : LiveAreaRepository {
            override val area: Flow<LiveArea> = MutableStateFlow(LiveArea(inArea = 0, bluetoothOn = true))

            override suspend fun chat() = ChatId(77)
        }

    private val eraseSaved = MutableStateFlow(true)
    private val saved =
        object : SavedMessagesRepository {
            override suspend fun chat() = ChatId(99)

            override val summary: Flow<SavedSummary> = emptyFlow()

            override suspend fun save(items: List<SavedItem>) = true

            override val eraseOnWipe: Flow<Boolean> = eraseSaved

            override suspend fun setEraseOnWipe(erase: Boolean) = Unit
        }

    private val networkSheet = NetworkSheetComponent.Factory { _, _, _ -> PreviewNetworkSheetComponent() }
    /** As `DefaultWipeService`, whose own tests cover the time: here a test moves the seconds itself. */
    private val wipe =
        object : WipeService {
            override val state = MutableStateFlow<WipeState>(WipeState.Idle)

            override fun holdStarted() = error("the hold is C11's")

            override fun holdReleased() = error("the hold is C11's")

            override fun countdownStarted() {
                if (state.value == WipeState.Idle) state.value = WipeState.CountingDown(WipeService.COUNTDOWN_SECONDS)
            }

            override fun countdownCancelled() {
                if (state.value is WipeState.CountingDown) state.value = WipeState.Idle
            }
        }
    private val lifecycle = LifecycleRegistry()
    private val back = BackDispatcher()
    private val outputs = mutableListOf<Output>()
    private lateinit var component: ChatsComponent

    @BeforeTest
    fun setUp() {
        isAssertOnMainThreadEnabled = false
        Dispatchers.setMain(UnconfinedTestDispatcher())
        lifecycle.resume()
        component = component()
    }

    private val drafts = TestDrafts()
    private var newChatBluetooth: Value<Bluetooth>? = null
    private var newChatOutput: ((NewChatComponent.Output) -> Unit)? = null

    private fun component(): ChatsComponent =
        ChatsComponentFactory(
            ChatsStoreFactory(
                DefaultStoreFactory(),
                repository,
                bluetooth,
                live,
                saved,
                drafts,
                OngoingCalls(TestCalls(), TestGroupCalls(), TestLiveCalls()),
            ),
            networkSheet,
            { _, bluetooth, onOutput ->
                newChatBluetooth = bluetooth
                newChatOutput = onOutput
                PreviewNewChatComponent()
            },
            DefaultArchiveComponentFactory(ArchiveStoreFactory(DefaultStoreFactory(), repository, drafts)),
            wipe,
            saved,
        )(DefaultComponentContext(lifecycle, backHandler = back)) {
            outputs += it
        }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
        isAssertOnMainThreadEnabled = true
    }

    private fun selected() = component.model.value.selection?.ids

    @Test
    fun theCreateButtonOpensTheSheetAndItsOutputsCloseIt() {
        fun sheet() = component.sheetSlot.value.child?.instance
        component.onCreateClicked()
        assertTrue(sheet() is ChatsComponent.Sheet.NewChat)
        assertEquals(Bluetooth.On, newChatBluetooth!!.value)

        newChatOutput!!(NewChatComponent.Output.Close)
        assertNull(sheet())

        component.onCreateClicked()
        newChatOutput!!(NewChatComponent.Output.OpenChat(ChatId(2)))
        assertNull(sheet())
        assertEquals(listOf<Output>(Output.OpenChat(ChatId(2))), outputs)

        component.onCreateClicked()
        assertTrue(back.back())
        assertNull(sheet())
    }

    /** Their sheets are closed by then. */
    @Test
    fun theListSaysThatAGroupOrAnAnswerWasNotStored() = runTest {
        component.notSaved.test {
            component.onCreateClicked()
            newChatOutput!!(NewChatComponent.Output.NotSaved)
            assertNull(component.sheetSlot.value.child)
            awaitItem()
            component.onInvitationNotSaved()
            awaitItem()
        }
    }

    /** Also from the Archived page: a removed member who archived the chat can be invited again. */
    @Test
    fun aTapOnAnInvitationSaysThatItIsOne() {
        val group = GroupSummary("Camp B", 1, 0, 0, GroupMembership.Invited, avatar = Avatar.Letter(3))
        chats.value += ChatSummary(ChatId(3), "", nearby = false, lastMessage = null, lastActivity = at, group = group)
        component.onChatClicked(ChatId(3))
        chats.value = chats.value.map { if (it.id == ChatId(3)) it.copy(archived = true) else it }
        component.onArchivedClicked()
        assertIs<ChatsComponent.Page.Archive>(component.pageSlot.value.child?.instance)
            .component
            .onChatClicked(ChatId(3))
        assertEquals(List<Output>(2) { Output.OpenChat(ChatId(3), invited = true) }, outputs)
    }

    @Test
    fun theQuestionBeforeLeavingIsTheParents() {
        chats.value +=
            ChatSummary(
                ChatId(3),
                "",
                nearby = false,
                lastMessage = null,
                lastActivity = at,
                group = GroupSummary("Camp B", 1, 0, 0, GroupMembership.Member, avatar = Avatar.Letter(3)),
            )
        component.onChatAction(ChatId(3), ChatAction.Leave)
        component.onChatLongClicked(ChatId(3))
        component.onSelectionAction(ChatAction.Leave)

        assertEquals(listOf<Output>(Output.LeaveGroup(ChatId(3)), Output.LeaveGroup(ChatId(3))), outputs)
        assertNull(selected(), "the selection is over")
    }

    @Test
    fun aCallAfterTheLastMessageTakesItsPlace() {
        val call = PastCall(at, outgoing = false, CallOutcome.NoAnswer, Duration.ZERO)
        chats.value =
            listOf(
                ChatSummary(ChatId(1), "AAAA", nearby = true, lastMessage = null, lastActivity = at, lastCall = call),
            )
        assertEquals(ChatsComponent.Preview.Call(call), component.model.value.rows.single().preview)
    }

    @Test
    fun onlyOneGroupIsLeftAtATime() {
        component.onChatLongClicked(ChatId(1))
        component.onChatClicked(ChatId(2))
        component.onSelectionAction(ChatAction.Leave)
        assertEquals(emptyList(), outputs)
        assertEquals(setOf(ChatId(1), ChatId(2)), selected())
    }

    @Test
    fun aTapOpensTheChatOutsideSelectionAndSelectsInsideIt() {
        component.onChatClicked(ChatId(1))
        assertEquals(listOf<Output>(Output.OpenChat(ChatId(1))), outputs)

        component.onChatLongClicked(ChatId(1))
        component.onChatClicked(ChatId(2))
        component.onChatLongClicked(ChatId(2)) // a long press while selecting does not unselect

        assertEquals(setOf(ChatId(1), ChatId(2)), selected())
        assertEquals(1, outputs.size, "no chat opened while selecting")
    }

    @Test
    fun backEndsSelectionBeforeItLeavesTheTab() {
        assertFalse(back.isEnabled)

        component.onChatLongClicked(ChatId(1))
        assertTrue(back.isEnabled)
        assertTrue(back.back())

        assertNull(selected())
        assertFalse(back.isEnabled)
    }

    @Test
    fun theSelectionBarActsOnTheSelectedChatsAndASwipeOnOne() {
        component.onChatLongClicked(ChatId(1))
        component.onChatClicked(ChatId(2))
        component.onSelectionAction(ChatAction.Pin)
        assertNull(selected())

        component.onChatAction(ChatId(2), ChatAction.Archive)

        assertEquals(listOf(setOf(ChatId(1), ChatId(2)) to true), pinned)
        assertEquals(listOf(setOf(ChatId(2)) to true), archived)
        assertEquals(1, component.model.value.archived)
    }

    @Test
    fun cancellingTheSelectionChangesNoChat() {
        component.onChatLongClicked(ChatId(1))
        component.onSelectionCancelled()

        assertNull(selected())
        assertEquals(emptyList(), pinned)
    }

    private fun archivePage(): ArchiveComponent =
        assertIs<ChatsComponent.Page.Archive>(component.pageSlot.value.child?.instance).component

    @Test
    fun theArchivedRowOpensThePageWithTheArchivedChatsAndBackClosesIt() {
        component.onChatAction(ChatId(2), ChatAction.Archive)
        assertNull(component.pageSlot.value.child)

        component.onArchivedClicked()
        val page = archivePage()
        assertEquals(listOf("BBBB"), page.model.value.rows.map { it.name })
        assertEquals(setOf(ArchiveComponent.Action.Unarchive, ArchiveComponent.Action.Mute), page.model.value.actions)

        assertTrue(back.back())
        assertNull(component.pageSlot.value.child)

        component.onArchivedClicked()
        archivePage().onBackClicked()
        assertNull(component.pageSlot.value.child)
    }

    @Test
    fun aChatOpensFromTheArchivedPageWhichStaysUnderIt() {
        component.onChatAction(ChatId(2), ChatAction.Archive)
        component.onArchivedClicked()

        archivePage().onChatClicked(ChatId(2))

        assertEquals(listOf<Output>(Output.OpenChat(ChatId(2))), outputs)
        archivePage()
    }

    @Test
    fun onTheArchivedPageMuteTurnsOnAndOffAndUnarchiveTakesTheChatBack() {
        component.onChatAction(ChatId(2), ChatAction.Archive)
        component.onArchivedClicked()
        val page = archivePage()

        page.onChatAction(ChatId(2), ArchiveComponent.Action.Mute)
        assertTrue(page.model.value.rows.single().muted)
        assertFalse(page.model.value.empty)
        page.onChatAction(ChatId(2), ArchiveComponent.Action.Mute)
        page.onChatAction(ChatId(2), ArchiveComponent.Action.Unarchive)

        assertEquals(listOf(setOf(ChatId(2)) to true, setOf(ChatId(2)) to false), muted)
        assertEquals(listOf(setOf(ChatId(2)) to true, setOf(ChatId(2)) to false), archived)
        assertEquals(emptyList(), page.model.value.rows)
        assertTrue(page.model.value.empty)
        assertNull(component.model.value.archived)
    }

    @Test
    fun theLiveAreaRowOpensItsChat() {
        component.onLiveAreaClicked()

        assertEquals(listOf<Output>(Output.OpenChat(ChatId(77))), outputs)
    }

    private fun countdown() = component.wipeCountdown.value

    private fun counting() = wipe.state.value is WipeState.CountingDown

    @Test
    fun aLongPressOnTheTitleCountsDownAndZeroHidesTheSnackbar() {
        assertEquals(WipeCountdown.Hidden, countdown())

        component.onTitleLongPressed()
        assertEquals(WipeCountdown.Running(secondsLeft = 5, seconds = 5, keepsSaved = false), countdown())
        wipe.state.value = WipeState.CountingDown(1)
        assertEquals(WipeCountdown.Running(secondsLeft = 1, seconds = 5, keepsSaved = false), countdown())

        // From here C11 shows the steps (the root opens it), and back is not the list's any more.
        wipe.state.value = WipeState.Erasing(WipeStep.Marker)
        assertEquals(WipeCountdown.Hidden, countdown())
        assertFalse(back.isEnabled)
    }

    @Test
    fun theCountdownSaysThatSavedMessagesStayWhenSettingsKeepThem() {
        eraseSaved.value = false
        component.onTitleLongPressed()

        assertEquals(WipeCountdown.Running(secondsLeft = 5, seconds = 5, keepsSaved = true), countdown())
    }

    @Test
    fun cancelOrASwipeStopsTheCountdownAndSaysSoUntilItIsRead() {
        component.onTitleLongPressed()
        component.onWipeCancelled()

        assertFalse(counting())
        assertEquals(WipeCountdown.Stopped(leftScreen = false), countdown())
        component.onWipeNoticeDismissed()
        assertEquals(WipeCountdown.Hidden, countdown())
    }

    @Test
    fun backStopsTheCountdownBeforeItClosesAnything() {
        component.onTitleLongPressed()
        component.onChatLongClicked(ChatId(1)) // a selection made during the countdown has a back of its own

        assertTrue(back.back())
        assertFalse(counting())
        assertEquals(setOf(ChatId(1)), selected())

        assertTrue(back.back())
        assertNull(selected())
        assertFalse(back.isEnabled)
    }

    /** ADR-039: the stop is in the onStop call itself, so a return in the same moment finds nothing to go on with. */
    @Test
    fun leavingTheScreenStopsTheCountdownInTheSameCallAndComingBackDoesNotGoOn() {
        component.onTitleLongPressed()

        lifecycle.stop()
        assertFalse(counting())
        lifecycle.resume()

        assertFalse(counting())
        assertEquals(WipeCountdown.Stopped(leftScreen = true), countdown())
    }

    /** The collectors of a phone in the background may not run at all: with Main stuck, onStop still stops it. */
    @Test
    fun leavingTheScreenDoesNotWaitForTheMainDispatcher() {
        Dispatchers.setMain(StandardTestDispatcher()) // nothing dispatched to it runs in this test
        component = component()
        component.onTitleLongPressed()
        assertTrue(counting())

        lifecycle.stop()
        assertFalse(counting())
    }

    @Test
    fun leavingTheScreenWithNoCountdownSaysNothing() {
        lifecycle.stop()
        lifecycle.resume()

        assertEquals(WipeCountdown.Hidden, countdown())
    }

    /** Control Center or a system dialog on iOS: the app stays on screen, and the countdown may be under it. */
    @Test
    fun aPauseWithoutAStopStopsTheCountdownInTheSameCall() {
        component.onTitleLongPressed()

        lifecycle.pause()
        assertFalse(counting())
        lifecycle.resume()

        assertFalse(counting())
        assertEquals(WipeCountdown.Stopped(leftScreen = true), countdown())
    }

    /** The notification shade on Android: no pause, only the focus of the window goes. */
    @Test
    fun lostFocusStopsTheCountdownInTheSameCall() {
        component.onTitleLongPressed()

        component.onWindowFocusLost()

        assertFalse(counting())
        assertEquals(WipeCountdown.Stopped(leftScreen = true), countdown())
    }

    @Test
    fun lostFocusOrAPauseWithNoCountdownSaysNothing() {
        component.onWindowFocusLost()
        lifecycle.pause()
        lifecycle.resume()

        assertEquals(WipeCountdown.Hidden, countdown())
    }

    @Test
    fun aDestroyedListStopsItsCountdown() {
        component.onTitleLongPressed()
        lifecycle.destroy()

        assertFalse(counting())
    }

    @Test
    fun aPressThatArrivesAfterTheListLeftStartsNothing() {
        lifecycle.pause()
        component.onTitleLongPressed()
        assertFalse(counting())

        lifecycle.stop()
        component.onTitleLongPressed()
        assertFalse(counting())
    }

    @Test
    fun thereIsNoCountdownWhileRowsAreSelected() {
        component.onChatLongClicked(ChatId(1))
        component.onTitleLongPressed()

        assertFalse(counting())
    }

    @Test
    fun aSheetOrAPageOverTheListStopsTheCountdownItWouldCover() {
        component.onTitleLongPressed()
        component.onNetworkClicked()
        assertFalse(counting())
        component.onSheetDismissed()

        component.onTitleLongPressed()
        assertTrue(counting())
        component.onArchivedClicked()
        assertFalse(counting())
    }

    @Test
    fun aNewLongPressReplacesNothingErased() {
        component.onTitleLongPressed()
        component.onWipeCancelled()
        component.onTitleLongPressed()

        assertEquals(WipeCountdown.Running(secondsLeft = 5, seconds = 5, keepsSaved = false), countdown())
        component.onWipeNoticeDismissed() // the old notice's timer, late
        assertTrue(counting())
        assertEquals(WipeCountdown.Running(secondsLeft = 5, seconds = 5, keepsSaved = false), countdown())
    }
}
