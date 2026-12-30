package com.yet1other.bit.ui.screens.chat.main

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import com.arkivanov.decompose.value.MutableValue
import com.arkivanov.decompose.value.Value
import com.arkivanov.decompose.value.update
import com.yet1other.bit.domain.chat.model.MessageKey
import com.yet1other.bit.feature.chat.DayLabel
import com.yet1other.bit.feature.chat.main.ChatComponent
import com.yet1other.bit.feature.chat.main.ChatComponent.Item
import com.yet1other.bit.feature.chat.main.ChatComponent.ListPlace
import com.yet1other.bit.feature.chat.main.ChatComponent.Model
import com.yet1other.bit.feature.chat.main.PreviewChatComponent
import com.yet1other.bit.resources.AppTheme
import com.yet1other.bit.resources.Res
import com.yet1other.bit.resources.chat_new_messages
import com.yet1other.bit.resources.chat_scroll_latest
import com.yet1other.bit.resources.chat_scroll_latest_new
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.getPluralString
import org.jetbrains.compose.resources.getString

/** Where the list stands: at the place the component gave, and nowhere else by itself (work order 3, B1 to B5). */
@OptIn(ExperimentalTestApi::class)
class ChatPlaceUiTest {

    private val placed = mutableListOf<Int>()
    private val shown = mutableListOf<Pair<Int, Int>>()
    private val stands = mutableListOf<Pair<String?, Int>>()
    private var downs = 0

    /**
     * Messages of the peer by number; the component of the test only gives models and writes down what the list tells
     * it.
     */
    private inner class Chat(first: Model) : ChatComponent by PreviewChatComponent() {
        val models = MutableValue(first)
        override val model: Value<Model> = models

        override fun onListPlaced(move: Int) {
            placed += move
            models.update { if (it.place?.move == move) it.copy(place = null) else it }
        }

        override fun onRowsShown(oldest: String, newest: String) {
            shown += number(oldest) to number(newest)
        }

        override fun onListStands(item: String?, below: Int) {
            stands += item to below
        }

        override fun onDownClicked() {
            downs++
        }
    }

    private fun number(id: String) = id.removePrefix("m").toInt()

    private fun items(numbers: IntRange, unreadFrom: Int? = null): List<Item> = buildList {
        add(Item.Day(DayLabel.Today))
        for (n in numbers) {
            if (n == unreadFrom) add(Item.NewMessages(numbers.last - n + 1))
            add(
                Item.Message(
                    MessageKey("m$n"),
                    mine = false,
                    ChatComponent.Body.Text("message $n."),
                    "14:00",
                    status = null,
                ),
            )
        }
    }

    private fun model(
        items: List<Item>,
        place: ListPlace? = ListPlace(0, null),
        hasNewer: Boolean = false,
        unread: Int = 0,
    ) = PreviewChatComponent().model.value.copy(items = items, place = place, hasNewer = hasNewer, unreadBelow = unread)

    private fun ComposeUiTest.show(model: Model, direction: LayoutDirection = LayoutDirection.Ltr): Chat {
        val chat = Chat(model)
        setContent {
            CompositionLocalProvider(LocalLayoutDirection provides direction) {
                AppTheme(darkTheme = false, reduceMotion = true) { ChatContent(chat) }
            }
        }
        waitForIdle()
        return chat
    }

    private fun ComposeUiTest.message(n: Int) = onNodeWithContentDescription("message $n.", substring = true)

    private fun ComposeUiTest.top(n: Int): Dp = message(n).getUnclippedBoundsInRoot().top

    private fun line(count: Int) = runBlocking { getPluralString(Res.plurals.chat_new_messages, count, count) }

