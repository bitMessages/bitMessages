package com.yet1other.bit.ui.screens.tab

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.runSkikoComposeUiTest
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.yet1other.bit.feature.tab.chats.main.PreviewChatsComponent
import com.yet1other.bit.feature.tab.chats.page.archive.PreviewArchiveComponent
import com.yet1other.bit.feature.tab.main.search.PreviewSearchComponent
import com.yet1other.bit.feature.tab.outbox.PreviewOutboxComponent
import com.yet1other.bit.feature.tab.people.PreviewPeopleComponent
import com.yet1other.bit.resources.*
import com.yet1other.bit.ui.common.FloatingBarInsets
import com.yet1other.bit.ui.common.FloatingTabBarDefaults
import com.yet1other.bit.ui.common.LocalFloatingBarInsets
import com.yet1other.bit.ui.screens.tab.chats.main.ChatsContent
import com.yet1other.bit.ui.screens.tab.chats.page.archive.ArchiveContent
import com.yet1other.bit.ui.screens.tab.main.search.SearchList
import com.yet1other.bit.ui.screens.tab.outbox.OutboxContent
import com.yet1other.bit.ui.screens.tab.people.PeopleContent
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getString

/** R5c: an empty state stands in the middle of the screen, with and without the search field over the tab bar. */
@OptIn(ExperimentalTestApi::class)
class EmptyPlaceTest {

    private fun words(resource: StringResource, vararg args: Any): String = runBlocking { getString(resource, *args) }

    private fun ComposeUiTest.show(room: Dp, fontScale: Float = 1f, content: @Composable () -> Unit) {
        setContent {
            AppTheme(darkTheme = false) {
                CompositionLocalProvider(
                    LocalFloatingBarInsets provides FloatingBarInsets(room, room),
                    LocalDensity provides Density(1f, fontScale),
                    content = content,
                )
            }
        }
        waitForIdle()
    }

    private fun ComposeUiTest.bounds(text: String) = onNodeWithText(text).fetchSemanticsNode().boundsInRoot

    /** From the top of the icon ([icon] high, over the title) to the end of the last text. */
    private fun isInTheMiddle(title: String, last: String, icon: Float, content: @Composable () -> Unit) {
        for (room in listOf(BAR, BAR_AND_FIELD)) runSkikoComposeUiTest(size = PHONE) {
            show(room, content = content)
            val middle = (bounds(title).top - icon + bounds(last).bottom) / 2
            assertTrue(abs(middle - PHONE.height / 2) <= 1f, "$title at $middle with $room")
        }
    }

    @Test
    fun peopleIsInTheMiddle() =
        isInTheMiddle(words(Res.string.people_empty_title), words(Res.string.people_empty_body), SHAPED_ICON) {
            PeopleContent(PreviewPeopleComponent(PreviewPeopleComponent.State.Empty))
        }

    @Test
    fun outboxIsInTheMiddle() =
        isInTheMiddle(words(Res.string.outbox_nothing), words(Res.string.outbox_line_empty), SHAPED_ICON) {
            OutboxContent(PreviewOutboxComponent(PreviewOutboxComponent.State.Empty))
        }

    @Test
    fun archivedIsInTheMiddleUnderItsTopRow() =
        isInTheMiddle(words(Res.string.home_archive_empty), words(Res.string.home_archive_empty), SHAPED_ICON) {
            ArchiveContent(PreviewArchiveComponent(rows = emptyList()))
        }

    @Test
    fun aSearchWithNoResultIsInTheMiddle() {
        val nothing = PreviewSearchComponent.none()
        isInTheMiddle(
            words(Res.string.search_no_results, nothing.query),
            words(Res.string.search_no_results_hint),
            BARE_ICON,
        ) {
            val below = LocalFloatingBarInsets.current.room
            SearchList(
                PreviewSearchComponent(nothing),
                PaddingValues(),
                Modifier.fillMaxSize(),
                above = 72.dp,
                below = below,
            )
        }
    }

    @Test
    fun theSearchFieldDoesNotMoveTheEmptyChats() {
        val title = words(Res.string.home_empty_title)
        val places =
            listOf(BAR, BAR_AND_FIELD).map { room ->
                lateinit var place: Any
                runSkikoComposeUiTest(size = PHONE) {
                    show(room) { ChatsContent(PreviewChatsComponent(PreviewChatsComponent.State.Empty)) }
                    place = bounds(title)
                }
                place
            }
        assertEquals(places[0], places[1])
    }

    /** Too tall for the list: its end comes out from under the bar when it is scrolled. */
    @Test
    fun onAShortScreenWithLargeTextItScrollsOutFromUnderTheField() =
        runSkikoComposeUiTest(size = SHORT) {
            show(BAR_AND_FIELD, fontScale = 2f) {
                PeopleContent(PreviewPeopleComponent(PreviewPeopleComponent.State.Empty))
            }
            val body = words(Res.string.people_empty_body)

            repeat(3) { onRoot().performTouchInput { swipeUp() } }
            waitForIdle()

            assertTrue(bounds(body).bottom <= SHORT.height - BAR_AND_FIELD.value, "body at ${bounds(body)}")
            assertTrue(bounds(body).height > 0f)
        }

    private companion object {
        val PHONE = Size(412f, 892f)
        val SHORT = Size(320f, 480f)
        val BAR = FloatingTabBarDefaults.Height + FloatingTabBarDefaults.BottomGap
        val BAR_AND_FIELD = BAR + 56.dp

        /** The icon, its padding and the gap to the title. */
        const val SHAPED_ICON = 72f + 8f + 8f
        const val BARE_ICON = 32f + 8f
    }
}
