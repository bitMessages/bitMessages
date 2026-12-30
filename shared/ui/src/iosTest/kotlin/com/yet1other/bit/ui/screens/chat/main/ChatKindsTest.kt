package com.yet1other.bit.ui.screens.chat.main

import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.runComposeUiTest
import com.arkivanov.decompose.Child
import com.arkivanov.decompose.router.slot.ChildSlot
import com.arkivanov.decompose.value.MutableValue
import com.arkivanov.decompose.value.Value
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.feature.chat.main.ChatComponent
import com.yet1other.bit.feature.chat.main.PreviewChatComponent
import com.yet1other.bit.feature.chat.main.PreviewChatComponent.State
import com.yet1other.bit.feature.chat.voice.PreviewVoiceRecorderComponent
import com.yet1other.bit.feature.chat.voice.VoiceRecorderComponent
import com.yet1other.bit.resources.*
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getPluralString
import org.jetbrains.compose.resources.getString

/**
 * ADR-044: one screen for every kind of chat; what it offers follows the capabilities, what it says follows the kind.
 */
@OptIn(ExperimentalTestApi::class)
class ChatKindsTest {

    private val outputs = mutableListOf<ChatComponent.Output>()

    private fun words(resource: StringResource, vararg args: Any): String = runBlocking { getString(resource, *args) }

    private fun ComposeUiTest.show(state: State): PreviewChatComponent {
        val chat = PreviewChatComponent(state) { outputs += it }
        setContent { AppTheme(darkTheme = false) { ChatContent(chat) } }
        waitForIdle()
        return chat
    }

    private fun ComposeUiTest.described(part: String, count: Int) =
        onAllNodesWithContentDescription(part, substring = true).assertCountEquals(count)

    private fun ComposeUiTest.offers(more: Boolean, attach: Boolean, mic: Boolean) {
        described(words(Res.string.common_more_options), if (more) 1 else 0)
        described(words(Res.string.chat_attach), if (attach) 1 else 0)
        described(words(Res.string.chat_voice_unavailable_label), if (mic) 1 else 0)
    }

    @Test
    fun aPrivateChatHasTheProfileMoreAndTheMic() = runComposeUiTest {
        show(State.Normal)

        offers(more = true, attach = true, mic = true)
        described(words(Res.string.chat_encrypted), 1)
        described(words(Res.string.live_banner_public), 0)
        described(words(Res.string.live_send), 0)
        onNodeWithText("#7C41", useUnmergedTree = true).assertExists("the code is an element of its own")
        onNodeWithContentDescription(words(Res.string.chat_encrypted), substring = true).performClick()
        assertIs<ChatComponent.Output.OpenProfile>(outputs.single())
    }

    @Test
    fun savedMessagesIsANotebookOnThisPhone() = runComposeUiTest {
        show(State.Saved)

        offers(more = true, attach = true, mic = true)
        described(words(Res.string.chat_encrypted), 0)
        onNodeWithContentDescription(words(Res.string.saved_system_line)).assertExists()
        described(words(Res.string.saved_only_here) + ".", 2)
        described(words(Res.string.saved_composer_hint), 1)
        described(words(Res.string.chat_composer_label, ""), 0)
        onNodeWithContentDescription(words(Res.string.saved_title), substring = true).performClick()
        assertEquals(emptyList(), outputs, "nobody's profile")
    }

    /** In Saved messages nothing is sent: what failed was not saved. */
    @Test
    fun aFailedVoiceNoteInSavedMessagesWasNotSaved() = runComposeUiTest {
        showNotice(State.Saved, ChatComponent.Notice.VoiceSendFailed)

        onNodeWithText(words(Res.string.saved_voice_failed)).assertExists()
        onAllNodesWithText(words(Res.string.chat_voice_send_failed)).assertCountEquals(0)
    }

    @Test
    fun aFailedTextInSavedMessagesWasNotSaved() = runComposeUiTest {
        showNotice(State.Saved, ChatComponent.Notice.SendFailed)

        onNodeWithText(words(Res.string.saved_text_failed)).assertExists()
        onAllNodesWithText(words(Res.string.chat_send_failed)).assertCountEquals(0)
    }