    private fun ComposeUiTest.opensAtTheLine(direction: LayoutDirection) {
        val chat = show(model(items(0..99, unreadFrom = 40), ListPlace(0, "new"), unread = 60), direction)

        onNodeWithText(line(60)).assertIsDisplayed()
        val height = onRoot().getUnclippedBoundsInRoot().height
        assertTrue(onNodeWithText(line(60)).getUnclippedBoundsInRoot().top < height / 3, "near the top")
        message(40).assertIsDisplayed()
        onAllNodesWithContentDescription("message 99.", substring = true).assertCountEquals(0)
        assertEquals(listOf(0), placed)
        assertEquals(1, shown.size, "told once, when the list stood in its place")
        assertTrue(shown.single().second in 41..70)
        assertEquals(null, chat.models.value.place)
        onNodeWithContentDescription(runBlocking { getPluralString(Res.plurals.chat_scroll_latest_new, 60, 60) })
            .performClick()
        assertEquals(1, downs)
    }

    @Test fun moreUnreadThanAScreenOpenAtTheLine() = runComposeUiTest { opensAtTheLine(LayoutDirection.Ltr) }

    @Test fun rightToLeftItIsTheSame() = runComposeUiTest { opensAtTheLine(LayoutDirection.Rtl) }

    @Test
    fun oneUnreadShowsTheEndOfTheChat() = runComposeUiTest {
        show(model(items(0..99, unreadFrom = 99), ListPlace(0, "new")))

        message(99).assertIsDisplayed()
        onNodeWithText(line(1)).assertIsDisplayed()
        onAllNodesWithContentDescription(runBlocking { getString(Res.string.chat_scroll_latest) }).assertCountEquals(0)
    }

    @Test
    fun rowsAddedOrCutAtTheEdgesDoNotMoveTheList() = runComposeUiTest {
        val chat = show(model(items(0..99, unreadFrom = 40), ListPlace(0, "new"), hasNewer = true))
        val before = top(42)

        chat.models.update { it.copy(items = items(-40..139, unreadFrom = 40)) }
        waitForIdle()
        assertTrue(abs((top(42) - before).value) < 1f, "more at both ends")

        chat.models.update { it.copy(items = items(20..100, unreadFrom = 40)) }
        waitForIdle()
        assertTrue(abs((top(42) - before).value) < 1f, "less at both ends")
        assertEquals(listOf(0), placed)
    }

    @Test
    fun aNewMessageIsFollowedOnlyFromTheEnd() = runComposeUiTest {
        val chat = show(model(items(0..99)))
        message(99).assertIsDisplayed()

        chat.models.update { it.copy(items = items(0..102)) }
        waitForIdle()
        message(102).assertIsDisplayed()

        onNode(hasScrollToIndexAction()).performTouchInput { swipeDown() }
        waitForIdle()
        val newest = shown.last().second
        chat.models.update { it.copy(items = items(0..103)) }
        waitForIdle()
        assertTrue(newest < 102)
        assertEquals(newest, shown.last().second)
        onNodeWithContentDescription(runBlocking { getString(Res.string.chat_scroll_latest) }).assertExists()
    }

    /** What is loaded after the window is no new message. */
    @Test
    fun rowsLoadedAtTheEndAreNotFollowed() = runComposeUiTest {
        val chat = show(model(items(0..99), hasNewer = true))
        val before = top(99)

        chat.models.update { it.copy(items = items(0..139), hasNewer = false) }
        waitForIdle()

        message(99).assertIsDisplayed()
        assertTrue(shown.all { it.second <= 99 }, "the list never went on by itself: $shown")
        assertEquals(before, top(99))
    }

    @Test
    fun aPlaceInTheMiddleIsShownAndTheEndAgain() = runComposeUiTest {
        val chat = show(model(items(0..99)))

        chat.models.update { it.copy(place = ListPlace(1, "m10")) }
        waitForIdle()
        message(10).assertIsDisplayed()
        assertTrue(top(10) > 56.dp, "not under the top bar")

        chat.models.update { it.copy(place = ListPlace(2, "m11")) }
        val before = top(11)
        waitForIdle()
        assertEquals(before, top(11), "whole on the screen already")

        chat.models.update { it.copy(place = ListPlace(3, null)) }
        waitForIdle()
        message(99).assertIsDisplayed()

        chat.models.update { it.copy(place = ListPlace(4, "gone")) }
        waitForIdle()
        assertEquals(
            listOf(0, 1, 2, 3, 4),
            placed,
            "an item that is not there is told as well: the chat must not wait for it",
        )
    }

