package com.yet1other.bit.feature.tab.main.tab

import com.arkivanov.decompose.DefaultComponentContext
import com.arkivanov.decompose.router.panels.ChildPanelsMode
import com.arkivanov.decompose.router.slot.ChildSlot
import com.arkivanov.decompose.value.MutableValue
import com.arkivanov.essenty.backhandler.BackDispatcher
import com.arkivanov.essenty.backhandler.BackHandler
import com.arkivanov.essenty.lifecycle.LifecycleRegistry
import com.arkivanov.essenty.lifecycle.resume
import com.arkivanov.essenty.statekeeper.SerializableContainer
import com.arkivanov.essenty.statekeeper.StateKeeperDispatcher
import com.arkivanov.mvikotlin.core.utils.isAssertOnMainThreadEnabled
import com.arkivanov.mvikotlin.main.store.DefaultStoreFactory
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.domain.chat.model.DeliveryStatus
import com.yet1other.bit.domain.chat.model.MessageKey
import com.yet1other.bit.domain.outbox.OutboxContent
import com.yet1other.bit.domain.outbox.OutboxItem
import com.yet1other.bit.domain.outbox.OutboxRepository
import com.yet1other.bit.domain.outbox.SendAgainResult
import com.yet1other.bit.domain.peer.model.PeerId
import com.yet1other.bit.feature.groups.invitation.InvitationComponent
import com.yet1other.bit.feature.groups.leave.LeaveGroupComponent
import com.yet1other.bit.feature.tab.main.panel.chats.ChatsPanelComponent
import com.yet1other.bit.feature.tab.main.panel.people.PeoplePanelComponent
import com.yet1other.bit.feature.tab.main.panel.settings.SettingsPanelComponent
import com.yet1other.bit.feature.tab.main.search.FakeSearchComponent
import com.yet1other.bit.feature.tab.main.search.SearchComponent
import com.yet1other.bit.feature.tab.main.tab.store.TabStoreFactory
import com.yet1other.bit.feature.tab.outbox.PreviewOutboxComponent
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlin.time.Instant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain

@OptIn(ExperimentalCoroutinesApi::class)
class TabComponentTest {

    private val back = BackDispatcher()
    private val modes = mutableMapOf<String, ChildPanelsMode>()
    private val openedChats = mutableListOf<ChatId>()
    private val searchedChats = mutableListOf<ChatId>()
    private val recordedChats = mutableListOf<ChatId>()
    private var archivedOpened = 0

    /** What each Chats tab was made with. */
    private val startChats = mutableListOf<TabComponent.StartChat?>()
    private var keeper = StateKeeperDispatcher()
    private var peopleOutput: ((PeoplePanelComponent.Output) -> Unit)? = null
    private var settingsOutput: ((SettingsPanelComponent.Output) -> Unit)? = null
    private val tabOutputs = mutableListOf<TabComponent.Output>()
    private val chatsSearch = FakeSearchComponent(SearchComponent.Origin.Chats) {}
    private val peopleSearch = FakeSearchComponent(SearchComponent.Origin.People) {}

    private val outboxItems = MutableStateFlow(emptyList<OutboxItem>())
    private val outbox =
        object : OutboxRepository {
            override val items: Flow<List<OutboxItem>> = outboxItems

            override suspend fun sendAgain(chat: ChatId, key: MessageKey) = SendAgainResult.NotInOutbox
        }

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

    private fun tabs(startChat: TabComponent.StartChat? = null, saved: SerializableContainer? = null): TabComponent {
        keeper = StateKeeperDispatcher(saved)
        val lifecycle = LifecycleRegistry().apply { resume() }
        return DefaultTabComponentFactory(
            TabStoreFactory(DefaultStoreFactory(), outbox),
            TabFactories(
                chats = { _, chat ->
                    startChats += chat
                    FakeChats(openedChats, searchedChats, recordedChats, { archivedOpened++ }, chatsSearch) {
                        modes["chats"] = it
                    }
                },
                people = { _, onOutput ->
                    peopleOutput = onOutput
                    FakePeople(peopleSearch) { modes["people"] = it }
                },
                outbox = { PreviewOutboxComponent() },
                settings = { _, onOutput ->
                    settingsOutput = onOutput
                    FakeSettings { modes["settings"] = it }
                },
            ),
        )(DefaultComponentContext(lifecycle, keeper, backHandler = back), startChat) {
            tabOutputs += it
        }
    }

    @Test
    fun emergencyWipeFromSettingsGoesToTheRoot() {
        val tabs = tabs()
        tabs.openSettings()
        settingsOutput!!(SettingsPanelComponent.Output.EmergencyWipe)

        assertEquals(listOf<TabComponent.Output>(TabComponent.Output.EmergencyWipe), tabOutputs)
    }

