package com.yet1other.bit.ui.screens.chat.voice

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.runComposeUiTest
import com.arkivanov.decompose.Child
import com.arkivanov.decompose.router.slot.ChildSlot
import com.arkivanov.decompose.value.MutableValue
import com.arkivanov.decompose.value.Value
import com.yet1other.bit.feature.chat.main.ChatComponent
import com.yet1other.bit.feature.chat.main.PreviewChatComponent
import com.yet1other.bit.feature.chat.voice.VoiceRecorderComponent
import com.yet1other.bit.feature.chat.voice.VoiceRecorderComponent.Model
import com.yet1other.bit.feature.chat.voice.VoiceRecorderComponent.Phase
import com.yet1other.bit.resources.*
import com.yet1other.bit.ui.screens.chat.main.ChatContent
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.runBlocking
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getString

/**
 * The real mic of the chat screen (ChatContent, ChatComposer's button) under a finger, as on the phone: the press marks
 * the finger, the bottom area follows it after the recorder takes the composer's place, and the recorder's buttons work
 * once it is locked. The recorder is a fake that logs what the gesture told it; its own rules are tested in
 * feature:chat (VoiceRecorderComponentTest).
 */
@OptIn(ExperimentalTestApi::class)
class MicHoldTest {

    private val chat = TestChat()

    private fun words(resource: StringResource): String = runBlocking { getString(resource) }

    private fun ComposeUiTest.show() {
        setContent { AppTheme(darkTheme = false) { ChatContent(chat) } }
        waitForIdle()
    }

    /** The mic's centre on the screen: the mic leaves the screen once the recorder opens, the finger stays. */
    private fun ComposeUiTest.mic(): Offset =
        onNodeWithContentDescription(words(Res.string.chat_record_voice)).fetchSemanticsNode().boundsInRoot.center

    private fun ComposeUiTest.press() {
        val at = mic()
        onRoot().performTouchInput { down(at) }
        waitForIdle()
    }

    private fun ComposeUiTest.slide(dxDp: Float, dyDp: Float) {
        onRoot().performTouchInput { moveBy(Offset(dxDp * density, dyDp * density)) }
        waitForIdle()
    }

    private fun ComposeUiTest.lift() {
        onRoot().performTouchInput { up() }
        waitForIdle()
    }

    @Test
    fun holdingTheMicOpensTheRecorderAndLiftingSends() = runComposeUiTest {
        show()

        press()
        assertEquals(listOf("press"), chat.calls, "the press itself opens the recorder, not the lift")
        lift()

        assertEquals(listOf("press", "released"), chat.calls)
        assertEquals(listOf("sent"), chat.outputs)
    }

    /**
     * The rest of the touch does nothing: no send, no lock, no hint; the mic is back while the finger is still down.
     */
    @Test
    fun slidingLeftCancelsAtOnceAndTheNextHoldRecords() = runComposeUiTest {
        show()

        press()
        slide(-150f, 0f)
        assertEquals(listOf("press", "hold cancelled"), chat.calls)
        assertEquals(listOf("cancelled"), chat.outputs)
        mic()

        slide(150f, 0f)
        slide(0f, -100f)
        slide(0f, 100f)
        lift()
        assertEquals(listOf("press", "hold cancelled"), chat.calls)
        assertEquals(listOf("cancelled"), chat.outputs)
        onNodeWithText(words(Res.string.chat_rec_hold_hint)).assertDoesNotExist()

        press()
        lift()
        assertEquals(listOf("press", "hold cancelled", "press", "released"), chat.calls)
        assertEquals(listOf("cancelled", "sent"), chat.outputs)
    }

    @Test
    fun aSecondFingerOnTheMicRecordsNothingWhileTheFirstIsStillDown() = runComposeUiTest {
        show()

        press()
        slide(-150f, 0f)
        val at = mic()
        onRoot().performTouchInput { down(1, at) }
        waitForIdle()
        onRoot().performTouchInput { up(1) }
        lift()
        assertEquals(listOf("press", "hold cancelled"), chat.calls)

        press()
        lift()
        assertEquals(listOf("cancelled", "sent"), chat.outputs)
    }

    @Test
    fun slidingUpLocksAndThenDeletePauseAndSendWork() = runComposeUiTest {
        show()

        press()
        slide(0f, -100f)
        lift()
        assertEquals(listOf("press", "locked"), chat.calls, "the lift after the lock is no release")

        onNodeWithContentDescription(words(Res.string.chat_rec_stop)).performClick()
        waitForIdle()
        onNodeWithContentDescription(words(Res.string.chat_rec_send)).performClick()
        waitForIdle()

        assertEquals(listOf("press", "locked", "stop", "send"), chat.calls)
        assertEquals(listOf("sent"), chat.outputs)
    }

