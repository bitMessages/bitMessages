package com.yet1other.bit.ui.screens.chat.component

import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.yet1other.bit.feature.chat.main.ChatComponent.Panel
import com.yet1other.bit.feature.chat.main.PreviewChatComponent
import com.yet1other.bit.feature.chat.panel.attach.AttachPanelComponent.Item
import com.yet1other.bit.feature.chat.panel.attach.PreviewAttachPanelComponent
import com.yet1other.bit.resources.*
import com.yet1other.bit.ui.screens.chat.main.ChatContent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getString

@OptIn(ExperimentalTestApi::class)
class AttachPanelTest {

    private fun string(resource: StringResource) = runBlocking { getString(resource) }

    private fun ComposeUiTest.chat(): PreviewChatComponent {
        val chat = PreviewChatComponent()
        setContent { AppTheme(darkTheme = false, reduceMotion = true) { ChatContent(chat) } }
        waitForIdle()
        return chat
    }

    private fun ComposeUiTest.attach() = onNodeWithContentDescription(string(Res.string.chat_attach))

    private fun ComposeUiTest.attachSays(state: StringResource) =
        attach().assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, string(state)))

    @Test
    fun aTapGivesTheItemAndNothingIsShownThatThePhoneDoesNotHave() = runComposeUiTest {
        val clicked = mutableListOf<Item>()
        val panel = PreviewAttachPanelComponent(listOf(Item.Photos, Item.Paste))
        setContent {
            AppTheme(darkTheme = false) {
                AttachPanel(panel, onItemClick = { clicked += it }, Modifier.size(360.dp, 280.dp))
            }
        }

        onNodeWithText(string(Res.string.chat_attach_camera)).assertDoesNotExist()
        onNodeWithText(string(Res.string.chat_attach_paste)).performClick()
        onNodeWithText(string(Res.string.chat_attach_photos)).performClick()
        assertEquals(listOf(Item.Paste, Item.Photos), clicked)

        panel.onItemsChanged(listOf(Item.Photos, Item.Camera))
        waitForIdle()
        onNodeWithText(string(Res.string.chat_attach_camera)).assertIsDisplayed()
    }

    @Test
    fun aLowSectionWithALargeTextScrollsToTheLastItem() = runComposeUiTest {
        setContent {
            CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale = 2f)) {
                AppTheme(darkTheme = false) {
                    AttachPanel(PreviewAttachPanelComponent(), onItemClick = {}, Modifier.size(320.dp, 130.dp))
                }
            }
        }
        onNode(hasScrollToNodeAction()).performScrollToNode(hasText(string(Res.string.chat_attach_paste)))
        onNodeWithText(string(Res.string.chat_attach_paste)).assertIsDisplayed()
    }

    @Test
    fun theColumnsFollowTheWidthAndTheText() {
        assertEquals(
            listOf(4, 4, 3, 2),
            listOf(
                attachColumns(456.dp, 1f),
                attachColumns(296.dp, 1f),
                attachColumns(336.dp, 1.5f),
                attachColumns(296.dp, 2f),
            ),
        )
    }

    /** The composer stands still while the sections take turns, and Escape closes this one. */
    @Test
    fun theSectionsTakeTurnsUnderAComposerThatStands() = runComposeUiTest {
        val chat = chat()
        val field = { onNode(hasSetTextAction()).getBoundsInRoot().bottom }
        val low = field()
        attachSays(Res.string.chat_attach_closed)

        attach().performClick()
        waitForIdle()
        assertIs<Panel.Attach>(chat.panelSlot.value.child?.instance)
        attachSays(Res.string.chat_attach_open)
        val high = field()
        assertTrue(high < low)

        onNodeWithContentDescription(string(Res.string.chat_emoji_open)).performClick()
        waitForIdle()
        assertIs<Panel.Emoji>(chat.panelSlot.value.child?.instance)
        attachSays(Res.string.chat_attach_closed)
        assertEquals(high, field())

        attach().performClick()
        waitForIdle()
        assertIs<Panel.Attach>(chat.panelSlot.value.child?.instance)
        assertEquals(high, field())

        onRoot().performKeyInput { pressKey(Key.Escape) }
        waitForIdle()
        assertNull(chat.panelSlot.value.child)
    }

    @Test
    fun theButtonAgainBringsTheFieldBack() = runComposeUiTest {
        val chat = chat()
        attach().performClick()
        waitForIdle()
        attach().performClick()
        waitForIdle()
        assertNull(chat.panelSlot.value.child)
        onNode(hasSetTextAction()).assert(SemanticsMatcher.expectValue(SemanticsProperties.Focused, true))
    }
}
