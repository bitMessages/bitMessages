package com.yet1other.bit.ui.screens.profile.main

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertHasNoClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.runSkikoComposeUiTest
import androidx.compose.ui.unit.Density
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.feature.profile.main.PreviewProfileComponent
import com.yet1other.bit.feature.profile.main.PreviewProfileComponent.State
import com.yet1other.bit.feature.profile.main.ProfileComponent.Output
import com.yet1other.bit.resources.AppTheme
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

@OptIn(ExperimentalTestApi::class)
class ProfileContentTest {

    private val outputs = mutableListOf<Output>()

    @Test
    fun theTilesMessageMuteAndSearch() =
        show(State.NotVerified) {
            onNodeWithText("Nearby").assertExists()
            onNodeWithContentDescription("Message").performClick()
            onNodeWithContentDescription("Mute the chat").performClick()
            onNodeWithContentDescription("Unmute the chat").assertExists()
            onNodeWithContentDescription("Search in the chat").performClick()
            assertEquals(listOf(Output.OpenChat(ChatId(1)), Output.OpenSearch(ChatId(1))), outputs)
        }

    /** What is not possible is not there, rather than off. */
    @Test
    fun beforeTheChatIsReadThereIsOnlyBack() =
        show(State.Unread) {
            for (label in
                listOf("Message", "Mute the chat", "Search in the chat", "More options")) onNodeWithContentDescription(
                    label,
                )
                .assertDoesNotExist()
            onNodeWithText("Verify").assertDoesNotExist()
            onNodeWithText("Block", substring = true).assertDoesNotExist()
            onNodeWithText("End-to-end encrypted").assertDoesNotExist()
            onNodeWithText("Out of range").assertDoesNotExist()
            onNodeWithContentDescription("Back").assertIsDisplayed()
        }

    @Test
    fun verifyIsARowUntilThePersonIsVerified() {
        show(State.NotVerified) { component ->
            onNodeWithContentDescription("More options").assertDoesNotExist()
            onNodeWithText("Verify").assertHasClickAction().performClick()
            assertNotNull(component.pageSlot.value.child)
        }
        show(State.Verified) {
            onNodeWithText("Verify").assertDoesNotExist()
            onNodeWithText("Verified").assertHasNoClickAction()
            onNodeWithContentDescription("More options").assertExists()
        }
    }

    @Test
    fun aBlockedPersonCanOnlyBeReadAndUnblocked() =
        show(State.Blocked) {
            onNodeWithText("Blocked").assertExists()
            onNodeWithText("Nearby").assertDoesNotExist()
            onNodeWithText("Verify").assertDoesNotExist()
            onNodeWithContentDescription("Message").assertExists()
            onNodeWithText("Unblock", substring = true).performClick()
            onNodeWithText("Nearby").assertExists()
            onNodeWithText("Verify").assertExists()
        }

    @Test
    fun largeTextReachesEveryRow() =
        show(State.OutOfRange, fontScale = 2f) {
            onNodeWithContentDescription("Out of range, Seen 13:05").assertExists()
            val list = onNode(hasScrollToNodeAction())
            list.performScrollToNode(hasText("Verify"))
            list.performScrollToNode(hasText("Block", substring = true))
            onNodeWithText("Block", substring = true).assertIsDisplayed()
            onNodeWithContentDescription("Back").assertIsDisplayed()
        }

    private fun show(state: State, fontScale: Float = 1f, test: ComposeUiTest.(PreviewProfileComponent) -> Unit) =
        runSkikoComposeUiTest(size = Size(375f, 667f)) {
            val component = PreviewProfileComponent(state) { outputs += it }
            setContent {
                CompositionLocalProvider(LocalDensity provides Density(1f, fontScale)) {
                    AppTheme(darkTheme = false) { ProfileContent(component) }
                }
            }
            test(component)
        }
}
