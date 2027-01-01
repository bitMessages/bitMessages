package com.yet1other.bit.ui.screens.root.main

import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.runComposeUiTest
import com.arkivanov.decompose.Child
import com.arkivanov.decompose.router.panels.ChildPanelsMode
import com.arkivanov.decompose.router.slot.ChildSlot
import com.arkivanov.decompose.router.stack.ChildStack
import com.arkivanov.decompose.value.MutableValue
import com.arkivanov.decompose.value.Value
import com.arkivanov.essenty.backhandler.BackDispatcher
import com.arkivanov.essenty.backhandler.BackHandler
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.domain.settings.model.Appearance
import com.yet1other.bit.domain.settings.model.ThemeMode
import com.yet1other.bit.feature.call.main.CallComponent
import com.yet1other.bit.feature.onboarding.PreviewOnboardingComponent
import com.yet1other.bit.feature.root.link.AppLink
import com.yet1other.bit.feature.root.main.RootComponent
import com.yet1other.bit.feature.tab.main.tab.TabComponent
import com.yet1other.bit.feature.tab.outbox.PreviewOutboxComponent
import com.yet1other.bit.feature.wipe.WipeComponent
import com.yet1other.bit.resources.AppTheme
import kotlin.test.Test
import kotlin.test.assertEquals

/** W0b: only a finished onboarding slides to the tabs. A launch and a wiped identity change the screen at once. */
@OptIn(ExperimentalTestApi::class)
class RootTransitionTest {

    @Test
    fun aFinishedOnboardingSlidesToTheTabs() =
        runRoot(ONBOARDING) { root ->
            root.show(TABS)
            frames(5)
            assertEquals(true to true, shown())
            frames(60)
            assertEquals(false to true, shown())
        }

    @Test
    fun aLaunchShowsTheTabsAtOnce() =
        runRoot(WAITING) { root ->
            root.show(TABS)
            frames(5)
            assertEquals(false to true, shown())
        }

    @Test
    fun aWipedIdentityLeavesTheTabsAtOnce() =
        runRoot(TABS) { root ->
            assertEquals(false to true, shown())
            root.show(ONBOARDING)
            frames(5)
            assertEquals(true to false, shown())
        }

    /** Onboarding on screen, tabs on screen. */
    private fun ComposeUiTest.shown(): Pair<Boolean, Boolean> =
        onAllNodes(hasText("Chat with people near you")).fetchSemanticsNodes().isNotEmpty() to
            onAllNodes(hasText("Outbox")).fetchSemanticsNodes().isNotEmpty()

    private fun runRoot(first: RootComponent.Child, test: ComposeUiTest.(FakeRoot) -> Unit) = runComposeUiTest {
        val root = FakeRoot(first)
        mainClock.autoAdvance = false
        setContent { AppTheme(darkTheme = false) { RootContent(root) } }
        frames(5)
        test(root)
    }

    private fun ComposeUiTest.frames(count: Int) = repeat(count) { mainClock.advanceTimeByFrame() }

    private class FakeRoot(first: RootComponent.Child) : RootComponent {
        override val stack = MutableValue(stackOf(first))
        override val theme = MutableValue(ThemeMode.System)
        override val appearance = MutableValue(Appearance())
        override val wipeSlot: Value<ChildSlot<*, WipeComponent>> = MutableValue(ChildSlot<Any, WipeComponent>())
        override val callSlot: Value<ChildSlot<*, CallComponent>> = MutableValue(ChildSlot<Unit, CallComponent>())
        override val backHandler: BackHandler = BackDispatcher()

        /** The root's stack always holds one screen. */
        fun show(child: RootComponent.Child) {
            stack.value = stackOf(child)
        }

        override fun onBackClicked() = Unit

        override fun openWipe() = Unit

        override fun openLink(link: AppLink) = Unit

        private fun stackOf(child: RootComponent.Child) =
            ChildStack<Any, RootComponent.Child>(Child.Created(child::class.simpleName.orEmpty(), child))
    }

    private class FakeTabs : TabComponent {
        override val childStack =
            MutableValue(
                ChildStack<Any, TabComponent.MainChild>(
                    Child.Created("outbox", TabComponent.MainChild.OutboxChild(PreviewOutboxComponent())),
                ),
            )
        override val barSearch = MutableValue(TabComponent.BarSearch(search = null))
        override val model = MutableValue(TabComponent.Model(outboxFailed = 0))

        override fun openChats() = Unit

        override fun openPeople() = Unit

        override fun openOutbox() = Unit

        override fun openSettings() = Unit

        override fun openChat(id: ChatId, invited: Boolean) = Unit

        override fun openRecorder(id: ChatId) = Unit

        override fun setPanelsMode(mode: ChildPanelsMode) = Unit
    }

    private companion object {
        val WAITING = RootComponent.Child.Waiting(blocked = false)
        val ONBOARDING = RootComponent.Child.Onboarding(PreviewOnboardingComponent())
        val TABS = RootComponent.Child.Tab(FakeTabs())
    }
}
