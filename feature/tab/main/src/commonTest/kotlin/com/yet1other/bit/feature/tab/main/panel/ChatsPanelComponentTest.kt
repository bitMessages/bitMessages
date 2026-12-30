package com.yet1other.bit.feature.tab.main.panel

import com.arkivanov.decompose.DefaultComponentContext
import com.arkivanov.decompose.router.panels.ChildPanelsMode
import com.arkivanov.decompose.router.panels.Panels
import com.arkivanov.essenty.backhandler.BackCallback
import com.arkivanov.essenty.backhandler.BackDispatcher
import com.arkivanov.essenty.lifecycle.LifecycleRegistry
import com.arkivanov.essenty.lifecycle.resume
import com.arkivanov.essenty.statekeeper.SerializableContainer
import com.arkivanov.essenty.statekeeper.StateKeeperDispatcher
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.feature.chat.main.ChatComponent
import com.yet1other.bit.feature.chat.main.PreviewChatComponent
import com.yet1other.bit.feature.groups.info.GroupInfoComponent
import com.yet1other.bit.feature.groups.info.PreviewGroupInfoComponent
import com.yet1other.bit.feature.groups.invitation.InvitationComponent
import com.yet1other.bit.feature.groups.invitation.PreviewInvitationComponent
import com.yet1other.bit.feature.groups.leave.LeaveGroupComponent
import com.yet1other.bit.feature.groups.leave.PreviewLeaveGroupComponent
import com.yet1other.bit.feature.profile.main.PreviewProfileComponent
import com.yet1other.bit.feature.profile.main.ProfileComponent
import com.yet1other.bit.feature.tab.chats.main.ChatsComponent
import com.yet1other.bit.feature.tab.chats.main.PreviewChatsComponent
import com.yet1other.bit.feature.tab.main.panel.chats.ChatsPanelComponent
import com.yet1other.bit.feature.tab.main.panel.chats.DefaultChatsPanelComponentFactory
import com.yet1other.bit.feature.tab.main.search.FakeSearchComponent
import com.yet1other.bit.feature.tab.main.search.SearchComponent
import com.yet1other.bit.feature.tab.main.tab.TabComponent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json

class ChatsPanelComponentTest {

    private val back = BackDispatcher()
    private var chatsOutput: ((ChatsComponent.Output) -> Unit)? = null
    private var chatOutput: ((ChatComponent.Output) -> Unit)? = null
    private var profileOutput: ((ProfileComponent.Output) -> Unit)? = null
    private var infoOutput: ((GroupInfoComponent.Output) -> Unit)? = null
    private var leaveOutput: ((LeaveGroupComponent.Output) -> Unit)? = null

    /** Every group the question was asked about. */
    private val asked = mutableListOf<ChatId>()
    private var invitationOutput: ((InvitationComponent.Output) -> Unit)? = null
    private val invitationsMade = mutableListOf<ChatId>()
    private val searches = FakeSearchComponent.Factory()
    private val lifecycle = LifecycleRegistry()

    /** Every chat a component was made for, in order. */
    private val made = mutableListOf<ChatId>()

    /** Stands for a back callback of the list itself, like the open Archived page or a selection. */
    private var listBack: BackCallback? = null

    /** The same of the open chat: its search, its selection. */
    private var chatBack: BackCallback? = null

    private val groupPages = mutableListOf<GroupInfoComponent>()

    private var keeper = StateKeeperDispatcher()
    private var archivedOpened = 0

    private fun panel(
        saved: SerializableContainer? = null,
        startChat: ChatId? = null,
        invited: Boolean = false,
    ): ChatsPanelComponent {
        keeper = StateKeeperDispatcher(saved)
        return DefaultChatsPanelComponentFactory(
            chats = { context, onOutput ->
                chatsOutput = onOutput
                listBack?.let(context.backHandler::register)
                object : ChatsComponent by PreviewChatsComponent() {
                    override fun onArchivedClicked() {
                        archivedOpened++
                    }
                }
            },
            chat = { context, id, onOutput ->
                made += id
                chatOutput = onOutput
                chatBack?.let(context.backHandler::register)
                PreviewChatComponent()
            },
            profile = { _, _, onOutput ->
                profileOutput = onOutput
                PreviewProfileComponent()
            },
            info = { _, _, onOutput ->
                infoOutput = onOutput
                PreviewGroupInfoComponent().also { groupPages += it }
            },
            leave = { _, group, onOutput ->
                asked += group
                leaveOutput = onOutput
                PreviewLeaveGroupComponent()
            },
            invitation = { _, chat, onOutput ->
                invitationsMade += chat
                invitationOutput = onOutput
                PreviewInvitationComponent(onOutput = onOutput)
            },
            search = searches,
        )(
            DefaultComponentContext(lifecycle.apply { resume() }, keeper, backHandler = back),
            startChat?.let { TabComponent.StartChat(it, invited) },
        )
    }

