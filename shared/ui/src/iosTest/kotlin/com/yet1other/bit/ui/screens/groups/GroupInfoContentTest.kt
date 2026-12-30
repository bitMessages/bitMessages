package com.yet1other.bit.ui.screens.groups

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.runSkikoComposeUiTest
import androidx.compose.ui.unit.Density
import com.yet1other.bit.feature.groups.info.GroupInfoComponent.Output
import com.yet1other.bit.feature.groups.info.PreviewGroupInfoComponent
import com.yet1other.bit.feature.groups.info.PreviewGroupInfoComponent.State
import com.yet1other.bit.resources.AppTheme
import com.yet1other.bit.ui.screens.groups.info.GroupInfoContent
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class GroupInfoContentTest {

    private val outputs = mutableListOf<Output>()

    /** What somebody else cannot do is not there, rather than off. */
    @Test
    fun onlyTheCreatorHasAddAndEdit() {
        show(State.Creator) {
            onNodeWithContentDescription("Edit name and avatar").assertExists()
            onNodeWithContentDescription("Group avatar. Change").assertExists()
            onNodeWithContentDescription("Add people").assertExists()
        }
        show(State.Member) {
            onNodeWithContentDescription("Edit name and avatar").assertDoesNotExist()
            onNodeWithContentDescription("Group avatar. Change").assertDoesNotExist()
            onNodeWithContentDescription("Add people").assertDoesNotExist()
            onNodeWithContentDescription("Mute the group").performClick()
            onNodeWithContentDescription("Unmute the group").assertExists()
            onNodeWithContentDescription("Search in the chat").performClick()
            assertEquals(listOf<Output>(Output.Search), outputs)
        }
    }

    /** Fifty people: only those on screen are drawn, and Leave under them can be reached. */
    @Test
    fun aFullGroupSaysSoAndReachesItsEnd() =
        show(State.Full) {
            onNodeWithText("The group is full").assertExists()
            onNodeWithContentDescription("Add people").assertDoesNotExist()
            onNode(hasContentDescription("Guest 42", substring = true)).assertDoesNotExist()
            onNode(hasScrollToNodeAction()).performScrollToNode(hasText("Leave group"))
            onNodeWithText("Leave group").performClick()
            assertEquals(listOf<Output>(Output.Leave), outputs)
        }

    @Test
    fun largeTextReachesEveryRow() =
        show(State.Invited, fontScale = 2f) {
            val list = onNode(hasScrollToNodeAction())
            list.performScrollToNode(hasContentDescription("Not reached yet", substring = true))
            list.performScrollToNode(hasContentDescription("Tamar", substring = true))
            list.performScrollToNode(hasText("Leave group"))
            onNodeWithText("Leave group").assertIsDisplayed()
            onNodeWithContentDescription("Back to the chat").assertIsDisplayed()
        }

    private fun show(state: State, fontScale: Float = 1f, test: ComposeUiTest.() -> Unit) =
        runSkikoComposeUiTest(size = Size(375f, 667f)) {
            val component = PreviewGroupInfoComponent(state) { outputs += it }
            setContent {
                CompositionLocalProvider(LocalDensity provides Density(1f, fontScale)) {
                    AppTheme(darkTheme = false) { GroupInfoContent(component) }
                }
            }
            test()
        }
}
