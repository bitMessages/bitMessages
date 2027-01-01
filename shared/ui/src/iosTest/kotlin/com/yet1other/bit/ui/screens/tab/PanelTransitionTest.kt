package com.yet1other.bit.ui.screens.tab

import androidx.compose.runtime.Composable
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasContentDescriptionExactly
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.runComposeUiTest
import com.arkivanov.decompose.Child
import com.arkivanov.decompose.router.panels.ChildPanels
import com.arkivanov.decompose.router.panels.ChildPanelsMode
import com.arkivanov.decompose.router.slot.ChildSlot
import com.arkivanov.decompose.value.MutableValue
import com.arkivanov.essenty.backhandler.BackDispatcher
import com.arkivanov.essenty.backhandler.BackEvent
import com.arkivanov.essenty.backhandler.BackHandler
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.feature.chat.main.PreviewChatComponent
import com.yet1other.bit.feature.groups.invitation.InvitationComponent
import com.yet1other.bit.feature.groups.leave.LeaveGroupComponent
import com.yet1other.bit.feature.profile.main.PreviewProfileComponent
import com.yet1other.bit.feature.tab.chats.main.ChatsComponent
import com.yet1other.bit.feature.tab.chats.main.PreviewChatsComponent
import com.yet1other.bit.feature.tab.main.panel.chats.ChatsPanelComponent
import com.yet1other.bit.feature.tab.main.panel.people.PeoplePanelComponent
import com.yet1other.bit.feature.tab.main.panel.settings.SettingsPanelComponent
import com.yet1other.bit.feature.tab.main.search.PreviewSearchComponent
import com.yet1other.bit.feature.tab.people.PeopleComponent
import com.yet1other.bit.feature.tab.people.PreviewPeopleComponent
import com.yet1other.bit.feature.tab.settings.main.PreviewSettingsComponent
import com.yet1other.bit.feature.tab.settings.main.SettingsComponent
import com.yet1other.bit.feature.tab.settings.page.about.PreviewAboutComponent
import com.yet1other.bit.feature.tab.settings.page.licenses.PreviewLicensesComponent
import com.yet1other.bit.resources.AppTheme
import com.yet1other.bit.ui.screens.tab.chats.main.ChatsPanelContent
import com.yet1other.bit.ui.screens.tab.people.PeoplePanelContent
import com.yet1other.bit.ui.screens.tab.settings.SettingsPanelContent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** W0b: a page of every tab opens and closes with the app's page transition, by a click or by the back gesture. */
@OptIn(ExperimentalTestApi::class)
class PanelTransitionTest {

    @Test fun chatsSlidesItsPages() = pagesSlide(ChatsHost())

    @Test fun peopleSlidesItsPages() = pagesSlide(PeopleHost())

    @Test fun settingsSlidesItsPages() = pagesSlide(SettingsHost())

    @Test
    fun aPageOpenedFromAPageSlidesOverIt() =
        runHost(SettingsHost()) { host ->
            host.open()
            settle()
            val aboutX = x(host.page)

            host.openLicenses()
            frames(MID)
            val licenses = x(LICENSES)
            assertTrue(x(host.page) < aboutX, "About did not move away under the licenses")
            assertEquals(0, count(host.list), "the list came back under About")
            settle()
            assertTrue(licenses > x(LICENSES), "the licenses did not slide in")
            assertEquals(0, count(host.page))

            host.pop()
            frames(MID)
            assertTrue(x(host.page) < aboutX, "no way back to About")
            assertEquals(0, count(LICENSES), "a second Back on the leaving licenses would close About")
            settle()
            assertEquals(aboutX, x(host.page))
            assertEquals(0, count(LICENSES))
        }

    @Test
    fun aFinishedGestureClosesThePageOnce() =
        runHost(SettingsHost()) { host ->
            host.open()
            settle()

            host.back.startPredictiveBack(BackEvent(progress = 0f))
            host.back.progressPredictiveBack(BackEvent(progress = 0.5f))
            frames(2)
            host.back.back()
            settle()

            assertEquals(1, host.pops)
            assertEquals(0, count(host.page))
            assertEquals(0f, x(host.list))
        }

