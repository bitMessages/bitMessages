package com.yet1other.bit.ui.screens.chat.main

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.v2.runSkikoComposeUiTest
import androidx.compose.ui.unit.Density
import com.yet1other.bit.feature.chat.main.ChatComponent
import com.yet1other.bit.feature.chat.main.PreviewChatComponent
import com.yet1other.bit.feature.chat.main.PreviewChatComponent.State
import com.yet1other.bit.resources.*
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getString

/**
 * The card of an empty chat, and the wave in it (R5c).
 *
 * With the v2 test API: the first one runs a coroutine at once on the thread that resumes it, so work that comes back
 * from another dispatcher (the wave's animation is loaded off the main thread) could lay out or draw on that thread and
 * fail.
 */
@OptIn(ExperimentalTestApi::class)
class ChatEmptyTest {

    private fun words(resource: StringResource): String = runBlocking { getString(resource) }

    private val wave = words(Res.string.chat_greeting)

    private fun ComposeUiTest.show(
        state: State,
        fontScale: Float = 1f,
        reduceMotion: Boolean = true,
    ): PreviewChatComponent {
        val chat = PreviewChatComponent(state)
        setContent {
            AppTheme(darkTheme = false, reduceMotion = reduceMotion) {
                CompositionLocalProvider(LocalDensity provides Density(1f, fontScale)) { ChatContent(chat) }
            }
        }
        waitForIdle()
        return chat
    }

    @Test
    fun aTapOnTheWaveSendsItAndLeavesTheDraft() =
        runSkikoComposeUiTest(size = PHONE) {
            val chat = show(State.Empty)
            chat.onTextChanged("half a sent", edited = null)
            waitForIdle()

            onNodeWithContentDescription(wave)
                .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
                .performClick()
            waitForIdle()

            val sent = chat.model.value.items.filterIsInstance<ChatComponent.Item.Message>().single()
            assertEquals("\uD83D\uDC4B", (sent.body as ChatComponent.Body.Text).text)
            assertEquals("half a sent", chat.model.value.composer.text)
            onAllNodesWithContentDescription(wave).assertCountEquals(0)
        }

    @Test
    fun theWaveCanBeTappedWhileItMoves() =
        runSkikoComposeUiTest(size = PHONE) {
            mainClock.autoAdvance = false
            val chat = show(State.Empty, reduceMotion = false)
            repeat(10) { mainClock.advanceTimeByFrame() }

            onNodeWithContentDescription(wave).performClick()

            assertEquals(1, chat.model.value.items.filterIsInstance<ChatComponent.Item.Message>().size)
        }

    @Test
    fun savedMessagesAndTheLiveAreaHaveNoWave() {
        for ((state, hint) in
            listOf(State.SavedEmpty to Res.string.saved_empty_hint, State.LiveEmpty to Res.string.live_empty_hint)) {
            runSkikoComposeUiTest(size = PHONE) {
                show(state)
                onNodeWithText(words(hint)).assertIsDisplayed()
                onAllNodesWithContentDescription(wave).assertCountEquals(0)
            }
        }
    }

    @Test
    fun theCardIsInTheMiddleOfTheWidthAndItsWaveIsReachableOnASmallPhoneWithLargeText() {
        runSkikoComposeUiTest(size = PHONE) {
            show(State.Empty)
            val title = onNodeWithText(words(Res.string.chat_empty)).fetchSemanticsNode().boundsInRoot
            assertTrue(abs(title.center.x - PHONE.width / 2) <= 1f, "title at $title")
        }
        runSkikoComposeUiTest(size = SMALL) {
            show(State.Empty, fontScale = 2f)
            onNodeWithContentDescription(wave).performScrollTo().assertIsDisplayed()
        }
    }

    private companion object {
        val PHONE = Size(412f, 892f)
        val SMALL = Size(320f, 568f)
    }
}
