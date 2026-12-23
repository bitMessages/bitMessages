package com.yet1other.bit.feature.tab.main.panel

import com.arkivanov.decompose.DefaultComponentContext
import com.arkivanov.decompose.router.panels.ChildPanelsMode
import com.arkivanov.decompose.router.panels.Panels
import com.arkivanov.essenty.backhandler.BackCallback
import com.arkivanov.essenty.backhandler.BackDispatcher
import com.arkivanov.essenty.lifecycle.LifecycleRegistry
import com.arkivanov.essenty.lifecycle.pause
import com.arkivanov.essenty.lifecycle.resume
import com.arkivanov.essenty.statekeeper.SerializableContainer
import com.arkivanov.essenty.statekeeper.StateKeeperDispatcher
import com.yet1other.bit.domain.chat.ChatId
import com.yet1other.bit.feature.chat.ChatComponent
import com.yet1other.bit.feature.chat.PreviewChatComponent
import com.yet1other.bit.feature.profile.PreviewProfileComponent
import com.yet1other.bit.feature.profile.ProfileComponent
import com.yet1other.bit.feature.tab.chats.ChatsComponent
import com.yet1other.bit.feature.tab.chats.PreviewChatsComponent
import com.yet1other.bit.feature.tab.main.panel.chats.ChatOnScreen
import com.yet1other.bit.feature.tab.main.panel.chats.ChatsPanelComponent
import com.yet1other.bit.feature.tab.main.panel.chats.DefaultChatsPanelComponentFactory
import com.yet1other.bit.feature.tab.main.search.FakeSearchComponent
import com.yet1other.bit.feature.tab.main.search.SearchComponent
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ChatsPanelComponentTest {

    private val back = BackDispatcher()
    private var chatsOutput: ((ChatsComponent.Output) -> Unit)? = null
    private var chatOutput: ((ChatComponent.Output) -> Unit)? = null
    private var profileOutput: ((ProfileComponent.Output) -> Unit)? = null
    private val searches = FakeSearchComponent.Factory()
    private val chatOnScreen = ChatOnScreen()
    private val lifecycle = LifecycleRegistry()

    /** Every chat a component was made for, in order. */
    private val made = mutableListOf<ChatId>()

    /** Stands for a back callback of the list itself, like the open Archived page or a selection. */
    private var listBack: BackCallback? = null

    private var keeper = StateKeeperDispatcher()

    private fun panel(saved: SerializableContainer? = null, startChat: ChatId? = null): ChatsPanelComponent {
        keeper = StateKeeperDispatcher(saved)
        return DefaultChatsPanelComponentFactory(
            chats = { context, onOutput ->
                chatsOutput = onOutput
                listBack?.let(context.backHandler::register)
                PreviewChatsComponent()
            },
            chat = { _, id, onOutput -> made += id; chatOutput = onOutput; PreviewChatComponent() },
            profile = { _, _, onOutput -> profileOutput = onOutput; PreviewProfileComponent() },
            search = searches,
            chatOnScreen = chatOnScreen,
        )(DefaultComponentContext(lifecycle.apply { resume() }, keeper, backHandler = back), startChat)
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
    fun theOpenChatIsOnScreenOnlyWhileItIsInFront() {
        val panel = panel()
        assertNull(chatOnScreen.chat.value, "the list is no chat")

        chatsOutput!!(ChatsComponent.Output.OpenChat(ChatId(5)))
        assertEquals(ChatId(5), chatOnScreen.chat.value)

        chatsOutput!!(ChatsComponent.Output.OpenChat(ChatId(7)))
        assertEquals(ChatId(7), chatOnScreen.chat.value, "another chat replaces the open one")

        lifecycle.pause()
        assertNull(chatOnScreen.chat.value, "the app is in the background")
        lifecycle.resume()
        assertEquals(ChatId(7), chatOnScreen.chat.value)

        panel.openProfile(ChatId(7))
        assertNull(chatOnScreen.chat.value, "the profile covers it")
        panel.onBackClicked()
        assertEquals(ChatId(7), chatOnScreen.chat.value)

        panel.onBackClicked()
        assertNull(chatOnScreen.chat.value)
    }

    @Test
    fun besideTheListTheChatIsOnScreen() {
        val panel = panel()
        panel.setMode(ChildPanelsMode.DUAL)
        chatsOutput!!(ChatsComponent.Output.OpenChat(ChatId(5)))

        assertEquals(ChatId(5), chatOnScreen.chat.value)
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
    fun openChatFromOutsideReplacesTheChatAndClosesTheProfile() {
        val panel = panel()
        chatsOutput!!(ChatsComponent.Output.OpenChat(ChatId(5)))
        panel.openProfile(ChatId(5))

        panel.openChat(ChatId(3))
        assertEquals(ChatId(3), panel.chat())
        assertNull(panel.panels.value.extra)
    }

    /** The chat's own component tells the repository that it was opened (ADR-055 §7.6), so none may be opened without one. */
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
            OldNavigation(navState = SerializableContainer(panels, panelsSerializer), childState = listOf(OldChild("list", null), OldChild("live", null), OldChild("profile", null)))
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

    /** The saved form of that version: its serial names and fields, and Decompose's own wrapper. */
    @Serializable
    private sealed interface OldDetails {
        @Serializable
        @SerialName("com.yet1other.bit.feature.tab.main.panel.chats.DefaultChatsPanelComponent.DetailsConfig.Live")
        data object Live : OldDetails
    }

    @Serializable
    private data class ProfileMirror(val chatId: Long)

    @Serializable
    private class OldNavigation(val navState: SerializableContainer, val childState: List<OldChild>)

    @Serializable
    private class OldChild(val key: String, val savedState: SerializableContainer?)
}
