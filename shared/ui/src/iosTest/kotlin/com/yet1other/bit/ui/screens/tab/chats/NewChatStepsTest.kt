package com.yet1other.bit.ui.screens.tab.chats

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.runSkikoComposeUiTest
import androidx.compose.ui.unit.Density
import com.yet1other.bit.feature.groups.name.PreviewGroupNameComponent
import com.yet1other.bit.feature.groups.people.PreviewGroupPeopleComponent
import com.yet1other.bit.feature.tab.chats.sheet.newchat.NewChatComponent.Output
import com.yet1other.bit.feature.tab.chats.sheet.newchat.PreviewNewChatComponent
import com.yet1other.bit.feature.tab.chats.sheet.newchat.message.PreviewNewMessageComponent
import com.yet1other.bit.resources.AppTheme
import com.yet1other.bit.ui.screens.groups.name.GroupNameContent
import com.yet1other.bit.ui.screens.groups.people.GroupPeopleContent
import com.yet1other.bit.ui.screens.tab.chats.sheet.newchat.NewChatSteps
import com.yet1other.bit.ui.screens.tab.chats.sheet.newchat.NewMessageContent
import kotlin.test.Test
import kotlin.test.assertEquals

/** The steps inside the sheet "New message", without the window that a modal sheet is. */
@OptIn(ExperimentalTestApi::class)
class NewChatStepsTest {

    @Test
    fun eachStepIsNamedAndItsFirstButtonGoesBackOneStep() {
        val outputs = mutableListOf<Output>()
        val sheet = PreviewNewChatComponent { outputs += it }
        show({ NewChatSteps(sheet) }) {
            assertEquals("New message", title())
            onNodeWithText("New group").performClick()
            assertEquals("New group", title())
            onNodeWithText("Next").performClick()
            assertEquals("Name and avatar", title())
            onNodeWithContentDescription("Change the group avatar").performClick()
            assertEquals("Group avatar", title())
            listOf(
                    "Back without saving" to "Name and avatar",
                    "Back to people" to "New group",
                    "Back to new message" to "New message",
                )
                .forEach { (button, step) ->
                    onNodeWithContentDescription(button).performClick()
                    assertEquals(step, title())
                }
            assertEquals(emptyList(), outputs)
            onNodeWithContentDescription("Close").performClick()
            assertEquals(listOf<Output>(Output.Close), outputs)
        }
    }

    /** Where the finger is the arrow of the step that leaves, and then the one of the step that comes. */
    @Test
    fun aDoubleTapOnTheArrowGoesOneStep() =
        show({ NewChatSteps(PreviewNewChatComponent()) }) {
            onNodeWithText("New group").performClick()
            onNodeWithText("Next").performClick()
            assertEquals("Name and avatar", title())
            val arrow = onNodeWithContentDescription("Back to people").fetchSemanticsNode().boundsInRoot.center
            mainClock.autoAdvance = false
            repeat(2) {
                onRoot().performTouchInput { click(arrow) }
                mainClock.advanceTimeBy(96)
            }
            mainClock.autoAdvance = true
            assertEquals("New group", title())
        }

    @Test
    fun theCameraIsOneStepAwayAndBackLeadsToThePeople() =
        show({ NewChatSteps(PreviewNewChatComponent()) }) {
            onNodeWithText("Scan QR code").performClick()
            assertEquals("Scan QR code", title())
            onNodeWithContentDescription("Back to new message").performClick()
            assertEquals("New message", title())
            onNodeWithText("Verify a friend and start a chat").assertExists()
        }

    @Test
    fun nextWaitsForSomebodyAndAnOlderAppCannotBeChosen() =
        show({ GroupPeopleContent(PreviewGroupPeopleComponent()) }) {
            onNodeWithText("Next").assertIsNotEnabled()
            onNodeWithText("Choose one person or more").assertIsDisplayed()
            onNode(hasScrollToNodeAction()).performScrollToNode(hasContentDescription("Giorgi", substring = true))
            onNode(isToggleable() and hasContentDescription("Giorgi", substring = true)).assertIsNotEnabled()
            onNodeWithContentDescription("Needs a newer version of the app", substring = true, useUnmergedTree = true)
                .assertExists()
            onNode(hasScrollToNodeAction()).performScrollToNode(hasContentDescription("Sam", substring = true))

            onNode(isToggleable() and hasContentDescription("Sam", substring = true)).performClick()
            onNodeWithText("Next").assertIsEnabled()
            onNodeWithText("1 of 49").assertIsDisplayed()
            onNodeWithContentDescription("Remove", substring = true).performClick()
            onNodeWithText("0 of 49").assertIsDisplayed()
            onNodeWithText("Next").assertIsNotEnabled()
        }

    /** Twice the text on a small phone: the button under the steps stays, and the last person can be reached. */
    @Test
    fun largeTextKeepsTheButtonAndReachesTheLastPerson() {
        show({ GroupPeopleContent(PreviewGroupPeopleComponent(chosen = 3)) }, fontScale = 2f) {
            onNodeWithText("Next").assertIsDisplayed()
            onNode(hasScrollToNodeAction() and !hasContentDescription("Chosen people"))
                .performScrollToNode(hasContentDescription("Giorgi", substring = true))
        }
        show({ GroupNameContent(PreviewGroupNameComponent()) }, fontScale = 2f) {
            onNodeWithText("Create group").assertIsDisplayed()
            onNodeWithText("End-to-end encrypted", substring = true).performScrollTo().assertIsDisplayed()
        }
        show({ NewMessageContent(PreviewNewMessageComponent()) }, fontScale = 2f) {
            onNode(hasScrollToNodeAction()).performScrollToNode(hasContentDescription("Nino", substring = true))
        }
    }

    @Test
    fun createWithoutANameSaysWhatIsMissing() =
        show({ GroupNameContent(PreviewGroupNameComponent(name = "")) }) {
            onNodeWithText("Create group").assertIsEnabled().performClick()
            onNodeWithText("Write a name first").assertIsDisplayed()
        }

    private fun ComposeUiTest.title(): String? {
        waitForIdle()
        return onNode(SemanticsMatcher.keyIsDefined(SemanticsProperties.PaneTitle))
            .fetchSemanticsNode()
            .config
            .getOrNull(SemanticsProperties.PaneTitle)
    }

    private fun show(content: @Composable () -> Unit, fontScale: Float = 1f, test: ComposeUiTest.() -> Unit) =
        runSkikoComposeUiTest(size = Size(375f, 667f)) {
            setContent {
                CompositionLocalProvider(LocalDensity provides Density(1f, fontScale)) {
                    AppTheme(darkTheme = false, content = content)
                }
            }
            test()
        }
}