    private fun ChatsPanelComponent.chat() = panels.value.details?.instance?.id

    private fun ChatsPanelComponent.profile() = panels.value.extra?.instance?.chat

    @Test
    fun theListOpensAChatAndItsBackClosesIt() {
        val panel = panel()
        assertNull(panel.panels.value.details)

        chatsOutput!!(ChatsComponent.Output.OpenChat(ChatId(5)))
        assertEquals(ChatId(5), panel.chat())

        chatsOutput!!(ChatsComponent.Output.OpenChat(ChatId(7)))
        assertEquals(ChatId(7), panel.chat(), "another chat replaces the open one")

        chatOutput!!(ChatComponent.Output.Back)
        assertNull(panel.panels.value.details)
    }

    /** A link on a cold start (ADR-057). */
    @Test
    fun aStartChatIsOpenAtOnceAndBackLeadsToTheList() {
        val panel = panel(startChat = ChatId(5))
        assertEquals(ChatId(5), panel.chat())
        assertNull(panel.panels.value.extra)

        assertTrue(back.back())
        assertNull(panel.panels.value.details)
    }

    @Test
    fun restoredPanelsStayAsTheyWereLeftAndNotOnTheStartChat() {
        panel(startChat = ChatId(5)).onBackClicked()

        assertNull(panel(saved = keeper.save(), startChat = ChatId(5)).panels.value.details)
    }

    @Test
    fun theBackGestureClosesTheChatOnOnePaneOnly() {
        val panel = panel()
        chatsOutput!!(ChatsComponent.Output.OpenChat(ChatId(5)))
        assertTrue(back.back())
        assertNull(panel.panels.value.details)

        panel.setMode(ChildPanelsMode.DUAL)
        chatsOutput!!(ChatsComponent.Output.OpenChat(ChatId(5)))
        assertFalse(back.back(), "side by side, back leaves the tab rather than closing the chat")
        assertEquals(ChatId(5), panel.chat())
    }

    @Test
    fun onOnePaneBackClosesAChatOpenedFromTheArchivedPageBeforeThePage() {
        var pageClosed = 0
        listBack = BackCallback { pageClosed++ }
        val panel = panel()

        chatsOutput!!(ChatsComponent.Output.OpenChat(ChatId(5)))
        assertTrue(back.back())
        assertNull(panel.panels.value.details)
        assertEquals(0, pageClosed, "the page under the chat stays")

        assertTrue(back.back())
        assertEquals(1, pageClosed)
    }

    @Test
    fun theModeChangesKeepTheOpenChat() {
        val panel = panel()
        chatsOutput!!(ChatsComponent.Output.OpenChat(ChatId(5)))

        panel.setMode(ChildPanelsMode.DUAL)
        assertEquals(ChildPanelsMode.DUAL, panel.panels.value.mode)
        panel.setMode(ChildPanelsMode.SINGLE)
        assertEquals(ChatId(5), panel.chat())
    }

    @Test
    fun theChatOpensTheProfileInTheExtraPanelAndBackClosesTheProfileFirst() {
        val panel = panel()
        chatsOutput!!(ChatsComponent.Output.OpenChat(ChatId(5)))
        chatOutput!!(ChatComponent.Output.OpenProfile(ChatId(5)))
        assertEquals(ChatId(5), panel.profile())

        panel.onBackClicked()
        assertNull(panel.panels.value.extra)
        assertEquals(ChatId(5), panel.chat())

        panel.onBackClicked()
        assertNull(panel.panels.value.details)
    }

    @Test
    fun theBackGestureClosesTheProfileBeforeTheChat() {
        val panel = panel()
        chatsOutput!!(ChatsComponent.Output.OpenChat(ChatId(5)))
        panel.openProfile(ChatId(5))

        assertTrue(back.back())
        assertNull(panel.panels.value.extra)
        assertEquals(ChatId(5), panel.chat())
    }

