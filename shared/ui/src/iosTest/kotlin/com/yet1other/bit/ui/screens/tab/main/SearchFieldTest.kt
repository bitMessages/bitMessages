package com.yet1other.bit.ui.screens.tab.main

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.runSkikoComposeUiTest
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.Density
import com.arkivanov.decompose.Child
import com.arkivanov.decompose.router.panels.ChildPanels
import com.arkivanov.decompose.router.panels.ChildPanelsMode
import com.arkivanov.decompose.router.slot.ChildSlot
import com.arkivanov.decompose.router.stack.ChildStack
import com.arkivanov.decompose.value.MutableValue
import com.arkivanov.essenty.backhandler.BackDispatcher
import com.arkivanov.essenty.backhandler.BackHandler
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.feature.groups.invitation.InvitationComponent
import com.yet1other.bit.feature.groups.leave.LeaveGroupComponent
import com.yet1other.bit.feature.tab.chats.main.ChatsComponent
import com.yet1other.bit.feature.tab.chats.main.PreviewChatsComponent
import com.yet1other.bit.feature.tab.main.panel.chats.ChatsPanelComponent
import com.yet1other.bit.feature.tab.main.search.PreviewSearchComponent
import com.yet1other.bit.feature.tab.main.search.SearchComponent
import com.yet1other.bit.feature.tab.main.tab.TabComponent
import com.yet1other.bit.feature.tab.outbox.PreviewOutboxComponent
import com.yet1other.bit.resources.AppTheme
import com.yet1other.bit.resources.Res
import com.yet1other.bit.resources.home_create
import com.yet1other.bit.resources.home_title_label
import com.yet1other.bit.resources.search_close_to_tab
import com.yet1other.bit.resources.tab_chats
import com.yet1other.bit.resources.tab_search_chats
import com.yet1other.bit.resources.tab_settings
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getString

/** The search field over the tab bar (R5a). */
@OptIn(ExperimentalTestApi::class)
class SearchFieldTest {

    private fun words(resource: StringResource, vararg args: Any): String = runBlocking { getString(resource, *args) }

    private val SemanticsNodeInteraction.bounds: Rect
        get() = fetchSemanticsNode().boundsInRoot

    private val ComposeUiTest.closedField
        get() = onNodeWithText(words(Res.string.tab_search_chats))

    private val ComposeUiTest.close
        get() = onNodeWithContentDescription(words(Res.string.search_close_to_tab, words(Res.string.tab_chats)))

    /** A tab of the bar that is never the open one: the open tab's page carries the tab's name too. */
    private val ComposeUiTest.settingsTab
        get() = onNodeWithContentDescription(words(Res.string.tab_settings))

    private val ComposeUiTest.create
        get() = onNodeWithContentDescription(words(Res.string.home_create))

    private fun ComposeUiTest.show(
        state: PreviewChatsComponent.State = PreviewChatsComponent.State.Normal,
        fontScale: Float = 1f,
    ): Tabs {
        val tabs = Tabs(state)
        mainClock.autoAdvance = false
        setContent {
            CompositionLocalProvider(LocalDensity provides Density(1f, fontScale)) {
                AppTheme(darkTheme = false) { MainTabContent(tabs) }
            }
        }
        settle()
        return tabs
    }

    private fun ComposeUiTest.settle() = repeat(120) { mainClock.advanceTimeByFrame() }

    @Test
    fun theFieldAndTheCreateButtonFillTheRowOverTheTabs() =
        runSkikoComposeUiTest(size = PHONE) {
            show()

            val field = closedField.bounds
            assertTrue(field.bottom <= settingsTab.bounds.top, "field $field, tab ${settingsTab.bounds}")
            assertEquals(
                Rect(PHONE.width - 64f, field.center.y - 24f, PHONE.width - 16f, field.center.y + 24f),
                create.bounds,
            )
            assertTrue(abs(create.bounds.left - 8f - field.right) <= 1f, "field at $field")
            // The four tabs are 296 dp wide in the middle, with the last one 4 dp from the group's edge.
            assertTrue(abs(settingsTab.bounds.right + 4f - (PHONE.width / 2 + 148f)) <= 1f, "tab ${settingsTab.bounds}")
        }

    @Test
    fun outboxHasNoFieldAndTheTabsStayWhereTheyAre() =
        runSkikoComposeUiTest(size = PHONE) {
            val tabs = show()
            val place = settingsTab.bounds

            tabs.openOutbox()
            settle()

            onAllNodesWithText(words(Res.string.tab_search_chats)).assertCountEquals(0)
            create.assertDoesNotExist()
            assertEquals(place, settingsTab.bounds)

            tabs.openChats()
            settle()
            create.assertIsDisplayed()
        }

    /** Elsewhere the field has the whole row. */
    @Test
    fun theCreateButtonIsAwayWhileChatsAreSelectedAndWhileTheWipeCountsDown() {
        for (state in
            listOf(
                PreviewChatsComponent.State.Select,
                PreviewChatsComponent.State.WipeCountdown,
            )) runSkikoComposeUiTest(size = PHONE) {
            show(state)
            create.assertDoesNotExist()
            assertTrue(abs(closedField.bounds.right - (PHONE.width - 16f)) <= 1f, "$state: ${closedField.bounds}")
        }
    }

    @Test
    fun withLargeTextTheRowStaysOnTheScreenAndTheButtonKeepsItsSize() =
        runSkikoComposeUiTest(size = Size(320f, 568f)) {
            show(fontScale = 2f)
            assertEquals(48f, create.bounds.width)
            assertEquals(304f, create.bounds.right)
            assertTrue(closedField.bounds.right <= create.bounds.left, "${closedField.bounds}")
        }