    @Test
    fun aFailedVoiceNoteInAPrivateChatWasNotSent() = runComposeUiTest {
        showNotice(State.Normal, ChatComponent.Notice.VoiceSendFailed)

        onNodeWithText(words(Res.string.chat_voice_send_failed)).assertExists()
    }

    @Test
    fun aFailedTextInAPrivateChatWasNotSent() = runComposeUiTest {
        showNotice(State.Normal, ChatComponent.Notice.SendFailed)

        onNodeWithText(words(Res.string.chat_send_failed)).assertExists()
    }

    private fun ComposeUiTest.showNotice(state: State, notice: ChatComponent.Notice) {
        val chat =
            object : ChatComponent by PreviewChatComponent(state) {
                override val notices: Flow<ChatComponent.Notice> = flowOf(notice)
            }
        // Stopped, so the snackbar does not leave before the check.
        mainClock.autoAdvance = false
        setContent { AppTheme(darkTheme = false) { ChatContent(chat) } }
        repeat(30) { mainClock.advanceTimeByFrame() }
    }

    /** A screen reader hears what the button does here: Saved messages keeps, a private chat sends. */
    @Test
    fun theSendButtonsOfSavedMessagesSave() = runComposeUiTest {
        sendButtons(State.Saved, Res.string.saved_save, Res.string.saved_save_voice, Res.string.saved_rec_review)
    }

    @Test
    fun theSendButtonsOfAPrivateChatSend() = runComposeUiTest {
        sendButtons(State.Normal, Res.string.chat_send_message, Res.string.chat_rec_send, Res.string.chat_rec_review)
    }

    private fun ComposeUiTest.sendButtons(
        state: State,
        text: StringResource,
        voice: StringResource,
        review: StringResource,
    ) {
        val chat = PreviewChatComponent(state)
        val recorder = MutableValue<ChildSlot<*, VoiceRecorderComponent>>(ChildSlot<Unit, VoiceRecorderComponent>())
        val shown =
            object : ChatComponent by chat {
                override val recorderSlot: Value<ChildSlot<*, VoiceRecorderComponent>> = recorder
            }
        chat.onTextChanged("Gate code", edited = null)
        setContent { AppTheme(darkTheme = false, reduceMotion = true) { ChatContent(shown) } }
        waitForIdle()
        onNodeWithContentDescription(words(text)).assertIsEnabled()

        val preview = PreviewVoiceRecorderComponent(VoiceRecorderComponent.Phase.Review)
        recorder.value = ChildSlot(Child.Created(Unit, preview))
        waitForIdle()
        onNodeWithContentDescription(words(voice)).assertIsEnabled()
        described(words(review, preview.model.value.elapsed), 1)
    }

    @Test
    fun theLiveAreaSaysItIsPublicAndOffersOnlyText() = runComposeUiTest {
        show(State.Live)

        offers(more = false, attach = false, mic = false)
        described(words(Res.string.chat_encrypted), 0)
        // The first line of the history; the list opens at the newest message.
        onNode(hasScrollToIndexAction())
            .performScrollToNode(hasContentDescription(words(Res.string.live_banner_public)))
        onNodeWithText(runBlocking { getPluralString(Res.plurals.live_in_area, 12, 12) }, useUnmergedTree = true)
            .assertExists()
        described(words(Res.string.live_composer_placeholder), 1)
        onNodeWithContentDescription(words(Res.string.live_send)).assertIsNotEnabled()
        for (tick in
            listOf(Res.string.status_sent, Res.string.status_delivered, Res.string.chat_status_read)) described(
            words(tick) + ".",
            0,
        )
    }

    @Test
    fun anEmptyLiveAreaAlsoSaysItIsPublic() = runComposeUiTest {
        show(State.LiveEmpty)

        onAllNodesWithText(words(Res.string.live_empty_hint), useUnmergedTree = true).assertCountEquals(1)
    }