    @Test
    fun deleteWorksOnALockedRecording() = runComposeUiTest {
        show()

        press()
        slide(0f, -100f)
        lift()
        onNodeWithContentDescription(words(Res.string.chat_rec_delete)).performClick()
        waitForIdle()

        assertEquals(listOf("press", "locked", "delete"), chat.calls)
        assertEquals(listOf("cancelled"), chat.outputs)
        mic()
    }

    /** A tap is a press and a release in Holding: the recorder closes and the composer, with its mic, comes back. */
    @Test
    fun aTapClosesTheRecorderAndTheMicComesBack() = runComposeUiTest {
        chat.startPhase = Phase.Holding
        show()

        press()
        lift()

        assertEquals(listOf("press", "released"), chat.calls)
        assertEquals(listOf("tap"), chat.outputs)
        mic()
        onNodeWithText(words(Res.string.chat_rec_hold_hint)).assertExists("the hint to hold")
    }

    @Test
    fun aSecondRecordingWorksLikeTheFirst() = runComposeUiTest {
        show()

        press()
        lift()
        press()
        slide(0f, -100f)
        lift()
        onNodeWithContentDescription(words(Res.string.chat_rec_send)).performClick()
        waitForIdle()

        assertEquals(listOf("press", "released", "press", "locked", "send"), chat.calls)
        assertEquals(listOf("sent", "sent"), chat.outputs)
    }

    /** TalkBack and VoiceOver activate the mic without touching it: the recorder opens hands free, buttons and all. */
    @Test
    fun aScreenReaderOpensTheRecorderHandsFree() = runComposeUiTest {
        show()

        onNodeWithContentDescription(words(Res.string.chat_record_voice))
            .performSemanticsAction(SemanticsActions.OnClick)
        waitForIdle()
        onNodeWithContentDescription(words(Res.string.chat_rec_send)).performClick()
        waitForIdle()

        assertEquals(listOf("click", "send"), chat.calls)
        assertEquals(listOf("sent"), chat.outputs)
    }

    /** A recorder that moves between phases as the real one does once the microphone records, and logs every call. */
    private class ScriptedRecorder(
        phase: Phase,
        private val calls: MutableList<String>,
        private val onOutput: (String) -> Unit,
    ) : VoiceRecorderComponent {
        private val state = MutableValue(Model(phase, "0:01", listOf(0.5f), false, false, 0f))
        override val model: Value<Model> = state

        private fun phase(next: Phase) {
            state.value = state.value.copy(phase = next)
        }

        override fun onReleased() {
            calls += "released"
            when (state.value.phase) {
                Phase.Holding -> onOutput("tap")
                Phase.Recording -> onOutput("sent")
                Phase.Locked,
                Phase.Review -> Unit
            }
        }

        override fun onHoldCancelled() {
            calls += "hold cancelled"
            if (state.value.phase != Phase.Locked && state.value.phase != Phase.Review) onOutput("cancelled")
        }

        override fun onLocked() {
            calls += "locked"
            phase(Phase.Locked)
        }

        override fun onStopClicked() {
            calls += "stop"
            phase(Phase.Review)
        }

        override fun onDeleteClicked() {
            calls += "delete"
            onOutput("cancelled")
        }

        override fun onPlayClicked() {
            calls += "play"
        }

        override fun onSeek(position: Float) = Unit

        override fun onRecordMoreClicked() {
            calls += "record more"
        }

        override fun onSendClicked() {
            calls += "send"
            onOutput("sent")
        }
    }

    /** The preview chat with the mic on; the recorder slot holds a [ScriptedRecorder] while the mic is in use. */
    private class TestChat(
        private val preview: PreviewChatComponent = PreviewChatComponent(PreviewChatComponent.State.Voice),
    ) : ChatComponent by preview {
        val calls = mutableListOf<String>()
        val outputs = mutableListOf<String>()
        var startPhase = Phase.Recording

        private val slot = MutableValue<ChildSlot<Any, VoiceRecorderComponent>>(ChildSlot())
        override val recorderSlot: Value<ChildSlot<*, VoiceRecorderComponent>> = slot

        /** As the real chat: a tap says to hold. */
        private val shown = MutableSharedFlow<ChatComponent.Notice>(extraBufferCapacity = 4)
        override val notices: Flow<ChatComponent.Notice> = shown

        override fun onMicPressed() {
            calls += "press"
            open(startPhase)
        }

        override fun onMicClicked() {
            calls += "click"
            open(Phase.Locked)
        }

        private fun open(phase: Phase) {
            if (slot.value.child != null) return
            val recorder =
                ScriptedRecorder(phase, calls) { output ->
                    outputs += output
                    if (output == "tap") shown.tryEmit(ChatComponent.Notice.HoldToRecord)
                    slot.value = ChildSlot()
                }
            slot.value = ChildSlot(Child.Created("recorder", recorder))
        }
    }
}
