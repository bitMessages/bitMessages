package com.yet1other.bit.ui.screens.chat.main

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.text.TextRange
import com.yet1other.bit.feature.chat.main.ChatComponent.Body
import com.yet1other.bit.feature.chat.main.ChatComponent.Item
import com.yet1other.bit.feature.chat.main.ChatComponent.SelectionAction
import com.yet1other.bit.feature.chat.main.PreviewChatComponent
import com.yet1other.bit.feature.chat.main.PreviewChatComponent.State
import com.yet1other.bit.resources.AppTheme
import com.yet1other.bit.resources.Res
import com.yet1other.bit.resources.chat_edit_cancel
import com.yet1other.bit.resources.chat_edit_save
import com.yet1other.bit.resources.chat_edit_strip
import com.yet1other.bit.resources.chat_edited
import com.yet1other.bit.resources.chat_record_voice
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getString

/** The composer while one of your messages is edited, and the mark in its bubble (ADR-048). */
@OptIn(ExperimentalTestApi::class)
class ChatEditTest {

    private fun string(resource: StringResource, vararg args: Any) = runBlocking { getString(resource, *args) }

    private fun ComposeUiTest.show(state: State): PreviewChatComponent {
        val chat = PreviewChatComponent(state)
        setContent { AppTheme(darkTheme = false, reduceMotion = true) { ChatContent(chat) } }
        waitForIdle()
        return chat
    }

    private fun ComposeUiTest.field() = onNode(hasSetTextAction())

    private fun ComposeUiTest.save() = onNodeWithContentDescription(string(Res.string.chat_edit_save))

    private fun ComposeUiTest.cursor() = field().fetchSemanticsNode().config[SemanticsProperties.TextSelectionRange]

    private fun PreviewChatComponent.before() = (checkNotNull(model.value.composer.editing).before as Body.Text).text

    @Test
    fun theFieldHasTheTextWithTheCursorAtItsEndAndACheckMark() = runComposeUiTest {
        val before = show(State.Editing).before()

        field().assertIsFocused().assertTextEquals(before)
        assertEquals(TextRange(before.length), cursor())
        onNodeWithContentDescription(string(Res.string.chat_edit_strip, before)).assertIsDisplayed()
        save().assertIsDisplayed().assertIsEnabled()
        onNodeWithContentDescription(string(Res.string.chat_record_voice)).assertDoesNotExist()

        field().performTextClearance()
        save().assertIsNotEnabled()
    }

    @Test
    fun theDraftComesBackWithTheCursorAtItsEnd() = runComposeUiTest {
        val chat = show(State.Normal)
        field().performTextInput("see you")
        val key = chat.model.value.items.filterIsInstance<Item.Message>().last { it.mine && it.body is Body.Text }.key
        chat.onMessageLongPressed(key)
        chat.onSelectionActionClicked(SelectionAction.Edit)
        waitForIdle()
        field().assertTextEquals(chat.before())

        onNodeWithContentDescription(string(Res.string.chat_edit_cancel)).performClick()
        waitForIdle()
        assertNull(chat.model.value.composer.editing)
        field().assertTextEquals("see you")
        assertEquals(TextRange("see you".length), cursor())
    }

    @Test
    fun theCheckMarkSavesAndTheBubbleSaysEdited() = runComposeUiTest {
        val chat = show(State.Editing)
        field().performTextInput(" now")
        val after = chat.model.value.composer.text
        save().performClick()
        waitForIdle()

        assertNull(chat.model.value.composer.editing)
        onNodeWithContentDescription("$after. ${string(Res.string.chat_edited)}", substring = true).assertIsDisplayed()
    }
}
