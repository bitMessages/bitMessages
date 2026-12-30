package com.yet1other.bit.ui.screens.tab.chats.component

import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.test.swipeRight
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.domain.chat.model.ChatKind
import com.yet1other.bit.feature.tab.chats.main.ChatsComponent
import com.yet1other.bit.resources.AppTheme
import com.yet1other.bit.resources.Res
import com.yet1other.bit.resources.ic_archive
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * PR #28 review, point 1: a row swiped to Archive leaves the list while its swipe springs back. When a new message
 * brings the chat back with the same key, the row must start settled and not run Archive a second time.
 */
@OptIn(ExperimentalTestApi::class)
class ChatRowSwipeTest {

    @Test
    fun aRowThatLeavesAndComesBackDoesNotRunItsSwipeAgain() = runComposeUiTest {
        var archived = 0
        var shown by mutableStateOf(true)
        setContent {
            AppTheme(darkTheme = false) {
                LazyColumn {
                    if (shown) {
                        item(key = ROW.id.value) {
                            ChatRow(
                                row = ROW,
                                onClick = {},
                                modifier = Modifier.testTag(TAG),
                                swipeRight =
                                    SwipeAction(Res.drawable.ic_archive, "Archive") {
                                        archived++
                                        shown = false
                                    },
                            )
                        }
                    }
                }
            }
        }

        onNodeWithTag(TAG).performTouchInput { swipeRight() }
        waitForIdle()
        assertEquals(1, archived)

        shown = true
        waitForIdle()
        onNodeWithTag(TAG).assertExists()
        assertEquals(1, archived)
    }

    private companion object {
        const val TAG = "row"
        val ROW =
            ChatsComponent.Row(
                id = ChatId(7),
                name = "Sam",
                initials = "S",
                colorIndex = 0,
                kind = ChatKind.Private(peerCode = "3F2A"),
                reach = ChatsComponent.Reach.OutOfRange,
                pinned = false,
                muted = false,
                unread = 0,
                preview = null,
                time = ChatsComponent.Time.Today("14:20"),
            )
    }
}