    @Test
    fun theProfileBackClosesOnlyTheProfile() {
        val panel = panel()
        chatsOutput!!(ChatsComponent.Output.OpenChat(ChatId(5)))
        chatOutput!!(ChatComponent.Output.OpenProfile(ChatId(5)))

        profileOutput!!(ProfileComponent.Output.Back)
        assertNull(panel.panels.value.extra)
        assertEquals(ChatId(5), panel.chat())
    }

    @Test
    fun messageOnTheProfileShowsThatChatWithTheProfileClosed() {
        val panel = panel()
        chatsOutput!!(ChatsComponent.Output.OpenChat(ChatId(5)))
        chatOutput!!(ChatComponent.Output.OpenProfile(ChatId(5)))

        profileOutput!!(ProfileComponent.Output.OpenChat(ChatId(8)))
        assertEquals(ChatId(8), panel.chat())
        assertNull(panel.panels.value.extra)
    }

    @Test
    fun searchOnAProfileShowsThatChatWithItsSearchOpen() {
        val panel = panel()
        chatsOutput!!(ChatsComponent.Output.OpenChat(ChatId(5)))
        chatOutput!!(ChatComponent.Output.OpenProfile(ChatId(5)))
        profileOutput!!(ProfileComponent.Output.OpenSearch(ChatId(5)))
        assertNull(panel.panels.value.extra)
        assertNotNull(panel.panels.value.details?.instance?.component?.model?.value?.search)
        assertEquals(listOf(ChatId(5)), made, "the open chat stays the same one")

        chatOutput!!(ChatComponent.Output.OpenGroup(ChatId(5)))
        infoOutput!!(GroupInfoComponent.Output.OpenProfile(ChatId(8)))
        profileOutput!!(ProfileComponent.Output.OpenSearch(ChatId(8)))
        assertEquals(ChatId(8), panel.chat())
        assertNull(panel.panels.value.extra)
        assertNotNull(panel.panels.value.details?.instance?.component?.model?.value?.search)
    }

    private fun ChatsPanelComponent.groupPage() =
        (panels.value.extra?.instance as? ChatsPanelComponent.Extra.Group)?.chat

    @Test
    fun aProfileOpenedFromTheGroupsPageLeadsBackToIt() {
        val panel = panel()
        chatsOutput!!(ChatsComponent.Output.OpenChat(ChatId(5)))
        chatOutput!!(ChatComponent.Output.OpenGroup(ChatId(5)))
        assertEquals(ChatId(5), panel.groupPage())

        infoOutput!!(GroupInfoComponent.Output.OpenProfile(ChatId(8)))
        assertIs<ChatsPanelComponent.Extra.Profile>(panel.panels.value.extra?.instance)
        assertEquals(ChatId(8), panel.profile())
        assertTrue(back.back())
        assertEquals(ChatId(5), panel.groupPage())

        infoOutput!!(GroupInfoComponent.Output.OpenProfile(ChatId(8)))
        profileOutput!!(ProfileComponent.Output.Back)
        assertEquals(ChatId(5), panel.groupPage())

        infoOutput!!(GroupInfoComponent.Output.Back)
        assertNull(panel.panels.value.extra)
        assertEquals(ChatId(5), panel.chat())
    }

    @Test
    fun theGroupsPageAsksBeforeLeavingAndOpensPrivateChats() {
        val panel = panel()
        chatsOutput!!(ChatsComponent.Output.OpenChat(ChatId(5)))
        chatOutput!!(ChatComponent.Output.OpenGroup(ChatId(5)))
        infoOutput!!(GroupInfoComponent.Output.Leave)
        assertEquals(listOf(ChatId(5)), asked)
        leaveOutput!!(LeaveGroupComponent.Output.Cancelled)
        assertEquals(ChatId(5), panel.groupPage())

        infoOutput!!(GroupInfoComponent.Output.Leave)
        leaveOutput!!(LeaveGroupComponent.Output.Left)
        assertNull(panel.panels.value.extra)
        assertNull(panel.chat())

        chatOutput!!(ChatComponent.Output.OpenGroup(ChatId(5)))
        infoOutput!!(GroupInfoComponent.Output.OpenChat(ChatId(8)))
        assertEquals(ChatId(8), panel.chat())
        assertNull(panel.panels.value.extra)
    }

