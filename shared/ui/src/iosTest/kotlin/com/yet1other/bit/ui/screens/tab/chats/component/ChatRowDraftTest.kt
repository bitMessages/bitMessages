package com.yet1other.bit.ui.screens.tab.chats.component

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.domain.chat.model.ChatKind
import com.yet1other.bit.domain.peer.model.PeerName
import com.yet1other.bit.feature.tab.chats.main.ChatsComponent
import com.yet1other.bit.resources.AppTheme
import com.yet1other.bit.resources.Res
import com.yet1other.bit.resources.chat_typing
import com.yet1other.bit.resources.home_preview_draft
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.getString

/** B7: "Draft: ..." in place of the last message. */
@OptIn(ExperimentalTestApi::class)
class ChatRowDraftTest {
    private val word = runBlocking { getString(Res.string.home_preview_draft) }

    private fun ComposeUiTest.layoutOf(text: String): TextLayoutResult =
        mutableListOf<TextLayoutResult>()
            .also {
                onNodeWithText(text, substring = true)
                    .fetchSemanticsNode()
                    .config[SemanticsActions.GetTextLayoutResult]
                    .action!!(it)
            }
            .single()

    /** The word is whole, first and in the error colour; only the draft is cut. */
    @Test
    fun aLongDraftIsCutAfterTheWordInBothDirectionsAndAtEveryTextSize() {
        val drafts =
            listOf(
                "Bring the second map to the north gate, and the power bank if it is charged by then, please",
                "\u0623\u062D\u0636\u0631 \u0627\u0644\u062E\u0631\u064A\u0637\u0629 ".repeat(12).trim(),
            )
        for (draft in drafts) for (direction in LayoutDirection.entries) for (fontScale in
            listOf(1f, 1.3f, 2f)) runComposeUiTest {
            var error = Color.Unspecified
            setContent {
                CompositionLocalProvider(
                    LocalDensity provides Density(1f, fontScale),
                    LocalLayoutDirection provides direction,
                ) {
                    AppTheme(darkTheme = false) {
                        error = MaterialTheme.colorScheme.error
                        Box(Modifier.width(ROOM.dp)) { PreviewLine(row.copy(draft = draft), showUnread = true) }
                    }
                }
            }
            waitForIdle()

            val case = "$direction at $fontScale: ${draft.take(5)}"
            val layout = layoutOf(word)
            assertTrue(layout.isLineEllipsized(layout.lineCount - 1), case)
            assertTrue(layout.size.width <= ROOM, case)
            assertEquals(0, layout.getLineForOffset(word.length), case)
            assertTrue(layout.getLineEnd(0, visibleEnd = true) > word.length, "$case: some of the draft is seen")
            val styled = layout.layoutInput.text.spanStyles.single()
            assertEquals(Triple(0, word.length, error), Triple(styled.start, styled.end, styled.item.color), case)
            onAllNodesWithText(LAST).assertCountEquals(0)
        }
    }

    @Test
    fun aScreenReaderHearsTheDraftAndTypingComesBeforeIt() {
        val typing = runBlocking { getString(Res.string.chat_typing) }
        for ((shown, spoken) in
            listOf(
                row.copy(draft = "half a text") to "$word \u2068half a text\u2069",
                row.copy(draft = "half a text", typing = true) to typing,
            )) {
            runComposeUiTest {
                setContent { AppTheme(darkTheme = false) { ChatRow(shown, onClick = {}) } }
                waitForIdle()
                onNodeWithContentDescription(spoken, substring = true).assertExists()
                onAllNodesWithContentDescription(LAST, substring = true).assertCountEquals(0)
            }
        }
    }

    /** In two panes the text still stands in the composer next to the list. */
    @Test
    fun theChatOpenInTheOtherPaneShowsItsLastMessage() = runComposeUiTest {
        setContent {
            AppTheme(darkTheme = false) { ChatRow(row.copy(draft = "half a text"), onClick = {}, highlighted = true) }
        }
        waitForIdle()
        onNodeWithContentDescription(LAST, substring = true).assertExists()
        onAllNodesWithContentDescription(word, substring = true).assertCountEquals(0)
    }

    private companion object {
        const val ROOM = 232f
        const val LAST = "On my way"
        val row =
            ChatsComponent.Row(
                id = ChatId(7),
                name = "Nino",
                initials = "N",
                colorIndex = 0,
                kind = ChatKind.Private(peerCode = "3F2A"),
                reach = ChatsComponent.Reach.Nearby,
                pinned = false,
                muted = false,
                unread = 0,
                preview =
                    ChatsComponent.Preview.Message(
                        LAST,
                        mine = true,
                        sender = null,
                        status = ChatsComponent.Status.Sent,
                    ),
                time = ChatsComponent.Time.Today("14:20"),
                peer = PeerName("Nino", "3F2A"),
            )
    }
}
