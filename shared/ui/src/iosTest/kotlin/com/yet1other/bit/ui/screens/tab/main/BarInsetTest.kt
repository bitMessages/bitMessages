package com.yet1other.bit.ui.screens.tab.main

import androidx.compose.ui.geometry.Size
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.runSkikoComposeUiTest
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeUp
import com.arkivanov.decompose.Child
import com.arkivanov.decompose.router.panels.ChildPanels
import com.arkivanov.decompose.router.panels.ChildPanelsMode
import com.arkivanov.decompose.router.stack.ChildStack
import com.arkivanov.decompose.value.MutableValue
import com.arkivanov.essenty.backhandler.BackDispatcher
import com.arkivanov.essenty.backhandler.BackHandler
import com.yet1other.bit.domain.chat.ChatId
import com.yet1other.bit.feature.tab.chats.ChatsComponent
import com.yet1other.bit.feature.tab.chats.PreviewChatsComponent
import com.yet1other.bit.feature.tab.main.panel.chats.ChatsPanelComponent
import com.yet1other.bit.feature.tab.main.search.PreviewSearchComponent
import com.yet1other.bit.feature.tab.main.tab.TabComponent
import com.yet1other.bit.resources.AppTheme
import kotlin.test.Test

@OptIn(ExperimentalTestApi::class)
class BarInsetTest {

    /**
     * The bar hides on a spring that goes a little too far. A window without a bottom inset, as here, has nothing that
     * takes this up: the padding of what rides on the bar went below zero, which throws.
     */
    @Test
    fun theBarHidesAndShowsInAWindowWithoutABottomInset() = runSkikoComposeUiTest(size = Size(400f, 500f)) {
        mainClock.autoAdvance = false
        setContent { AppTheme(darkTheme = false) { MainTabContent(ChatsAlone()) } }
        repeat(30) { mainClock.advanceTimeByFrame() }
        onRoot().performTouchInput { swipeUp() }
        repeat(120) { mainClock.advanceTimeByFrame() }
        onRoot().performTouchInput { swipeDown() }
        repeat(120) { mainClock.advanceTimeByFrame() }
    }

    private class ChatsAlone : TabComponent {
        override val childStack = MutableValue(
            ChildStack<Any, TabComponent.MainChild>(Child.Created("chats", TabComponent.MainChild.ChatsChild(Chats()))),
        )
        override val barSearch = MutableValue(TabComponent.BarSearch(search = null))
        override val model = MutableValue(TabComponent.Model(outboxFailed = 0))

        override fun openChats() = Unit
        override fun openPeople() = Unit
        override fun openOutbox() = Unit
        override fun openSettings() = Unit
        override fun openChat(id: ChatId) = Unit
        override fun setPanelsMode(mode: ChildPanelsMode) = Unit
    }

    private class Chats : ChatsPanelComponent {
        override val panels = MutableValue(
            ChildPanels<Any, ChatsComponent, Any, ChatsPanelComponent.Details, Any, ChatsPanelComponent.Extra>(
                main = Child.Created("list", PreviewChatsComponent()),
            ),
        )
        override val search = PreviewSearchComponent()
        override val backHandler: BackHandler = BackDispatcher()
        override fun setMode(mode: ChildPanelsMode) = Unit
        override fun onBackClicked() = Unit
        override fun openChat(id: ChatId) = Unit
        override fun openProfile(chat: ChatId) = Unit
    }
}