    @Test
    fun openChatFromOutsideReplacesTheChatAndClosesTheProfile() {
        val panel = panel()
        chatsOutput!!(ChatsComponent.Output.OpenChat(ChatId(5)))
        panel.openProfile(ChatId(5))

        panel.openChat(ChatId(3))
        assertEquals(ChatId(3), panel.chat())
        assertNull(panel.panels.value.extra)
    }

    @Test
    fun theArchiveOpensInTheListWithNothingOverIt() {
        val panel = panel()
        panel.openChat(ChatId(5))
        panel.openProfile(ChatId(5))

        panel.openArchived()

        assertNull(panel.panels.value.details)
        assertNull(panel.panels.value.extra)
        assertEquals(1, archivedOpened)
    }

    @Test
    fun besideTheListTheChatStaysWhenTheArchiveOpens() {
        val panel = panel()
        panel.setMode(ChildPanelsMode.DUAL)
        panel.openChat(ChatId(5))

        panel.openArchived()

        assertEquals(ChatId(5), panel.chat())
        assertEquals(1, archivedOpened)
    }

    /** The page goes, so the search is not under it. */
    @Test
    fun searchOnTheGroupsPageOpensTheSearchOfItsChat() {
        val panel = panel()
        panel.openChat(ChatId(5))
        chatOutput!!(ChatComponent.Output.OpenGroup(ChatId(5)))
        infoOutput!!(GroupInfoComponent.Output.Search)
        assertNull(panel.panels.value.extra)
        assertNotNull(panel.panels.value.details?.instance?.component?.model?.value?.search)
    }

    private fun ChatsPanelComponent.invitation() = invitationSlot.value.child?.instance

    /** A row, a search result, a notification: the chat itself is never made. */
    @Test
    fun anInvitationIsASheetOverTheListAndJoinOpensTheChat() {
        val panel = panel()
        chatsOutput!!(ChatsComponent.Output.OpenChat(ChatId(5), invited = true))
        assertNotNull(panel.invitation())
        invitationOutput!!(InvitationComponent.Output.Closed)
        assertNull(panel.invitation())

        searches.made.single().apply { invited = true }.onResultClicked(ChatId(5))
        assertNotNull(panel.invitation())
        invitationOutput!!(InvitationComponent.Output.Closed)

        panel.openChat(ChatId(5), invited = true)
        assertNotNull(panel.invitation())
        assertEquals(emptyList(), made)
        invitationOutput!!(InvitationComponent.Output.Joined)
        assertNull(panel.invitation())
        assertEquals(ChatId(5), panel.chat())
    }

    @Test
    fun anInvitationFromOutsideClosesTheChatOnOnePaneAndKeepsAnotherOneOnTwo() {
        val panel = panel()
        panel.openChat(ChatId(3))
        panel.openProfile(ChatId(3))
        panel.openChat(ChatId(5), invited = true)
        assertNull(panel.panels.value.details)
        assertNull(panel.panels.value.extra)

        panel.setMode(ChildPanelsMode.DUAL)
        panel.openChat(ChatId(3))
        assertNull(panel.invitation(), "another chat was asked for")
        panel.openChat(ChatId(5), invited = true)
        assertEquals(ChatId(3), panel.chat())
        assertNotNull(panel.invitation())
    }

    /** Removed before: its old chat is open and gives way, on two panes too. */
    @Test
    fun invitedAgainTheOpenChatClosesForTheSheet() {
        val panel = panel()
        panel.setMode(ChildPanelsMode.DUAL)
        panel.openChat(ChatId(5))
        chatOutput!!(ChatComponent.Output.OpenInvitation(ChatId(5)))
        assertNull(panel.panels.value.details)
        assertNotNull(panel.invitation())
    }

    /**
     * A notification on a cold start; ended by the system, the app comes back with what was open, and closed it stays
     * closed.
     */
    @Test
    fun aStartInvitationIsOpenOverTheListAndIsRestored() {
        val panel = panel(startChat = ChatId(5), invited = true)
        assertNotNull(panel.invitation())
        assertNull(panel.panels.value.details)
        assertEquals(emptyList(), made)

        val restored = panel(saved = keeper.save(), startChat = ChatId(5), invited = true)
        assertEquals(listOf(ChatId(5), ChatId(5)), invitationsMade)
        assertNotNull(restored.invitation()).onCloseClicked()
        assertNull(panel(saved = keeper.save(), startChat = ChatId(5), invited = true).invitation())
    }