    /** It leaves before the field takes its place, and comes back once the field gave that place back. */
    @Test
    fun theCreateButtonLeavesAtOnceAndComesBackAfterTheField() =
        runSkikoComposeUiTest(size = PHONE) {
            show()
            closedField.performClick()
            repeat(14) { mainClock.advanceTimeByFrame() }
            create.assertDoesNotExist()

            settle()
            close.performClick()
            repeat(10) { mainClock.advanceTimeByFrame() }
            create.assertDoesNotExist()
            settle()
            create.assertIsDisplayed()
        }

    /**
     * The field comes down beside the Close circle. The title is not there, and with it the wipe that starts from it.
     */
    @Test
    fun aTapOpensSearchInTheTabsRowAndCloseTakesItBack() =
        runSkikoComposeUiTest(size = PHONE) {
            show()
            val row = settingsTab.bounds

            closedField.performClick()
            settle()

            val field = onNode(hasSetTextAction())
            field.assertIsFocused()
            assertTrue(close.bounds.right < field.bounds.left, "${close.bounds} and ${field.bounds}")
            assertTrue(field.bounds.center.y in row.top..row.bottom, "field ${field.bounds}, row $row")
            onAllNodesWithContentDescription(words(Res.string.home_title_label)).assertCountEquals(0)
            onAllNodesWithContentDescription(words(Res.string.tab_settings)).assertCountEquals(0)

            close.performClick()
            settle()

            closedField.assertExists()
            onNodeWithContentDescription(words(Res.string.home_title_label)).assertExists()
            assertEquals(row, settingsTab.bounds)
        }

    @Test
    fun theFieldHidesAndShowsTogetherWithTheTabs() =
        runSkikoComposeUiTest(size = SHORT) {
            show()
            val field = closedField.bounds
            val tab = settingsTab.bounds

            onRoot().performTouchInput { swipeUp() }
            settle()
            assertTrue(closedField.isBelowTheScreen(), "field ${closedField.position}")
            assertTrue(settingsTab.isBelowTheScreen(), "tab ${settingsTab.position}")

            onRoot().performTouchInput { swipeDown() }
            settle()
            assertEquals(field, closedField.bounds)
            assertEquals(tab, settingsTab.bounds)
        }

    /** The list may still fly when another tab opens and closes again. The field comes back with the tabs. */
    @Test
    fun aFastFlingAndATripToAnotherTabLeaveTheFieldInItsPlace() =
        runSkikoComposeUiTest(size = SHORT) {
            val tabs = show()
            val field = closedField.bounds

            onRoot().performTouchInput { swipeUp(durationMillis = 40) }
            repeat(6) { mainClock.advanceTimeByFrame() }
            tabs.openOutbox()
            repeat(6) { mainClock.advanceTimeByFrame() }
            tabs.openChats()
            settle()

            assertEquals(field, closedField.bounds)
        }

    /** Where the node is, also outside the window, where its bounds are empty. */
    private val SemanticsNodeInteraction.position
        get() = fetchSemanticsNode().positionInRoot

    private fun SemanticsNodeInteraction.isBelowTheScreen() = position.y >= SHORT.height

    /** Chats with a search, and an empty Outbox without one. */
    private class Tabs(state: PreviewChatsComponent.State) : TabComponent {
        private val chats = Chats(state)
        private val chatsStack =
            ChildStack<Any, TabComponent.MainChild>(Child.Created("chats", TabComponent.MainChild.ChatsChild(chats)))

        override val childStack = MutableValue(chatsStack)
        override val barSearch = MutableValue(TabComponent.BarSearch(chats.search))
        override val model = MutableValue(TabComponent.Model(outboxFailed = 0))

        override fun openChats() {
            childStack.value = chatsStack
            barSearch.value = TabComponent.BarSearch(chats.search)
        }

        override fun openOutbox() {
            childStack.value =
                ChildStack(
                    Child.Created("outbox", TabComponent.MainChild.OutboxChild(PreviewOutboxComponent())),
                )
            barSearch.value = TabComponent.BarSearch(search = null)
        }

        override fun openPeople() = Unit

        override fun openSettings() = Unit

        override fun openChat(id: ChatId, invited: Boolean) = Unit

        override fun openRecorder(id: ChatId) = Unit

        override fun setPanelsMode(mode: ChildPanelsMode) = Unit
    }

    private class Chats(state: PreviewChatsComponent.State) : ChatsPanelComponent {
        override val panels =
            MutableValue(
                ChildPanels<Any, ChatsComponent, Any, ChatsPanelComponent.Details, Any, ChatsPanelComponent.Extra>(
                    main = Child.Created("list", PreviewChatsComponent(state)),
                ),
            )
        override val search = LiveSearch()
        override val backHandler: BackHandler = BackDispatcher()

        override fun setMode(mode: ChildPanelsMode) = Unit

        override fun onBackClicked() = Unit

        override fun openChat(id: ChatId, invited: Boolean) = Unit

        override fun openRecorder(id: ChatId) = Unit

        override fun openSearch(id: ChatId) = Unit

        override fun openProfile(chat: ChatId) = Unit

        override fun openArchived() = Unit

        override val dialogSlot = MutableValue(ChildSlot<Any, LeaveGroupComponent>())
        override val invitationSlot = MutableValue(ChildSlot<Any, InvitationComponent>())
    }

    /** Opens and closes. */
    private class LiveSearch : SearchComponent by PreviewSearchComponent() {
        override val model = MutableValue(PreviewSearchComponent.closed())

        override fun onOpen() {
            model.value = PreviewSearchComponent.empty()
        }

        override fun onCloseClicked() {
            model.value = PreviewSearchComponent.closed()
        }
    }

    private companion object {
        val PHONE = Size(412f, 892f)

        /** Lower than its list, which therefore scrolls. */
        val SHORT = Size(400f, 500f)
    }
}