    @Test
    fun aCancelledGestureLeavesThePageInPlace() =
        listOf(ChatsHost(), PeopleHost(), SettingsHost()).forEach { new ->
            runHost(new) { host ->
                host.open()
                settle()
                val atRest = x(host.page)

                // Twice: the second gesture starts while the first one still settles.
                repeat(2) {
                    host.back.startPredictiveBack(BackEvent(progress = 0f))
                    host.back.progressPredictiveBack(BackEvent(progress = 0.4f))
                    frames(2)
                    assertEquals(atRest + 0.4f * width(), x(host.page), absoluteTolerance = 1f)
                    assertEquals(-0.6f * 0.25f * width(), x(host.list), absoluteTolerance = 1f)
                    host.back.cancelPredictiveBack()
                    frames(3)
                }
                settle()

                assertEquals(atRest, x(host.page))
                assertEquals(0, count(host.list))
                assertEquals(0, host.pops)
            }
        }

    /**
     * "Message privately" in Live: the private chat takes Live's place while Live still slides in, then Back at once.
     */
    @Test
    fun backFromThePrivateChatThatReplacedLiveAlwaysShowsTheList() {
        for (count in listOf(5, 20)) runHost(ChatsHost()) { host ->
            host.open()
            frames(count)
            host.openPrivateChat()
            frames(5)
            host.back.back()
            assertEquals(1, host.pops)
            repeat(60) { frame ->
                frames(1)
                val at = "replaced after $count frames, frame $frame after Back"
                assertEquals(1, count(host.list), "no list, $at")
                assertTrue(x(host.list) > -0.25f * width() - 1f, at)
            }
            assertEquals(0f, x(host.list))
        }
    }

    @Test
    fun reduceMotionDoesNotSlide() =
        runHost(SettingsHost(), reduceMotion = true) { host ->
            host.open()
            frames(4)
            val opening = x(host.page)
            assertEquals(0f, x(host.list), "the list must stay under the fading page")
            settle()
            assertEquals(x(host.page), opening)

            host.back.startPredictiveBack(BackEvent(progress = 0f))
            host.back.progressPredictiveBack(BackEvent(progress = 0.5f))
            frames(4)
            assertEquals(opening, x(host.page), "the page followed the finger")
            host.back.back()
            frames(4)
            assertEquals(0f, x(host.list))
            settle()
            assertEquals(1, host.pops)
            assertEquals(0, count(host.page))
        }

    @Test
    fun twoPanesDoNotSlide() =
        listOf(ChatsHost(), PeopleHost(), SettingsHost()).forEach { new ->
            new.setMode(ChildPanelsMode.DUAL)
            runHost(new) { host ->
                host.open()
                frames(MID)
                assertEquals(0f, x(host.list))
                val opening = x(host.page)
                settle()
                assertEquals(0f, x(host.list))
                assertEquals(x(host.page), opening)

                host.pop()
                frames(3)
                assertEquals(0, count(host.page), "the page is still leaving")
            }
        }

    private fun pagesSlide(new: Host) =
        runHost(new) { host ->
            assertEquals(0f, x(host.list))

            host.open()
            frames(MID)
            val opening = x(host.page)
            val under = x(host.list)
            settle()
            val atRest = x(host.page)
            assertTrue(opening > atRest && opening < atRest + width(), "opening at $opening, at rest at $atRest")
            assertTrue(under < 0f && under > -0.25f * width(), "the list under the page is at $under")
            assertEquals(0, count(host.list))

            host.pop()
            frames(MID)
            assertEquals(0, count(host.page), "a screen reader can still act on a destroyed page")
            assertTrue(x(host.list) < 0f, "the list does not come back from the side")
            settle()
            assertEquals(0, count(host.page))
            assertEquals(0f, x(host.list))
        }

    private fun <H : Host> runHost(host: H, reduceMotion: Boolean = false, test: ComposeUiTest.(H) -> Unit) =
        runComposeUiTest {
            mainClock.autoAdvance = false
            setContent {
                AppTheme(darkTheme = false, reduceMotion = reduceMotion) { host.Content() }
            }
            settle()
            test(host)
        }

    private fun ComposeUiTest.frames(count: Int) = repeat(count) { mainClock.advanceTimeByFrame() }

    /** Longer than any page transition. */
    private fun ComposeUiTest.settle() = frames(60)

    private fun ComposeUiTest.x(node: SemanticsMatcher): Float = onNode(node).fetchSemanticsNode().positionInRoot.x

    private fun ComposeUiTest.count(node: SemanticsMatcher): Int = onAllNodes(node).fetchSemanticsNodes().size

    private fun ComposeUiTest.width(): Int = onRoot().fetchSemanticsNode().size.width

    /** A tab's panels without its component: [open] and [pop] do what the component's navigation does. */
    private abstract class Host {
        val back = BackDispatcher()
        var pops = 0
            protected set

        abstract val list: SemanticsMatcher
        abstract val page: SemanticsMatcher