    @Test
    fun aNearPlaceIsScrolledTo() = runComposeUiTest {
        val chat = Chat(model(items(0..99)))
        setContent { AppTheme(darkTheme = false, reduceMotion = false) { ChatContent(chat) } }
        waitForIdle()

        chat.models.update { it.copy(place = ListPlace(1, "m80")) }
        waitForIdle()

        message(80).assertIsDisplayed()
        assertEquals(listOf(0, 1), placed)
    }

    /** The message it was on its way to is deleted, and the place moves to the next one: the list is not there yet. */
    @Test
    fun aPlaceThatChangesOnTheWayIsToldOnlyOnceTheListIsThere() = runComposeUiTest {
        val chat = Chat(model(items(0..99)))
        setContent { AppTheme(darkTheme = false, reduceMotion = false) { ChatContent(chat) } }
        waitForIdle()
        mainClock.autoAdvance = false

        chat.models.update { it.copy(place = ListPlace(1, "m80")) }
        repeat(3) { mainClock.advanceTimeByFrame() }
        chat.models.update {
            it.copy(items = it.items.filter { item -> item.id != "m80" }, place = ListPlace(1, "m81"))
        }
        repeat(3) { mainClock.advanceTimeByFrame() }
        assertEquals(listOf(0), placed, "still on the way")

        mainClock.autoAdvance = true
        waitForIdle()
        assertEquals(listOf(0, 1), placed)
        message(81).assertIsDisplayed()
    }

    /** What the list says when it is left is where it stands when it opens again. */
    @Test
    fun theListOpensWhereItWasLeft() {
        var before = 0.dp
        var left = 0
        runComposeUiTest {
            show(model(items(0..99)))
            assertEquals(null to 0, stands.last(), "at the end")
            onNode(hasScrollToIndexAction()).performTouchInput { swipeDown() }
            waitForIdle()
            left = number(stands.last().first!!)
            assertTrue(left < 99)
            before = top(left)
        }
        val (item, below) = stands.last()
        for (numbers in listOf(0..99, 0..140)) runComposeUiTest {
            show(model(items(numbers), ListPlace(1, item, below)))
            assertTrue(abs((top(left) - before).value) <= 1f, "$item at ${top(left)}, was at $before")
            assertTrue(1 in placed)
            assertEquals(item, stands.last().first)
        }
    }

    /** The profile covers the chat, and messages come meanwhile. */
    @Test
    fun aCoveredListStaysAtItsRow() = runComposeUiTest {
        val chat = Chat(model(items(0..99)))
        var covered by mutableStateOf(false)
        setContent {
            AppTheme(darkTheme = false, reduceMotion = true) {
                val pages = rememberSaveableStateHolder()
                if (!covered) pages.SaveableStateProvider("chat") { ChatContent(chat) }
            }
        }
        waitForIdle()
        onNode(hasScrollToIndexAction()).performTouchInput { swipeDown() }
        waitForIdle()
        val row = shown.last().second
        val before = top(row)

        covered = true
        waitForIdle()
        chat.models.update { it.copy(items = items(0..107)) }
        covered = false
        waitForIdle()
        assertTrue(abs((top(row) - before).value) <= 1f, "$row at ${top(row)}, was at $before")

        chat.models.update { it.copy(place = ListPlace(1, null)) }
        waitForIdle()
        covered = true
        waitForIdle()
        chat.models.update { it.copy(items = items(0..110)) }
        covered = false
        waitForIdle()
        message(110).assertIsDisplayed()
    }
}
