package com.yet1other.bit.ui.screens.chat

import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.arkivanov.decompose.extensions.compose.stack.animation.predictiveback.PredictiveBackGestureOverlay
import com.arkivanov.essenty.backhandler.BackCallback
import com.arkivanov.essenty.backhandler.BackDispatcher
import com.yet1other.bit.domain.chat.model.MessageKey
import com.yet1other.bit.domain.peer.model.Avatar
import com.yet1other.bit.domain.peer.model.PeerId
import com.yet1other.bit.domain.peer.model.PeerName
import com.yet1other.bit.feature.chat.main.ChatComponent.Author
import com.yet1other.bit.feature.chat.main.ChatComponent.Body
import com.yet1other.bit.feature.chat.main.ChatComponent.Item
import com.yet1other.bit.resources.AppTheme
import com.yet1other.bit.resources.Res
import com.yet1other.bit.resources.chat_action_reply
import com.yet1other.bit.ui.screens.chat.component.MessageRow
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.getString

/** B6: a swipe to the left replies, whatever the reading direction, and a swipe to the right stays free. */
@OptIn(ExperimentalTestApi::class)
class SwipeToReplyTest {

    private var replies = 0
    private val ticks = mutableListOf<HapticFeedbackType>()

    /** What the row left to its parent. */
    private var parentMoved = 0f
    private var backs = 0

    private fun ComposeUiTest.show(direction: LayoutDirection, mine: Boolean, author: Author? = null) {
        val haptics =
            object : HapticFeedback {
                override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) {
                    ticks += hapticFeedbackType
                }
            }
        val back = BackDispatcher().apply { register(BackCallback { backs++ }) }
        setContent {
            AppTheme(darkTheme = false, reduceMotion = true) {
                CompositionLocalProvider(
                    LocalDensity provides Density(1f),
                    LocalLayoutDirection provides direction,
                    LocalHapticFeedback provides haptics,
                ) {
                    PredictiveBackGestureOverlay(
                        back,
                        backIcon = null,
                        endEdgeEnabled = false,
                        modifier = Modifier.requiredSize(360.dp, 200.dp),
                    ) {
                        Box(
                            Modifier.draggable(rememberDraggableState { parentMoved += it }, Orientation.Horizontal)
                                .testTag("row"),
                        ) {
                            MessageRow(
                                message =
                                    Item.Message(
                                        MessageKey("m"),
                                        mine,
                                        Body.Text("Water at the gate"),
                                        "14:02",
                                        status = null,
                                        author = author,
                                    ),
                                peerName = "Sam",
                                canReply = true,
                                selecting = false,
                                onClick = { _, _ -> },
                                onLongPress = {},
                                onReply = { replies++ },
                                onQuoteClick = {},
                                onReactionClick = {},
                                onMoreReactionsClick = {},
                                onSendAgainClick = {},
                            )
                        }
                    }
                }
            }
        }
        waitForIdle()
    }

    private fun ComposeUiTest.drag(fromX: Float, by: Float) {
        onNodeWithTag("row").performTouchInput {
            swipe(Offset(fromX, centerY), Offset(fromX + by, centerY), durationMillis = 200)
        }
        waitForIdle()
    }

    private fun check(direction: LayoutDirection, mine: Boolean, author: Author? = null) = runComposeUiTest {
        show(direction, mine, author)

        drag(200f, by = 120f)
        assertEquals(0, replies, "to the right: not a reply")
        assertTrue(parentMoved > 0f, "to the right: free for others")

        parentMoved = 0f
        drag(200f, by = -50f)
        assertEquals(0, replies, "too short")
        assertEquals(emptyList(), ticks)

        drag(200f, by = -120f)
        assertEquals(1, replies)
        assertEquals(listOf(HapticFeedbackType.GestureThresholdActivate), ticks)
        assertEquals(0f, parentMoved, "to the left: the row's own")
        assertEquals(0, backs)
    }

    @Test fun aPeersMessage() = check(LayoutDirection.Ltr, mine = false)

    @Test fun yourMessage() = check(LayoutDirection.Ltr, mine = true)

    @Test fun withTheAvatarBesideTheBubble() = check(LayoutDirection.Ltr, mine = false, author = AUTHOR)

    @Test fun rightToLeftIsAlsoToTheLeft() = check(LayoutDirection.Rtl, mine = false, author = AUTHOR)

    @Test
    fun aSwipeThatComesBackDoesNotReply() = runComposeUiTest {
        show(LayoutDirection.Ltr, mine = false)
        onNodeWithTag("row").performTouchInput {
            down(Offset(300f, centerY))
            repeat(12) { moveBy(Offset(-10f, 0f)) }
            repeat(12) { moveBy(Offset(10f, 0f)) }
            up()
        }
        waitForIdle()
        assertEquals(0, replies)
        assertEquals(1, ticks.size)
    }

    /** The two meet only in a right-to-left language, whose back gesture starts at the right edge: there back wins. */
    @Test
    fun atTheEdgeTheBackGestureWins() {
        for ((direction, from, by) in
            listOf(
                Triple(LayoutDirection.Ltr, 4f, 200f),
                Triple(LayoutDirection.Rtl, 356f, -200f),
            )) runComposeUiTest {
            backs = 0
            show(direction, mine = false)
            onRoot().performTouchInput { swipe(Offset(from, 30f), Offset(from + by, 30f), durationMillis = 200) }
            waitForIdle()
            assertEquals(1, backs, "$direction")
            assertEquals(0, replies, "$direction")
        }
    }

    @Test
    fun screenReadersHaveReplyAsAnAction() = runComposeUiTest {
        show(LayoutDirection.Ltr, mine = false)
        val bubble = onNode(hasContentDescription("Water at the gate", substring = true)).fetchSemanticsNode()
        val reply = runBlocking { getString(Res.string.chat_action_reply) }
        runOnIdle { bubble.config[SemanticsActions.CustomActions].single { it.label == reply }.action() }
        assertEquals(1, replies)
    }

    private companion object {
        val AUTHOR = Author(PeerId(5), PeerName("Alex", "B71C"), "A", Avatar.Letter(2), verified = false)
    }
}
