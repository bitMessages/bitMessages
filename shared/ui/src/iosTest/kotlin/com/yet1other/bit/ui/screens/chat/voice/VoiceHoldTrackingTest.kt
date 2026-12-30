package com.yet1other.bit.ui.screens.chat.voice

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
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
    private val haptics = CountingHaptics()

    @Test
    fun liftingTheFingerReleasesOnce() = runHold { _ ->
        onNodeWithTag(MIC).performTouchInput { down(center) }
        onNodeWithTag(MIC).performTouchInput { up() }
        waitForIdle()

        assertEquals(listOf("released"), recorder.calls)
    }

    @Test
    fun slidingLeftCancelsOnceBeforeTheLift() = runHold { _ ->
        onNodeWithTag(MIC).performTouchInput { down(center) }
        onNodeWithTag(MIC).performTouchInput { moveBy(Offset(-119.dp.toPx(), 0f)) }
        waitForIdle()
        assertEquals(emptyList(), recorder.calls)

        onNodeWithTag(MIC).performTouchInput { moveBy(Offset(-2.dp.toPx(), 0f)) }
        waitForIdle()
        assertEquals(listOf("cancelled"), recorder.calls)

        onNodeWithTag(MIC).performTouchInput { moveBy(Offset(121.dp.toPx(), 0f)) }
        onNodeWithTag(MIC).performTouchInput { moveBy(Offset(-130.dp.toPx(), -100.dp.toPx())) }
        onNodeWithTag(MIC).performTouchInput { up() }
        waitForIdle()
        assertEquals(listOf("cancelled"), recorder.calls)
        assertEquals(1, haptics.ticks)
    }

    @Test
    fun aMovePastBothLinesCancels() = runHold { _ ->
        onNodeWithTag(MIC).performTouchInput { down(center) }
        onNodeWithTag(MIC).performTouchInput { moveBy(Offset(-130.dp.toPx(), -100.dp.toPx())) }
        onNodeWithTag(MIC).performTouchInput { up() }
        waitForIdle()

        assertEquals(listOf("cancelled"), recorder.calls)
    }

    /** Right to left the start is on the right. */
    @Test
    fun rightToLeftTheFingerSlidesRightToCancel() =
        runHold(rtl = true) { _ ->
            onNodeWithTag(MIC).performTouchInput { down(center) }
            onNodeWithTag(MIC).performTouchInput { moveBy(Offset(-130.dp.toPx(), 0f)) }
            waitForIdle()
            assertEquals(emptyList(), recorder.calls)

            onNodeWithTag(MIC).performTouchInput { moveBy(Offset(260.dp.toPx(), 0f)) }
            waitForIdle()
            assertEquals(listOf("cancelled"), recorder.calls)
            onNodeWithTag(MIC).performTouchInput { up() }
        }

    @Test
    fun theBottomAreaLeavingTheScreenMidHoldCancelsIt() = runHold { hide ->
        onNodeWithTag(MIC).performTouchInput { down(center) }
        waitForIdle()
        hide()
        waitForIdle()

        assertEquals(listOf("cancelled"), recorder.calls, "not left recording, not sent")
    }

    /**
     * iOS cancels a touch (touchesCancelled: a call, a system gesture) with ComposeScene.cancelPointerInput, which
     * gives each gesture an up already consumed. The test's own cancel() sends nothing outside Android, so the up is
     * consumed here before the bottom area sees it.
     */
    @Test
    fun anUpThatComesConsumedLikeACancelledTouchCancelsTheHold() =
        runHold(consumeUps = true) { _ ->
            onNodeWithTag(MIC).performTouchInput { down(center) }
            onNodeWithTag(MIC).performTouchInput { up() }
            waitForIdle()

            assertEquals(listOf("cancelled"), recorder.calls, "never sent")
        }

    private fun runHold(
        consumeUps: Boolean = false,
        rtl: Boolean = false,
        block: androidx.compose.ui.test.ComposeUiTest.(hide: () -> Unit) -> Unit,
    ) = runComposeUiTest {
        var shown by mutableStateOf(true)
        setContent {
            if (shown) {
                val state = rememberVoiceHoldState()
                val cancelling = if (consumeUps) Modifier.consumeUpsFirst() else Modifier
                Box(Modifier.size(300.dp).then(cancelling).voiceHoldTracking(state, haptics, rtl) { recorder }) {
                    Box(Modifier.size(64.dp).testTag(MIC).voiceHoldStart(state) {})
                }
            }
        }
        block { shown = false }
    }

    /** In the first pass, before the bottom area: marks every lift as consumed, as a cancelled touch arrives. */
    private fun Modifier.consumeUpsFirst(): Modifier =
        pointerInput(Unit) {
            awaitPointerEventScope {
                while (true) {
                    awaitPointerEvent(PointerEventPass.Initial).changes.forEach {
                        if (!it.pressed && it.previousPressed) it.consume()
                    }
                }
            }
        }

    private class CountingHaptics : HapticFeedback {
        var ticks = 0

        override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) {
            ticks++
        }
    }

    private class CountingRecorder : VoiceRecorderComponent {
        val calls = mutableListOf<String>()
        override val model: Value<VoiceRecorderComponent.Model> =
            MutableValue(
                VoiceRecorderComponent.Model(
                    phase = VoiceRecorderComponent.Phase.Recording,
                    elapsed = "0:01",
                    levels = emptyList(),
                    nearLimit = false,
                    playing = false,
                    position = 0f,
                ),
            )

        override fun onReleased() {
            calls += "released"
        }

        override fun onHoldCancelled() {
            calls += "cancelled"
        }

        override fun onLocked() {
            calls += "locked"
        }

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