    @Test
    fun startsOnChatsAndBackReturnsToTheTabShownBefore() {
        val tabs = tabs()
        assertIs<TabComponent.MainChild.ChatsChild>(tabs.childStack.value.active.instance)
        assertFalse(back.back(), "nothing to go back to on the first tab")

        tabs.openSettings()
        assertIs<TabComponent.MainChild.SettingsChild>(tabs.childStack.value.active.instance)
        tabs.openOutbox()
        assertIs<TabComponent.MainChild.OutboxChild>(tabs.childStack.value.active.instance)

        assertTrue(back.back())
        assertIs<TabComponent.MainChild.SettingsChild>(tabs.childStack.value.active.instance)
    }

    @Test
    fun aTabOpenedAgainKeepsItsComponent() {
        val tabs = tabs()
        val chats = (tabs.childStack.value.active.instance as TabComponent.MainChild.ChatsChild).component
        tabs.openPeople()
        tabs.openChats()

        assertEquals(chats, (tabs.childStack.value.active.instance as TabComponent.MainChild.ChatsChild).component)
        assertEquals(2, tabs.childStack.value.items.size)
    }

    @Test
    fun thePanelsModeReachesEveryTabWithDetailsAndLaterOnes() {
        val tabs = tabs()
        assertEquals(ChildPanelsMode.SINGLE, modes["chats"])

        tabs.setPanelsMode(ChildPanelsMode.DUAL)
        assertEquals(ChildPanelsMode.DUAL, modes["chats"])

        tabs.openSettings()
        assertEquals(ChildPanelsMode.DUAL, modes["settings"], "a tab created later starts in the current mode")
        tabs.openPeople()
        assertEquals(ChildPanelsMode.DUAL, modes["people"])

        tabs.setPanelsMode(ChildPanelsMode.SINGLE)
        assertEquals(ChildPanelsMode.SINGLE, modes["chats"], "a tab in the back stack follows too")
        assertEquals(ChildPanelsMode.SINGLE, modes["settings"])
        assertEquals(ChildPanelsMode.SINGLE, modes["people"])
    }

    @Test
    fun aVoiceMessageAfterACallIsRecordedInTheChatsTab() {
        val tabs = tabs()
        tabs.openPeople()
        tabs.openRecorder(ChatId(9))
        assertIs<TabComponent.MainChild.ChatsChild>(tabs.childStack.value.active.instance)
        assertEquals(listOf(ChatId(9)), recordedChats)
    }

    @Test
    fun openChatShowsTheChatsTabWithThatChat() {
        val tabs = tabs()
        tabs.openSettings()

        tabs.openChat(ChatId(9))

        assertIs<TabComponent.MainChild.ChatsChild>(tabs.childStack.value.active.instance)
        assertEquals(listOf(ChatId(9)), openedChats)
    }

    /** A link on a cold start (ADR-057). */
    @Test
    fun aStartChatGoesToTheFirstChatsTabThroughItsFactory() {
        val tabs = tabs(startChat = TabComponent.StartChat(ChatId(9)))

        assertIs<TabComponent.MainChild.ChatsChild>(tabs.childStack.value.active.instance)
        assertEquals(listOf<TabComponent.StartChat?>(TabComponent.StartChat(ChatId(9))), startChats)
        assertEquals(emptyList(), openedChats, "nothing is opened by a call")
        assertFalse(back.back(), "no tab under it")
    }

    @Test
    fun theChatsTabThatStartedOnAChatIsKeptWhenOpenedAgain() {
        val tabs = tabs(startChat = TabComponent.StartChat(ChatId(9)))
        val chats = (tabs.childStack.value.active.instance as TabComponent.MainChild.ChatsChild).component
        tabs.openPeople()
        tabs.openChat(ChatId(4))

        assertSame(chats, (tabs.childStack.value.active.instance as TabComponent.MainChild.ChatsChild).component)
        assertEquals(1, startChats.size)
        assertEquals(listOf(ChatId(4)), openedChats)
        assertEquals(2, tabs.childStack.value.items.size)
    }

    @Test
    fun aChatsTabMadeLaterStartsOnTheListAlsoAfterARestore() {
        val tabs = tabs(startChat = TabComponent.StartChat(ChatId(9)))
        tabs.openPeople()
        tabs.openChats()
        assertTrue(back.back(), "back takes the Chats tab away")

        val restored = tabs(startChat = TabComponent.StartChat(ChatId(9)), saved = keeper.save())
        assertIs<TabComponent.MainChild.PeopleChild>(restored.childStack.value.active.instance)
        restored.openChats()

        assertEquals(listOf(TabComponent.StartChat(ChatId(9)), null), startChats)
    }

    @Test
    fun messageOnAProfileInPeopleOpensThatChatInTheChatsTab() {
        val tabs = tabs()
        tabs.openPeople()

        peopleOutput!!(PeoplePanelComponent.Output.OpenChat(ChatId(4)))

        assertIs<TabComponent.MainChild.ChatsChild>(tabs.childStack.value.active.instance)
        assertEquals(listOf(ChatId(4)), openedChats)
        assertTrue(back.back(), "back returns to People")
        assertIs<TabComponent.MainChild.PeopleChild>(tabs.childStack.value.active.instance)
    }

