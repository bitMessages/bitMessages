package com.yet1other.bit.ui.screens.chat.voice

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.dp
import com.arkivanov.decompose.value.MutableValue
import com.arkivanov.decompose.value.Value
import com.yet1other.bit.feature.chat.voice.VoiceRecorderComponent
import kotlin.test.Test
import kotlin.test.assertEquals

/** #64 item 5: a hold that ends without a release or a lock always reaches the recorder as a cancel, never a send. */
@OptIn(ExperimentalTestApi::class)
class VoiceHoldTrackingTest {

    private val recorder = CountingRecorder()

    @Test
    fun liftingTheFingerReleasesOnce() = runHold { _ ->
        onNodeWithTag(MIC).performTouchInput { down(center) }
        onNodeWithTag(MIC).performTouchInput { up() }
        waitForIdle()

        assertEquals(listOf("released"), recorder.calls)
    }

    @Test
    fun theBottomAreaLeavingTheScreenMidHoldCancelsIt() = runHold { hide ->
        onNodeWithTag(MIC).performTouchInput { down(center) }
        waitForIdle()
        hide()
        waitForIdle()

        assertEquals(listOf("cancelled"), recorder.calls, "not left recording, not sent")
    }

    @Test
    fun aCancelledTouchCancelsTheHold() = runHold { _ ->
        onNodeWithTag(MIC).performTouchInput { down(center) }
        onNodeWithTag(MIC).performTouchInput { cancel() }
        waitForIdle()

        assertEquals(listOf("cancelled"), recorder.calls)
    }

    private fun runHold(block: androidx.compose.ui.test.ComposeUiTest.(hide: () -> Unit) -> Unit) = runComposeUiTest {
        var shown by mutableStateOf(true)
        setContent {
            if (shown) {
                val state = rememberVoiceHoldState()
                Box(Modifier.size(300.dp).voiceHoldTracking(state, NoHaptics, rtl = false) { recorder }) {
                    Box(Modifier.size(64.dp).testTag(MIC).voiceHoldStart(state) {})
                }
            }
        }
        block { shown = false }
    }

    private object NoHaptics : HapticFeedback {
        override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) = Unit
    }

    private class CountingRecorder : VoiceRecorderComponent {
        val calls = mutableListOf<String>()
        override val model: Value<VoiceRecorderComponent.Model> = MutableValue(
            VoiceRecorderComponent.Model(
                phase = VoiceRecorderComponent.Phase.Recording,
                elapsed = "0:01",
                levels = emptyList(),
                nearLimit = false,
                playing = false,
                position = 0f,
            ),
        )
        override fun onReleased() { calls += "released" }
        override fun onHoldCancelled() { calls += "cancelled" }
        override fun onCancelArmed(armed: Boolean) { calls += "armed $armed" }
        override fun onLocked() { calls += "locked" }
        override fun onStopClicked() = Unit
        override fun onDeleteClicked() = Unit
        override fun onPlayClicked() = Unit
        override fun onSeek(position: Float) = Unit
        override fun onRecordMoreClicked() = Unit
        override fun onSendClicked() = Unit
    }

    private companion object {
        const val MIC = "mic"
    }
}