        abstract fun setMode(mode: ChildPanelsMode)

        abstract fun open()

        abstract fun pop()

        @Composable abstract fun Content()
    }

    private class ChatsHost : Host(), ChatsPanelComponent {
        override val panels =
            MutableValue(
                ChildPanels<Any, ChatsComponent, Any, ChatsPanelComponent.Details, Any, ChatsPanelComponent.Extra>(
                    main = Child.Created("list", PreviewChatsComponent()),
                ),
            )
        override val search = PreviewSearchComponent()
        override val backHandler: BackHandler = back
        override val list = paneTitle("Chats")
        override val page = hasContentDescriptionExactly("Live area. 12 in this area, public.")

        override fun setMode(mode: ChildPanelsMode) {
            panels.value = panels.value.copy(mode = mode)
        }

        override fun open() {
            val live = ChatsPanelComponent.Details(ChatId(1), PreviewChatComponent(PreviewChatComponent.State.Live))
            panels.value = panels.value.copy(details = Child.Created("live", live))
        }

        fun openPrivateChat() {
            val chat = ChatsPanelComponent.Details(ChatId(7), PreviewChatComponent())
            panels.value = panels.value.copy(details = Child.Created("private", chat))
        }

        override fun pop() = onBackClicked()

        override fun onBackClicked() {
            pops++
            panels.value = panels.value.copy(details = null)
        }

        override fun openChat(id: ChatId, invited: Boolean) = Unit

        override fun openRecorder(id: ChatId) = Unit

        override fun openSearch(id: ChatId) = Unit

        override fun openProfile(chat: ChatId) = Unit

        override fun openArchived() = Unit

        override val dialogSlot = MutableValue(ChildSlot<Any, LeaveGroupComponent>())
        override val invitationSlot = MutableValue(ChildSlot<Any, InvitationComponent>())

        @Composable override fun Content() = ChatsPanelContent(this)
    }

    private class PeopleHost : Host(), PeoplePanelComponent {
        override val panels =
            MutableValue(
                ChildPanels<Any, PeopleComponent, Any, PeoplePanelComponent.Details, Nothing, Nothing>(
                    main = Child.Created("list", PreviewPeopleComponent()),
                ),
            )
        override val search = PreviewSearchComponent()
        override val backHandler: BackHandler = back
        override val list = paneTitle("People")
        override val page = hasContentDescriptionExactly("Back")

        override fun setMode(mode: ChildPanelsMode) {
            panels.value = panels.value.copy(mode = mode)
        }

        override fun open() {
            val profile = PeoplePanelComponent.Details(ChatId(1), PreviewProfileComponent())
            panels.value = panels.value.copy(details = Child.Created("profile", profile))
        }

        override fun pop() = onBackClicked()

        override fun onBackClicked() {
            pops++
            panels.value = panels.value.copy(details = null)
        }

        @Composable override fun Content() = PeoplePanelContent(this)
    }

    private class SettingsHost : Host(), SettingsPanelComponent {
        override val panels =
            MutableValue(
                ChildPanels<
                    Any,
                    SettingsComponent,
                    Any,
                    SettingsPanelComponent.Details,
                    Any,
                    SettingsPanelComponent.Extra,
                >(
                    main = Child.Created("list", PreviewSettingsComponent()),
                ),
            )
        override val backHandler: BackHandler = back
        override val list = paneTitle("Settings")
        override val page = paneTitle("About")

        override fun setMode(mode: ChildPanelsMode) {
            panels.value = panels.value.copy(mode = mode)
        }

        override fun open() {
            val about = SettingsPanelComponent.Details.About(PreviewAboutComponent())
            panels.value = panels.value.copy(details = Child.Created("about", about))
        }

        fun openLicenses() {
            val licenses = SettingsPanelComponent.Extra.Licenses(PreviewLicensesComponent())
            panels.value = panels.value.copy(extra = Child.Created("licenses", licenses))
        }

        override fun pop() = onBackClicked()

        override fun onBackClicked() {
            pops++
            val now = panels.value
            panels.value = if (now.extra != null) now.copy(extra = null) else now.copy(details = null)
        }

        @Composable override fun Content() = SettingsPanelContent(this)
    }

    private companion object {
        /** Part way: the push is steep, 5 frames (80 ms) of its 500 ms leave the page clearly on its way. */
        const val MID = 5
        val LICENSES = paneTitle("Open-source licenses")

        fun paneTitle(title: String) = SemanticsMatcher.expectValue(SemanticsProperties.PaneTitle, title)
    }
}
