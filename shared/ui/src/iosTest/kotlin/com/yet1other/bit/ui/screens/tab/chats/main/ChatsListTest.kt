package com.yet1other.bit.ui.screens.tab.chats.main

import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.runSkikoComposeUiTest
import androidx.compose.ui.test.swipeUp
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.feature.tab.chats.main.ChatsComponent
import com.yet1other.bit.feature.tab.chats.main.PreviewChatsComponent
import com.yet1other.bit.feature.tab.chats.main.PreviewChatsComponent.State
import com.yet1other.bit.resources.AppTheme
import com.yet1other.bit.resources.Res
import com.yet1other.bit.resources.home_chip_bluetooth_off
import com.yet1other.bit.resources.home_chip_in_area
import com.yet1other.bit.resources.home_live_area_bluetooth_off
import com.yet1other.bit.resources.home_live_area_label
import com.yet1other.bit.resources.home_live_area_label_state
import com.yet1other.bit.resources.home_live_area_nobody
import com.yet1other.bit.resources.home_row_pinned
import com.yet1other.bit.resources.home_title_label
import com.yet1other.bit.resources.live_nickname_fingerprint
import com.yet1other.bit.resources.saved_title
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.PluralStringResource
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getPluralString
import org.jetbrains.compose.resources.getString

/** The Chats list (W4): the title and the network chip on top, the Live area first, then one flat list. */
@OptIn(ExperimentalTestApi::class)
class ChatsListTest {

    private fun words(resource: StringResource, vararg args: Any): String = runBlocking { getString(resource, *args) }

    private fun words(resource: PluralStringResource, count: Int): String = runBlocking {
        getPluralString(resource, count, count)
    }

    private fun ComposeUiTest.show(state: State): PreviewChatsComponent {
        val chats = PreviewChatsComponent(state)
        setContent { AppTheme(darkTheme = false) { ChatsContent(chats) } }
        waitForIdle()
        return chats
    }

    private val SemanticsNodeInteraction.bounds: Rect
        get() = fetchSemanticsNode().boundsInRoot

    private val ComposeUiTest.title
        get() = onNodeWithContentDescription(words(Res.string.home_title_label))

    private fun ComposeUiTest.row(part: String) = onNodeWithContentDescription(part, substring = true)

    @Test
    fun theTitleIsAtTheLeftAndTheNetworkChipAtTheRight() =
        runSkikoComposeUiTest(size = PHONE) {
            val chats = show(State.Normal)

            val chip = onNodeWithContentDescription(words(Res.plurals.home_chip_in_area, 12))
            assertTrue(title.bounds.left < PHONE.width / 4, "title at ${title.bounds}")
            assertTrue(chip.bounds.right > PHONE.width - 32, "chip at ${chip.bounds}")
            assertTrue(title.bounds.right <= chip.bounds.left, "${title.bounds} and ${chip.bounds}")

            chip.performClick()
            assertIs<ChatsComponent.Sheet.Network>(chats.sheetSlot.value.child?.instance)
        }

    @Test
    fun theLiveAreaIsTheFirstRowAndTheChatsFollowInOneList() =
        runSkikoComposeUiTest(size = TALL) {
            show(State.Normal)

            val rows =
                listOf(
                        words(Res.plurals.home_live_area_label, 12),
                        "Mariam Beridze",
                        words(Res.string.saved_title),
                        "Camp B",
                        "Sam K.",
                        "Levan",
                        "Hike crew",
                        "Nino",
                        "Market square",
                    )
                    .map { row(it).bounds }

            assertEquals(rows.sortedBy { it.top }, rows, "from top to bottom")
            rows.zipWithNext { above, below ->
                assertEquals(above.bottom, below.top, 1f, "nothing stands between two rows")
            }
        }

    @Test
    fun pinnedRowsSayThatTheyArePinned() =
        runSkikoComposeUiTest(size = TALL) {
            show(State.Normal)

            val pinned = words(Res.string.home_row_pinned)
            row("${words(Res.string.live_nickname_fingerprint, "\u2068Mariam Beridze\u2069", "C7E1")}, $pinned")
                .assertExists()
            row("${words(Res.string.saved_title)}, $pinned").assertExists()
            onAllNodesWithContentDescription(pinned, substring = true).assertCountEquals(2)
        }

    @Test
    fun theLiveRowSaysThatNobodyIsHere() =
        runSkikoComposeUiTest(size = PHONE) {
            show(State.NoPeers)

            row(words(Res.string.home_live_area_label_state, words(Res.string.home_live_area_nobody)))
                .assertIsDisplayed()
        }

    @Test
    fun withBluetoothOffTheChipSaysSoAndTheLiveRowSaysWhatToTurnOn() =
        runSkikoComposeUiTest(size = PHONE) {
            show(State.Error)

            onNodeWithContentDescription(words(Res.string.home_chip_bluetooth_off)).assertIsDisplayed()
            row(words(Res.string.home_live_area_label_state, words(Res.string.home_live_area_bluetooth_off)))
                .assertIsDisplayed()
        }

    @Test
    fun theTopRowStaysWhereItIsWhileTheListMovesAndChanges() =
        runSkikoComposeUiTest(size = SHORT) {
            val chats = show(State.Normal)
            val place = title.bounds

            onNode(hasScrollToIndexAction()).performTouchInput { swipeUp(durationMillis = 60) }
            waitForIdle()
            assertEquals(place, title.bounds, "after a fast fling")
            row(words(Res.plurals.home_live_area_label, 12)).assertDoesNotExist()

            // The selection bar takes the row's place and gives it back.
            chats.onChatLongClicked(ChatId(4))
            waitForIdle()
            title.assertDoesNotExist()
            chats.onSelectionCancelled()
            waitForIdle()
            assertEquals(place, title.bounds, "after a selection")

            // So few chats that nothing scrolls any more.
            (1L..7L).forEach { chats.onChatAction(ChatId(it), ChatsComponent.ChatAction.Archive) }
            waitForIdle()
            assertEquals(place, title.bounds, "after the list got short")
            row(words(Res.string.saved_title)).assertIsDisplayed()
        }

    private companion object {
        val PHONE = Size(400f, 800f)
        val TALL = Size(400f, 1200f)
        val SHORT = Size(400f, 420f)
    }
}
