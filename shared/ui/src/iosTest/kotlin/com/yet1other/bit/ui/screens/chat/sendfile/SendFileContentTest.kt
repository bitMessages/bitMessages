package com.yet1other.bit.ui.screens.chat.sendfile

import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.v2.runComposeUiTest
import com.yet1other.bit.domain.chat.model.MessageKey
import com.yet1other.bit.domain.file.FileLimits
import com.yet1other.bit.feature.chat.main.ChatComponent
import com.yet1other.bit.feature.chat.main.PreviewChatComponent
import com.yet1other.bit.feature.chat.sendfile.FileCopy
import com.yet1other.bit.feature.chat.sendfile.PickedFile
import com.yet1other.bit.feature.chat.sendfile.PreviewSendFileComponent
import com.yet1other.bit.feature.chat.sendfile.SendFileComponent.File
import com.yet1other.bit.resources.*
import com.yet1other.bit.ui.screens.chat.main.ChatContent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getString

@OptIn(ExperimentalTestApi::class)
class SendFileContentTest {

    private fun string(resource: StringResource) = runBlocking { getString(resource) }

    private fun ComposeUiTest.show(page: PreviewSendFileComponent) = setContent {
        AppTheme(darkTheme = false, reduceMotion = true) { SendFileContent(page) }
    }

    private fun ComposeUiTest.send() = onNodeWithContentDescription(string(Res.string.file_send))

    @Test
    fun theFileAndThatItGoesAsItIsAreSaid() = runComposeUiTest {
        show(PreviewSendFileComponent(caption = "a".repeat(FileLimits.MAX_CAPTION_BYTES), notSent = true))
        onNodeWithText("trail-map.pdf").assertIsDisplayed()
        onNodeWithText(string(Res.string.chatsheet_attach_files_note)).assertIsDisplayed()
        onNodeWithText(string(Res.string.photos_not_sent)).assertIsDisplayed()
        send().assertIsEnabled()

        onNode(hasSetTextAction()).performTextInput("b")
        waitForIdle()
        send().assertIsNotEnabled()
    }

    @Test
    fun aFileThatCannotBeSentHasNoSend() = runComposeUiTest {
        show(PreviewSendFileComponent(File.TooLarge))
        onNodeWithText(string(Res.string.file_too_large)).assertIsDisplayed()
        send().assertDoesNotExist()
        onNode(hasSetTextAction()).assertDoesNotExist()
        onNodeWithContentDescription(string(Res.string.common_close)).assertIsEnabled()
    }

    @Test
    fun itSaysThatItSendsAndCannotBeClosed() = runComposeUiTest {
        show(PreviewSendFileComponent(sending = true))
        onNodeWithText(string(Res.string.status_sending)).assertIsDisplayed()
        onNodeWithContentDescription(string(Res.string.common_close)).assertIsNotEnabled()
    }

    @Test
    fun thePageIsOverTheChatAndCloses() = runComposeUiTest {
        val chat = PreviewChatComponent()
        setContent { AppTheme(darkTheme = false, reduceMotion = true) { ChatContent(chat) } }
        chat.onFilePicked(PickedFile { FileCopy.TooLarge })
        waitForIdle()
        send().assertIsDisplayed()
        onNodeWithContentDescription(string(Res.string.common_close)).performClick()
        waitForIdle()
        send().assertDoesNotExist()
    }

    @Test
    fun aFileThatNoAppOpensCanBeShared() = runComposeUiTest {
        var shared: MessageKey? = null
        val preview = PreviewChatComponent()
        val chat =
            object : ChatComponent by preview {
                override fun onFileShareClicked(key: MessageKey) {
                    shared = key
                }
            }
        setContent { AppTheme(darkTheme = false, reduceMotion = true) { ChatContent(chat) } }
        waitForIdle()
        preview.onFileNotOpened(MessageKey("f"))
        waitUntil { onAllNodesWithText(string(Res.string.file_no_app)).fetchSemanticsNodes().isNotEmpty() }
        onNodeWithText(string(Res.string.chat_action_share)).performClick()
        waitForIdle()
        assertEquals(MessageKey("f"), shared)
    }
}
