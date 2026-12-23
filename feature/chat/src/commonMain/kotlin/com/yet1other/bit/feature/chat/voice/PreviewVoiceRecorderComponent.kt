package com.yet1other.bit.feature.chat.voice

import com.arkivanov.decompose.value.MutableValue
import com.arkivanov.decompose.value.Value
import com.yet1other.bit.feature.chat.voice.VoiceRecorderComponent.Output
import com.yet1other.bit.feature.chat.voice.VoiceRecorderComponent.Phase

/**
 * For Compose previews and UI tests: one frame per [phase] with the design's timer (0:07 recording, 0:09 slide,
 * 0:12 locked and review). Intents move between phases as the board describes; nothing records.
 */
class PreviewVoiceRecorderComponent(
    phase: Phase = Phase.Recording,
    private val onOutput: (Output) -> Unit = {},
) : VoiceRecorderComponent {

    private val current = MutableValue(modelOf(phase))
    override val model: Value<VoiceRecorderComponent.Model> = current

    override fun onHoldCancelled() {
        when (current.value.phase) {
            Phase.Holding, Phase.Recording, Phase.SlideToCancel -> onOutput(Output.Cancelled)
            Phase.Locked, Phase.Review -> Unit
        }
    }

    override fun onReleased() {
        when (current.value.phase) {
            Phase.Holding -> onOutput(Output.Cancelled)
            Phase.Recording -> send()
            Phase.SlideToCancel -> onOutput(Output.Cancelled)
            Phase.Locked, Phase.Review -> Unit
        }
    }

    override fun onCancelArmed(armed: Boolean) {
        val phase = current.value.phase
        if (phase == Phase.Recording && armed) current.value = modelOf(Phase.SlideToCancel)
        if (phase == Phase.SlideToCancel && !armed) current.value = modelOf(Phase.Recording)
    }

    override fun onLocked() {
        if (current.value.phase == Phase.Recording) current.value = modelOf(Phase.Locked)
    }

    override fun onStopClicked() {
        if (current.value.phase == Phase.Locked) current.value = modelOf(Phase.Review)
    }

    override fun onDeleteClicked() = onOutput(Output.Cancelled)

    override fun onPlayClicked() {
        val now = current.value
        if (now.phase == Phase.Review) {
            current.value = now.copy(playing = !now.playing, position = if (now.playing) now.position else 0.4f)
        }
    }

    override fun onSeek(position: Float) {
        val now = current.value
        if (now.phase == Phase.Review) current.value = now.copy(position = position.coerceIn(0f, 1f))
    }

    override fun onRecordMoreClicked() {
        if (current.value.phase == Phase.Review) current.value = modelOf(Phase.Locked)
    }

    override fun onSendClicked() {
        if (current.value.phase == Phase.Locked || current.value.phase == Phase.Review) send()
    }

    private fun send() {
        val now = current.value
        onOutput(Output.Sent(now.elapsed, now.levels, file = "preview.wav"))
    }

    private companion object {
        /** A spoken phrase: quiet, loud, quiet, 120 bars (12 s). */
        val LEVELS: List<Float> = List(120) { i ->
            val wave = listOf(0.2f, 0.5f, 0.9f, 0.6f, 0.35f, 0.75f, 1f, 0.45f, 0.25f, 0.55f)
            wave[i % wave.size] * if (i % 23 < 3) 0.3f else 1f
        }

        fun modelOf(phase: Phase): VoiceRecorderComponent.Model {
            val tenths = when (phase) {
                Phase.Holding -> 0
                Phase.Recording -> 70
                Phase.SlideToCancel -> 90
                Phase.Locked, Phase.Review -> 120
            }
            return VoiceRecorderComponent.Model(
                phase = phase,
                elapsed = "0:${(tenths / 10).toString().padStart(2, '0')}",
                levels = LEVELS.take(tenths),
                nearLimit = tenths >= 500,
                playing = false,
                position = 0f,
            )
        }
    }
}