    @Test
    fun searchOnAProfileInPeopleOrSettingsOpensItInTheChatsTab() {
        val tabs = tabs()
        tabs.openPeople()
        peopleOutput!!(PeoplePanelComponent.Output.OpenSearch(ChatId(4)))
        assertIs<TabComponent.MainChild.ChatsChild>(tabs.childStack.value.active.instance)

        tabs.openSettings()
        settingsOutput!!(SettingsPanelComponent.Output.OpenSearch(ChatId(6)))
        assertIs<TabComponent.MainChild.ChatsChild>(tabs.childStack.value.active.instance)
        assertEquals(listOf(ChatId(4), ChatId(6)), searchedChats)
        assertEquals(emptyList(), openedChats)
    }

    @Test
    fun theArchivedRowOfSettingsOpensTheArchiveInTheChatsTab() {
        val tabs = tabs()
        tabs.openSettings()

        settingsOutput!!(SettingsPanelComponent.Output.OpenArchived)

        assertIs<TabComponent.MainChild.ChatsChild>(tabs.childStack.value.active.instance)
        assertEquals(1, archivedOpened)
    }

    @Test
    fun theOutboxBadgeCountsFailedMessagesOnly() {
        val tabs = tabs()
        assertEquals(0, tabs.model.value.outboxFailed)

        outboxItems.value =
            listOf(item("a", DeliveryStatus.Failed), item("b", DeliveryStatus.Queued), item("c", DeliveryStatus.Failed))
        assertEquals(2, tabs.model.value.outboxFailed)

        outboxItems.value = listOf(item("a", DeliveryStatus.Queued))
        assertEquals(0, tabs.model.value.outboxFailed)
    }

    private fun item(key: String, status: DeliveryStatus) =
        OutboxItem(
            MessageKey(key),
            ChatId(1),
            PeerId(1),
            nearby = false,
            OutboxContent.Text("hi"),
            status,
            sentAt = Instant.DISTANT_PAST,
            expiresAt = Instant.DISTANT_PAST,
        )

    @Test
    fun theBarSearchIsTheShownTabsOwnAndNoneOnOutboxOrSettings() {
        val tabs = tabs()
        assertSame(chatsSearch, tabs.barSearch.value.search)

        tabs.openPeople()
        assertSame(peopleSearch, tabs.barSearch.value.search)

        tabs.openOutbox()
        assertNull(tabs.barSearch.value.search)
        tabs.openSettings()
        assertNull(tabs.barSearch.value.search)
    }

    @Test
    fun goingToAnotherTabClosesTheOpenSearch() {
        val tabs = tabs()
        chatsSearch.onOpen()

        tabs.openPeople()

        assertFalse(chatsSearch.active)
        assertIs<TabComponent.MainChild.PeopleChild>(tabs.childStack.value.active.instance)
    }

    @Test
    fun theSameTabAgainKeepsItsSearchOpen() {
        val tabs = tabs()
        chatsSearch.onOpen()

        tabs.openChats()

        assertTrue(chatsSearch.active)
    }

    @Test
    fun openChatFromPeopleClosesPeopleSearch() {
        val tabs = tabs()
        tabs.openPeople()
        peopleSearch.onOpen()

        tabs.openChat(ChatId(2))

        assertFalse(peopleSearch.active)
        assertEquals(listOf(ChatId(2)), openedChats)
    }

    private class FakeChats(
        private val opened: MutableList<ChatId>,
        private val searched: MutableList<ChatId>,
        private val recorded: MutableList<ChatId>,
        private val onArchived: () -> Unit,
        override val search: SearchComponent,
        private val onMode: (ChildPanelsMode) -> Unit,
    ) : ChatsPanelComponent {
        override val panels
            get() = error("unused")

        override val backHandler: BackHandler = BackDispatcher()

        override fun setMode(mode: ChildPanelsMode) = onMode(mode)

        override fun onBackClicked() = Unit

        override fun openChat(id: ChatId, invited: Boolean) {
            opened += id
        }

        override fun openRecorder(id: ChatId) {
            recorded += id
        }

        override fun openSearch(id: ChatId) {
            searched += id
        }

        override fun openProfile(chat: ChatId) = Unit

        override fun openArchived() = onArchived()

        override val dialogSlot = MutableValue(ChildSlot<Any, LeaveGroupComponent>())
        override val invitationSlot = MutableValue(ChildSlot<Any, InvitationComponent>())
    }

    private class FakePeople(
        override val search: SearchComponent,
        private val onMode: (ChildPanelsMode) -> Unit,
    ) : PeoplePanelComponent {
        override val panels
            get() = error("unused")

        override val backHandler: BackHandler = BackDispatcher()

        override fun setMode(mode: ChildPanelsMode) = onMode(mode)

        override fun onBackClicked() = Unit
    }

    private class FakeSettings(private val onMode: (ChildPanelsMode) -> Unit) : SettingsPanelComponent {
        override val panels
            get() = error("unused")

        override val backHandler: BackHandler = BackDispatcher()

        override fun setMode(mode: ChildPanelsMode) = onMode(mode)

        override fun onBackClicked() = Unit
    }
}
