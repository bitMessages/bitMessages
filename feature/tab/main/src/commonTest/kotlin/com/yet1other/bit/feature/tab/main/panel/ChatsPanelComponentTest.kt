package com.yet1other.bit.feature.tab.main.panel

import com.arkivanov.decompose.DefaultComponentContext
import com.arkivanov.decompose.router.panels.ChildPanelsMode
import com.arkivanov.essenty.backhandler.BackCallback
import com.arkivanov.essenty.backhandler.BackDispatcher
import com.arkivanov.essenty.lifecycle.LifecycleRegistry
import com.arkivanov.essenty.lifecycle.resume
import com.yet1other.bit.domain.chat.ChatId
import com.yet1other.bit.feature.chat.ChatComponent
import com.yet1other.bit.feature.chat.PreviewChatComponent
import com.yet1other.bit.feature.profile.PreviewProfileComponent
import com.yet1other.bit.feature.profile.ProfileComponent
import com.yet1other.bit.feature.tab.chats.ChatsComponent
import com.yet1other.bit.feature.tab.chats.PreviewChatsComponent
import com.yet1other.bit.feature.tab.main.panel.chats.ChatsPanelComponent
import com.yet1other.bit.feature.tab.main.panel.chats.DefaultChatsPanelComponentFactory
import com.yet1other.bit.feature.tab.main.search.FakeSearchComponent
import com.yet1other.bit.feature.tab.main.search.SearchComponent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class ChatsPanelComponentTest {

    private val back = BackDispatcher()
    private var chatsOutput: ((ChatsComponent.Output) -> Unit)? = null
    private var chatOutput: ((ChatComponent.Output) -> Unit)? = null
    private var profileOutput: ((ProfileComponent.Output) -> Unit)? = null
    private val searches = FakeSearchComponent.Factory()

    /** Stands for a back callback of the list itself, like the open Archived page or a selection. */
    private var listBack: BackCallback? = null

    private fun panel(): ChatsPanelComponent =
        DefaultChatsPanelComponentFactory(
            chats = { context, onOutput ->
                chatsOutput = onOutput
                listBack?.let(context.backHandler::register)
                PreviewChatsComponent()
            },
            chat = { _, _, onOutput -> chatOutput = onOutput; PreviewChatComponent() },
            profile = { _, _, onOutput -> profileOutput = onOutput; PreviewProfileComponent() },
            search = searches,
        )(DefaultComponentContext(LifecycleRegistry().apply { resume() }, backHandler = back))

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
    fun openChatFromOutsideReplacesTheChatAndClosesTheProfile() {
        val panel = panel()
        chatsOutput!!(ChatsComponent.Output.OpenChat(ChatId(5)))
        panel.openProfile(ChatId(5))

        panel.openChat(ChatId(3))
        assertEquals(ChatId(3), panel.chat())
        assertNull(panel.panels.value.extra)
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
}