    /** A notification tapped while New message or "Leave Camp B?" is open: either would hide the chat. */
    @Test
    fun openChatFromOutsideClosesTheSheetOfTheListAndTheQuestionBeforeLeaving() {
        val panel = panel()
        panel.panels.value.main.instance.onCreateClicked()
        assertNotNull(panel.panels.value.main.instance.sheetSlot.value.child)
        panel.openChat(ChatId(3))
        assertNull(panel.panels.value.main.instance.sheetSlot.value.child)
        assertEquals(ChatId(3), panel.chat())

        chatsOutput!!(ChatsComponent.Output.LeaveGroup(ChatId(7)))
        panel.openChat(ChatId(4))
        assertNull(panel.dialogSlot.value.child)
        assertEquals(ChatId(4), panel.chat())
    }

    @Test
    fun leavingAGroupClosesItsChatOnly() {
        val panel = panel()
        chatsOutput!!(ChatsComponent.Output.OpenChat(ChatId(5)))

        chatsOutput!!(ChatsComponent.Output.LeaveGroup(ChatId(7)))
        leaveOutput!!(LeaveGroupComponent.Output.Left)
        assertNull(panel.dialogSlot.value.child)
        assertEquals(ChatId(5), panel.chat(), "another chat stays open")

        chatsOutput!!(ChatsComponent.Output.LeaveGroup(ChatId(5)))
        leaveOutput!!(LeaveGroupComponent.Output.Cancelled)
        assertNull(panel.dialogSlot.value.child)
        assertEquals(ChatId(5), panel.chat())

        chatsOutput!!(ChatsComponent.Output.LeaveGroup(ChatId(5)))
        leaveOutput!!(LeaveGroupComponent.Output.Left)
        assertNull(panel.chat())
        assertEquals(listOf(7L, 5, 5).map(::ChatId), asked)
    }

    /**
     * The chat's own component tells the repository that it was opened (ADR-055 §7.6), so none may be opened without
     * one.
     */
    @Test
    fun everyWayIntoAChatMakesItsComponent() {
        val panel = panel(startChat = ChatId(1)) // a link or a notification that started the app
        chatsOutput!!(ChatsComponent.Output.OpenChat(ChatId(2)))
        panel.search.onOpen()
        panel.search.onResultClicked(ChatId(3))
        panel.openProfile(ChatId(3))
        profileOutput!!(ProfileComponent.Output.OpenChat(ChatId(4)))
        chatOutput!!(ChatComponent.Output.OpenChat(ChatId(5))) // "Message privately"
        panel.openChat(ChatId(6)) // a link, a notification or another tab
        panel(saved = keeper.save()) // a restored screen

        assertEquals(listOf(1L, 2, 3, 4, 5, 6, 6).map(::ChatId), made)
    }

    /** "Message privately" in the Live area. */
    @Test
    fun aChatOpenedFromTheChatTakesItsPlaceAndBackReturnsToTheList() {
        val panel = panel()
        chatsOutput!!(ChatsComponent.Output.OpenChat(ChatId(5)))

        chatOutput!!(ChatComponent.Output.OpenChat(ChatId(8)))
        assertEquals(ChatId(8), panel.chat())

        chatOutput!!(ChatComponent.Output.Back)
        assertNull(panel.panels.value.details)
    }

    /** An update from a version whose Live area had a page of its own. */
    @Test
    fun aSavedLivePageOpensOnTheList() {
        val panels = Panels(Unit, OldDetails.Live, ProfileMirror(chatId = 5), ChildPanelsMode.DUAL)
        val panelsSerializer = Panels.serializer(Unit.serializer(), OldDetails.serializer(), ProfileMirror.serializer())
        val old = StateKeeperDispatcher()
        old.register("DefaultChildPanels", OldNavigation.serializer()) {
            OldNavigation(
                navState = SerializableContainer(panels, panelsSerializer),
                childState = listOf(OldChild("list", null), OldChild("live", null), OldChild("profile", null)),
            )
        }
        // Through its text, so it is read by the types of today.
        val text = Json.encodeToString(SerializableContainer.serializer(), old.save())

        val restored = panel(Json.decodeFromString(SerializableContainer.serializer(), text)).panels.value
        assertEquals(ChildPanelsMode.DUAL, restored.mode, "the saved state was read")
        assertNull(restored.details)
        assertNull(restored.extra)
    }

