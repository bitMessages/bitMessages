package com.yet1other.bit.ui.screens.groups

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runSkikoComposeUiTest
import androidx.compose.ui.unit.Density
import com.yet1other.bit.feature.groups.invitation.InvitationComponent.Output
import com.yet1other.bit.feature.groups.invitation.PreviewInvitationComponent
import com.yet1other.bit.resources.AppTheme
import com.yet1other.bit.ui.screens.groups.invitation.InvitationSheet
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(ExperimentalTestApi::class)
class InvitationSheetTest {

    private val outputs = mutableListOf<Output>()

    @Test
    fun itSaysWhoAsksAndTakesTheAnswer() =
        show(verified = false) {
            onNodeWithText("8 members").assertIsDisplayed()
            onNode(
                    hasContentDescription("Nino", substring = true) and
                        hasContentDescription("You have not verified this person", substring = true),
                )
                .assertIsDisplayed()
            onNode(hasText("Block", substring = true)).assertIsDisplayed()
            onNodeWithText("Join").performClick()
            assertEquals(listOf<Output>(Output.Joined), outputs)
        }

    /** The answer does not scroll away. */
    @Test
    fun largeTextKeepsTheAnswerOnTheScreen() =
        show(fontScale = 2f) {
            onNodeWithText("Join").assertIsDisplayed()
            onNode(hasText("Block", substring = true)).assertIsDisplayed()
            onNodeWithText("Decline").assertIsDisplayed().performClick()
            assertEquals(listOf<Output>(Output.Closed), outputs)
        }

    @Test
    fun takenBackThereIsOnlyClose() =
        show(gone = true) {
            onNodeWithText("The invitation was taken back").assertIsDisplayed()
            onNodeWithText("Join").assertDoesNotExist()
            onNodeWithText("Close").performClick()
            assertEquals(listOf<Output>(Output.Closed), outputs)
        }

    private fun show(
        verified: Boolean = true,
        gone: Boolean = false,
        fontScale: Float = 1f,
        test: ComposeUiTest.() -> Unit,
    ) =
        runSkikoComposeUiTest(size = Size(375f, 667f)) {
            val component = PreviewInvitationComponent(gone, verified) { outputs += it }
            setContent {
                CompositionLocalProvider(LocalDensity provides Density(1f, fontScale)) {
                    AppTheme(darkTheme = false) { InvitationSheet(component, component::onCloseClicked) }
                }
            }
            test()
        }
}
