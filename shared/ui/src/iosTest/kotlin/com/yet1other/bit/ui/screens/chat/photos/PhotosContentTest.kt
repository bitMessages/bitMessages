package com.yet1other.bit.ui.screens.chat.photos

import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.v2.runComposeUiTest
import com.yet1other.bit.domain.photo.PhotoLimits
import com.yet1other.bit.feature.chat.main.PreviewChatComponent
import com.yet1other.bit.feature.chat.photos.PhotosComponent.Photo
import com.yet1other.bit.feature.chat.photos.PhotosComponent.PhotoStatus
import com.yet1other.bit.feature.chat.photos.PickedPhoto
import com.yet1other.bit.feature.chat.photos.PreviewPhotosComponent
import com.yet1other.bit.resources.*
import com.yet1other.bit.ui.screens.chat.main.ChatContent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getPluralString
import org.jetbrains.compose.resources.getString

@OptIn(ExperimentalTestApi::class)
class PhotosContentTest {

    private fun string(resource: StringResource, vararg args: Any) = runBlocking { getString(resource, *args) }

    private fun ComposeUiTest.show(page: PreviewPhotosComponent) = setContent {
        AppTheme(darkTheme = false, reduceMotion = true) { PhotosContent(page) }
    }

    private fun ComposeUiTest.send() = onNodeWithContentDescription(string(Res.string.photos_send))

    @Test
    fun everyTileSaysWhatItIsAndSendWaitsForAll() = runComposeUiTest {
        val page = PreviewPhotosComponent()
        show(page)

        onNodeWithContentDescription(string(Res.string.photos_tile, 1, 3)).assertIsDisplayed()
        onNodeWithContentDescription(string(Res.string.photos_tile_preparing, 2, 3)).assertIsDisplayed()
        onNodeWithContentDescription(string(Res.string.photos_tile_unreadable, 3, 3)).assertIsDisplayed()
        send().assertIsNotEnabled()

        onNodeWithContentDescription(string(Res.string.photos_remove, 2)).performClick()
        waitForIdle()
        assertEquals(listOf("0", "2"), page.model.value.photos.map { it.key })
        send().assertIsEnabled()
    }

    @Test
    fun aCaptionThatIsTooLongAndPhotosLeftOutAreSaid() = runComposeUiTest {
        show(
            PreviewPhotosComponent(
                listOf(Photo("0", PhotoStatus.Ready, 960, 1280)),
                caption = "a".repeat(PhotoLimits.MAX_CAPTION_BYTES),
                leftOut = true,
                notSent = true,
            ),
        )
        val left = runBlocking {
            getPluralString(Res.plurals.photos_left_out, PhotoLimits.MAX_ALBUM, PhotoLimits.MAX_ALBUM)
        }
        onNodeWithText(left).assertIsDisplayed()
        onNodeWithText(string(Res.string.photos_not_sent)).assertIsDisplayed()

        onNode(hasSetTextAction()).performTextInput("b")
        waitForIdle()
        send().assertIsNotEnabled()
    }

    @Test
    fun itSaysThatItSendsAndCannotBeClosed() = runComposeUiTest {
        show(PreviewPhotosComponent(listOf(Photo("0", PhotoStatus.Ready, 960, 1280)), sending = true))

        onNodeWithText(string(Res.string.status_sending)).assertIsDisplayed()
        onNodeWithContentDescription(string(Res.string.common_close)).assertIsNotEnabled()
        send().assertIsNotEnabled()
    }

    @Test
    fun thePageIsOverTheChatAndCloses() = runComposeUiTest {
        val chat = PreviewChatComponent()
        setContent { AppTheme(darkTheme = false, reduceMotion = true) { ChatContent(chat) } }
        chat.onPhotosPicked(listOf(PickedPhoto { true }))
        waitForIdle()
        send().assertIsDisplayed()

        onNodeWithContentDescription(string(Res.string.common_close)).performClick()
        waitForIdle()
        send().assertDoesNotExist()
        onNodeWithContentDescription(string(Res.string.chat_attach)).assertIsDisplayed()
    }
}