    @Test
    fun theTabOwnsAChatsSearchThatStartsClosed() {
        val panel = panel()

        assertEquals(SearchComponent.Origin.Chats, panel.search.origin)
        assertFalse(panel.search.model.value.active)
    }

    @Test
    fun aResultOnOnePaneClosesSearchAndOpensTheChat() {
        val panel = panel()
        panel.search.onOpen()

        panel.search.onResultClicked(ChatId(4))

        assertEquals(ChatId(4), panel.chat())
        assertFalse(panel.search.model.value.active)
    }

    @Test
    fun aResultOnTwoPanesKeepsSearchOpenBesideTheChat() {
        val panel = panel()
        panel.setMode(ChildPanelsMode.DUAL)
        panel.search.onOpen()

        panel.search.onResultClicked(ChatId(4))

        assertEquals(ChatId(4), panel.chat())
        assertTrue(panel.search.model.value.active)
    }

    /** PR #7 review, minor 8: the path a message notification will take must not leave search open under the chat. */
    @Test
    fun openChatFromOutsideClosesSearchOnOnePaneAndKeepsItOnTwo() {
        val single = panel()
        single.search.onOpen()
        single.openChat(ChatId(6))
        assertEquals(ChatId(6), single.chat())
        assertFalse(single.search.model.value.active)

        val dual = panel()
        dual.setMode(ChildPanelsMode.DUAL)
        dual.search.onOpen()
        dual.openChat(ChatId(6))
        assertEquals(ChatId(6), dual.chat())
        assertTrue(dual.search.model.value.active)
    }

    /** The keyboard of the search would cover the countdown and its Cancel. */
    @Test
    fun anOpenedSearchStopsTheCountdownToTheWipe() {
        val panel = panel()
        val list = panel.panels.value.main.instance
        list.onTitleLongPressed()
        assertIs<ChatsComponent.WipeCountdown.Running>(list.wipeCountdown.value)

        panel.search.onOpen()

        assertEquals(ChatsComponent.WipeCountdown.Stopped(leftScreen = false), list.wipeCountdown.value)
    }

    @Test
    fun whatLiesOverTheListStopsTheCountdownToTheWipe() {
        val panel = panel()
        val list = panel.panels.value.main.instance
        fun stops(what: String, cover: () -> Unit) {
            list.onTitleLongPressed()
            assertIs<ChatsComponent.WipeCountdown.Running>(list.wipeCountdown.value)
            cover()
            assertIs<ChatsComponent.WipeCountdown.Stopped>(list.wipeCountdown.value, what)
        }
        stops("an invitation") { chatsOutput!!(ChatsComponent.Output.OpenChat(ChatId(5), invited = true)) }
        stops("the question Leave") { chatsOutput!!(ChatsComponent.Output.LeaveGroup(ChatId(5))) }

        // Side by side the list stays on the screen, and so does its countdown.
        panel.setMode(ChildPanelsMode.DUAL)
        panel.openChat(ChatId(5))
        stops("the menu of the chat") { panel.panels.value.details!!.instance.component.onMoreClicked() }
        list.onTitleLongPressed()
        chatOutput!!(ChatComponent.Output.OpenGroup(ChatId(5)))
        assertIs<ChatsComponent.WipeCountdown.Running>(list.wipeCountdown.value)
        stops("a sheet of the group's page") { groupPages.last().onAddClicked() }
        panel.openProfile(ChatId(5))
        stops("the question of a profile") {
            (panel.panels.value.extra!!.instance as ChatsPanelComponent.Extra.Profile).component.onBlockClicked()
        }
    }

    /** The saved form of that version: its serial names and fields, and Decompose's own wrapper. */
    @Serializable
    private sealed interface OldDetails {
        @Serializable
        @SerialName("com.yet1other.bit.feature.tab.main.panel.chats.DefaultChatsPanelComponent.DetailsConfig.Live")
        data object Live : OldDetails
    }

    @Serializable private data class ProfileMirror(val chatId: Long)

    @Serializable private class OldNavigation(val navState: SerializableContainer, val childState: List<OldChild>)

    @Serializable private class OldChild(val key: String, val savedState: SerializableContainer?)
}
