package com.yet1other.bit.ui.screens.chat.main

import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.v2.runComposeUiTest
import com.arkivanov.decompose.value.MutableValue
import com.arkivanov.decompose.value.Value
import com.arkivanov.decompose.value.update
import com.yet1other.bit.domain.chat.model.MessageKey
import com.yet1other.bit.feature.chat.main.ChatComponent
import com.yet1other.bit.feature.chat.main.ChatComponent.Item
import com.yet1other.bit.feature.chat.main.ChatComponent.Model
import com.yet1other.bit.feature.chat.main.PreviewChatComponent
import com.yet1other.bit.resources.AppTheme
import com.yet1other.bit.ui.screens.chat.component.TYPING_BUBBLE_TAG
import kotlin.test.Test
import kotlin.test.assertTrue

/** A reaction chip under the last message never lies over the typing bubble, in no frame. */
@OptIn(ExperimentalTestApi::class)
class TypingOverlapTest {

    private class Chat(first: Model) : ChatComponent by PreviewChatComponent() {
        val models = MutableValue(first)
        override val model: Value<Model> = models
    }

    private val items: List<Item> =
        (0..20).map { n ->
            Item.Message(
                MessageKey("m$n"),
                mine = false,
                ChatComponent.Body.Text("message $n."),
                "14:00",
                status = null,
                reactions =
                    ChatComponent.Reactions(
                            listOf(ChatComponent.ReactionChip("❤️", 1, mine = true, pending = false)),
                            more = 0,
                        )
                        .takeIf { n == 20 },
            )
        }

    private fun model(typing: Boolean) =
        PreviewChatComponent().model.value.copy(items = items, place = null, hasNewer = false, typing = typing)

    /** Frame by frame from the moment the peer starts to type: the chip ends where the bubble begins, or above. */
    private fun chipStaysClear(reduceMotion: Boolean) = runComposeUiTest {
        val chat = Chat(model(typing = false))
        setContent { AppTheme(darkTheme = false, reduceMotion = reduceMotion) { ChatContent(chat) } }
        waitForIdle()
        mainClock.autoAdvance = false

        chat.models.update { model(typing = true) }
        repeat(FRAMES) { frame ->
            mainClock.advanceTimeByFrame()
            assertClear(frame)
        }
    }

    private fun ComposeUiTest.assertClear(frame: Int) {
        val chip = onNodeWithContentDescription("Your reaction", substring = true).getUnclippedBoundsInRoot()
        val bubble = onNodeWithTag(TYPING_BUBBLE_TAG).getUnclippedBoundsInRoot()
        assertTrue(chip.bottom <= bubble.top, "frame $frame: chip ends at ${chip.bottom}, bubble at ${bubble.top}")
    }

    @Test fun theBubbleComesUpUnderTheReaction() = chipStaysClear(reduceMotion = false)

    @Test fun withReducedMotionToo() = chipStaysClear(reduceMotion = true)
}

private const val FRAMES = 60