    @Test
    fun twoPeopleWithOneNicknameDifferByTheirCode() = runComposeUiTest {
        val chat = show(State.Live)

        // One line per run: the second bubble of the first Alex has none.
        val first =
            onNodeWithContentDescription(words(Res.string.live_nickname_fingerprint, "\u2068Alex\u2069", "371C"))
        first.assertExists()
        onNodeWithContentDescription(words(Res.string.live_nickname_fingerprint, "\u2068Alex\u2069", "50E0"))
            .assertExists()
        onNodeWithContentDescription(words(Res.string.peer_name, "19D3")).assertExists()

        first.performClick()
        assertIs<ChatComponent.Menu.Author>(chat.menuSlot.value.child?.instance)
        onNodeWithText(words(Res.string.live_action_message_privately)).performClick()
        assertEquals<List<ChatComponent.Output>>(listOf(ChatComponent.Output.OpenChat(ChatId(1))), outputs)
        waitForIdle()
        onAllNodesWithText(words(Res.string.live_action_message_privately)).assertCountEquals(0)
    }

    @Test
    fun aLongPressInTheLiveAreaOpensTheMenuWithReplyAndCopy() = runComposeUiTest {
        val chat = show(State.Live)

        onNodeWithContentDescription("Until 20:00", substring = true).performTouchInput { longClick() }
        waitForIdle()

        assertIs<ChatComponent.Menu.Message>(chat.menuSlot.value.child?.instance)
        onNodeWithText(words(Res.string.chat_action_reply)).assertExists()
        onNodeWithText(words(Res.string.chat_copy)).assertExists()
        onAllNodesWithText(words(Res.string.chat_action_select)).assertCountEquals(0)
        onAllNodesWithText(words(Res.string.chat_forward)).assertCountEquals(0)
        assertNull(chat.model.value.selection)
    }

    @Test
    fun withNobodyNearTheFieldSaysSoAndSends() = runComposeUiTest {
        val chat = show(State.LiveLeft)

        onNodeWithText(words(Res.string.live_nobody_near), useUnmergedTree = true).assertExists()
        onNodeWithContentDescription(words(Res.string.live_send)).assertIsEnabled().performClick()
        waitForIdle()

        assertEquals("", chat.model.value.composer.text)
        onNode(
                hasContentDescription("I wait until 15:00", substring = true) and
                    hasContentDescription(words(Res.string.live_not_sent), substring = true),
            )
            .assertExists()
    }

    @Test
    fun withBluetoothOffTheLiveAreaSaysThatAndNothingAboutPeople() = runComposeUiTest {
        show(State.LiveNoBluetooth)

        onNodeWithText(words(Res.string.home_bt_off_title), useUnmergedTree = true).assertExists()
        onNodeWithText(words(Res.string.home_chip_bluetooth_off), useUnmergedTree = true).assertExists()
        onAllNodesWithText(words(Res.string.live_nobody_near), useUnmergedTree = true).assertCountEquals(0)
        onAllNodesWithText(words(Res.string.live_out_of_range), useUnmergedTree = true).assertCountEquals(0)
    }

    /** "Not sent" with Send again under your message; the ones that went have only their time. */
    @Test
    fun aMessageNobodyTookSaysNotSentAndCanBeSentAgain() = runComposeUiTest {
        show(State.LiveNotSent)
        val again = words(Res.string.chat_send_again_label, "Is anyone at the gate?")

        onAllNodesWithText(words(Res.string.status_sent), substring = true, useUnmergedTree = true).assertCountEquals(0)
        val row =
            onNode(
                hasContentDescription("Is anyone at the gate?", substring = true) and
                    hasContentDescription(words(Res.string.live_not_sent), substring = true),
            )
        row.assertExists()
        row.performClick()
        waitForIdle()
        onAllNodesWithText(words(Res.string.chat_action_reply)).assertCountEquals(0)
        onNodeWithText(words(Res.string.chat_copy)).assertExists()
        onNodeWithText(words(Res.string.chat_send_again)).performClick()
        waitForIdle()

        onAllNodesWithContentDescription(again).assertCountEquals(0)
        onAllNodesWithContentDescription(words(Res.string.live_not_sent), substring = true).assertCountEquals(0)
    }

    @Test
    fun sendAgainUnderTheMessageSendsIt() = runComposeUiTest {
        show(State.LiveNotSent)

        onNodeWithContentDescription(words(Res.string.chat_send_again_label, "Is anyone at the gate?")).performClick()
        waitForIdle()

        onAllNodesWithContentDescription(words(Res.string.live_not_sent), substring = true).assertCountEquals(0)
    }
}
