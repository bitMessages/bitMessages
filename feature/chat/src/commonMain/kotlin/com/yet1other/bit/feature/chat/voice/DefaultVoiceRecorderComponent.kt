package com.yet1other.bit.feature.chat.voice

import com.arkivanov.decompose.ComponentContext
import com.arkivanov.decompose.value.MutableValue
import com.arkivanov.decompose.value.Value
import com.arkivanov.essenty.lifecycle.doOnDestroy
import com.arkivanov.essenty.lifecycle.doOnStop
import com.yet1other.bit.common.decompose.coroutineScope
import com.yet1other.bit.domain.audio.AudioJoiner
import com.yet1other.bit.domain.audio.AudioPlayer
import com.yet1other.bit.domain.audio.AudioRecorder
import com.yet1other.bit.domain.audio.MicrophoneAccess
import com.yet1other.bit.domain.audio.MicrophonePermission
import com.yet1other.bit.domain.audio.VoiceDrafts
import com.yet1other.bit.domain.audio.VoiceFormat
import com.yet1other.bit.domain.chat.ChatId
import com.yet1other.bit.feature.chat.voice.VoiceRecorderComponent.Model
import com.yet1other.bit.feature.chat.voice.VoiceRecorderComponent.Output
import com.yet1other.bit.feature.chat.voice.VoiceRecorderComponent.Phase
import com.yet1other.bit.feature.chat.voice.VoiceRecorderComponent.Reason
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * One voice note, from the press of the mic to Send, Delete or leaving the screen. Created on the press: it starts
 * recording at once, so the first word is kept, and throws the recording away if the finger is up within
 * [HOLD_TICKS] (a tap is never a recording: [Output.TooShort]). [handsFree] (a screen reader, a keyboard): no finger holds it, so it
 * starts in [Phase.Locked], with Delete, Pause and Send from the first moment.
 *
 * Time is counted in 100 ms ticks of a coroutine, one level per tick, so tests run on virtual time. 60 s stops into
 * review; nothing is ever sent without Send or the release of a held recording. Record more records a new part and
 * [AudioJoiner] makes one file again when it stops, so review always plays one file. Every file is deleted unless it
 * left in [Output.Sent]. Paths are never logged.
 */
internal class DefaultVoiceRecorderComponent(
    componentContext: ComponentContext,
    private val recorder: AudioRecorder,
    private val player: AudioPlayer,
    private val joiner: AudioJoiner,
    private val microphone: MicrophoneAccess,
    private val drafts: VoiceDrafts,
    private val handsFree: Boolean,
    private val onOutput: (Output) -> Unit,
) : VoiceRecorderComponent, ComponentContext by componentContext {

    private val scope = coroutineScope()
    private val state = MutableValue(
        Model(if (handsFree) Phase.Locked else Phase.Holding, elapsedOf(0), emptyList(), false, false, 0f),
    )
    override val model: Value<Model> = state

    /** Finished parts, oldest first. One file whenever the phase is [Phase.Review]. */
    private val parts = mutableListOf<String>()

    /** The part being recorded. */
    private var recording: String? = null
    private var ticks = 0
    private var partStart = 0
    private val levels = ArrayList<Float>()

    private var ticker: Job? = null
    private var playback: Job? = null

    /** Joining parts; intents wait for it, except Delete. */
    private var joining: Job? = null
    private var finished = false
    private var destroyed = false

    /**
     * The finger went up, or the app to the background, before the microphone's answer came: [begin] then records
     * nothing, so the microphone is never left on with no finger on the button.
     */
    private var endedBeforeStart = false

    /** The finger is past the cancel line, also while Holding: a lift then cancels and is no tap. */
    private var armed = false

    /** The finger that ended the hold before the start was lifted, not cancelled or slid away: a tap. */
    private var tapped = false

    /** [begin] still waits for the microphone's answer. */
    private var waiting = true

    init {
        lifecycle.doOnStop { onBackground() }
        lifecycle.doOnDestroy { release() }
        scope.launch { recorder.interruptions.collect { onInterrupted() } }
        // Not immediate: the parent gets the component back before any output.
        scope.launch(Dispatchers.Main) { begin() }
    }

    private suspend fun begin() {
        val permission = microphone.current()
        val answer = if (permission == MicrophonePermission.NotAsked && !finished) microphone.request() else permission
        waiting = false
        // Delete while hands free, before the answer: nothing to start.
        if (finished) return
        when {
            answer != MicrophonePermission.Granted -> finish(Output.Unavailable(Reason.MicrophoneDenied))
            endedBeforeStart -> finish(if (tapped) Output.TooShort else Output.Cancelled)
            // The system dialog ends the hold: the first hold only asks, the next one records. Hands free nothing is
            // held, so it records once allowed.
            permission == MicrophonePermission.NotAsked && !handsFree -> finish(Output.Cancelled)
            else -> startPart()
        }
    }

    override fun onReleased() {
        if (holdingBeforeStart()) {
            endedBeforeStart = true
            tapped = !armed
        }
        if (recording == null || joining != null) return
        when (state.value.phase) {
            Phase.Holding -> if (armed) discard() else finish(Output.TooShort)
            Phase.SlideToCancel -> discard()
            Phase.Recording -> send()
            Phase.Locked, Phase.Review -> Unit
        }
    }

    override fun onHoldCancelled() {
        if (holdingBeforeStart()) endedBeforeStart = true
        if (recording == null || joining != null) return
        when (state.value.phase) {
            Phase.Holding, Phase.Recording, Phase.SlideToCancel -> discard()
            Phase.Locked, Phase.Review -> Unit
        }
    }

    override fun onCancelArmed(armed: Boolean) {
        this.armed = armed
        val phase = state.value.phase
        if (phase == Phase.Recording && armed) render(Phase.SlideToCancel)
        if (phase == Phase.SlideToCancel && !armed) render(Phase.Recording)
    }

    override fun onLocked() {
        val phase = state.value.phase
        if (phase != Phase.Holding && phase != Phase.Recording) return
        // Before the microphone's answer too: the finger has gone, so the note starts locked, with its buttons, and
        // never records with neither a finger nor a button to end it.
        if (recording == null && !waitingToStart()) return
        render(Phase.Locked)
    }

    override fun onStopClicked() {
        if (state.value.phase == Phase.Locked && recording != null && joining == null) stopIntoReview()
    }

    override fun onDeleteClicked() {
        val phase = state.value.phase
        if (phase == Phase.Locked || phase == Phase.Review) discard()
    }

    override fun onPlayClicked() {
        if (state.value.phase != Phase.Review || joining != null) return
        if (state.value.playing) pause() else play(state.value.position)
    }

    override fun onSeek(position: Float) {
        if (state.value.phase != Phase.Review || joining != null) return
        val share = position.coerceIn(0f, 1f)
        if (state.value.playing) play(share) else state.value = state.value.copy(position = share)
    }

    override fun onRecordMoreClicked() {
        if (state.value.phase != Phase.Review || joining != null || ticks >= MAX_TICKS) return
        stopPlayback()
        render(Phase.Locked)
        startPart()
    }

    override fun onSendClicked() {
        if (joining != null) return
        when (state.value.phase) {
            Phase.Locked -> if (recording != null) send()
            Phase.Review -> {
                stopPlayback()
                finish(Output.Sent(elapsedOf(ticks), levels.toList(), parts.single()))
            }
            Phase.Holding, Phase.Recording, Phase.SlideToCancel -> Unit
        }
    }

    private fun startPart() {
        val path = drafts.newPath()
        if (!recorder.start(path)) {
            drafts.delete(path)
            // Record more that does not start leaves the note as it was.
            if (parts.isEmpty()) finish(Output.Unavailable(Reason.RecordingFailed)) else render(Phase.Review)
            return
        }
        recording = path
        partStart = ticks
        ticker = scope.launch {
            while (true) {
                delay(TICK_MS)
                tick()
            }
        }
    }

    private fun tick() {
        ticks++
        val level = recorder.level()
        levels += if (level.isNaN()) 0f else level.coerceIn(0f, 1f)
        val phase = state.value.phase
        render(if (phase == Phase.Holding && ticks >= HOLD_TICKS) Phase.Recording else phase)
        if (ticks >= MAX_TICKS) stopIntoReview()
    }

    /** Ends the part being recorded and keeps it if the platform finished a playable file. */
    private fun endPart() {
        ticker?.cancel()
        ticker = null
        val path = recording ?: return
        recording = null
        if (recorder.stop()) {
            parts += path
        } else {
            drafts.delete(path)
            rollBack()
        }
    }

    private fun stopIntoReview() {
        endPart()
        withOneFile {
            state.value = state.value.copy(playing = false, position = 0f)
            render(Phase.Review)
        }
    }

    private fun send() {
        endPart()
        withOneFile { file -> finish(Output.Sent(elapsedOf(ticks), levels.toList(), file)) }
    }

    /** Runs [then] with the note as one file: joins a recorded-more part onto it first. */
    private fun withOneFile(then: (String) -> Unit) {
        when (parts.size) {
            0 -> finish(Output.Unavailable(Reason.RecordingFailed))
            1 -> then(parts.single())
            else -> {
                val target = drafts.newPath()
                joining = scope.launch {
                    val joined = try {
                        joiner.join(parts.toList(), target)
                    } finally {
                        // Delete or leaving the screen cancelled the join; the platform may still have written it.
                        if (finished || destroyed) drafts.delete(target)
                    }
                    joining = null
                    if (joined) {
                        parts.forEach(drafts::delete)
                        parts.clear()
                        parts += target
                    } else {
                        // Keep the note as it was before record more; only the new part is lost.
                        drafts.delete(target)
                        drafts.delete(parts.removeAt(parts.lastIndex))
                        rollBack()
                    }
                    then(parts.single())
                }
            }
        }
    }

    private fun rollBack() {
        ticks = partStart
        while (levels.size > ticks) levels.removeAt(levels.lastIndex)
    }

    private fun play(share: Float) {
        val file = parts.singleOrNull() ?: return
        val duration = player.durationMs(file) ?: (ticks * TICK_MS)
        val from = if (share >= 1f) 0L else (share * duration).toLong()
        playback?.cancel()
        if (!player.play(file, from)) {
            state.value = state.value.copy(playing = false)
            return
        }
        state.value = state.value.copy(playing = true, position = from.toFloat() / duration.coerceAtLeast(1))
        playback = scope.launch {
            while (true) {
                delay(TICK_MS)
                val at = player.positionMs()
                if (!player.isPlaying()) {
                    // Played to the end: back to the start. Stopped by the system: stays where it was.
                    val end = at >= duration - TICK_MS
                    state.value = state.value.copy(playing = false, position = if (end) 0f else share(at, duration))
                    playback = null
                    return@launch
                }
                state.value = state.value.copy(position = share(at, duration))
            }
        }
    }

    private fun pause() {
        playback?.cancel()
        playback = null
        player.pause()
        state.value = state.value.copy(playing = false)
    }

    private fun stopPlayback() {
        playback?.cancel()
        playback = null
        player.stop()
        state.value = state.value.copy(playing = false, position = 0f)
    }

    /** A call, another app taking audio, an unplugged headset: the part is kept and the note goes to review. */
    private fun onInterrupted() {
        if (recording == null || joining != null) return
        if (state.value.phase == Phase.Holding) {
            discard()
        } else {
            stopIntoReview()
        }
    }

    /** The app went to the background: as an interruption. */
    private fun onBackground() {
        if (waitingToStart()) endedBeforeStart = true
        if (state.value.playing) pause()
        if (recording == null || joining != null) return
        if (state.value.phase == Phase.Holding) discard() else stopIntoReview()
    }

    /** Pressed, and the first part has not started: [begin] still waits for the microphone. */
    private fun waitingToStart(): Boolean = waiting && !finished

    /** As [waitingToStart], with a finger on the mic: a locked note no longer depends on the finger. */
    private fun holdingBeforeStart(): Boolean = waitingToStart() && state.value.phase == Phase.Holding

    private fun discard() {
        joining?.cancel()
        joining = null
        finish(Output.Cancelled)
    }

    private fun finish(output: Output) {
        if (finished) return
        finished = true
        ticker?.cancel()
        playback?.cancel()
        recording?.let {
            recorder.stop()
            drafts.delete(it)
        }
        recording = null
        player.stop()
        if (output is Output.Sent) {
            parts.remove(output.file)
        }
        parts.forEach(drafts::delete)
        parts.clear()
        onOutput(output)
    }

    /** Leaving the screen: nothing is kept but a note already handed over in [Output.Sent]. */
    private fun release() {
        destroyed = true
        ticker?.cancel()
        playback?.cancel()
        recording?.let {
            recorder.stop()
            drafts.delete(it)
        }
        recording = null
        player.stop()
        parts.forEach(drafts::delete)
        parts.clear()
    }

    private fun render(phase: Phase) {
        state.value = state.value.copy(
            phase = phase,
            elapsed = elapsedOf(ticks),
            levels = levels.toList(),
            nearLimit = ticks >= WARN_TICKS,
        )
    }

    private fun share(at: Long, duration: Long): Float = (at.toFloat() / duration.coerceAtLeast(1)).coerceIn(0f, 1f)

    internal companion object {
        const val TICK_MS = 100L
        const val HOLD_TICKS = 2
        const val WARN_TICKS = 500
        val MAX_TICKS = (VoiceFormat.MAX_MS / TICK_MS).toInt()

        /** "0:07": minutes and seconds. */
        fun elapsedOf(ticks: Int): String {
            val seconds = ticks / 10
            return "${seconds / 60}:${(seconds % 60).toString().padStart(2, '0')}"
        }
    }
}

@Inject
internal class DefaultVoiceRecorderComponentFactory(
    private val recorder: AudioRecorder,
    private val player: AudioPlayer,
    private val joiner: AudioJoiner,
    private val microphone: MicrophoneAccess,
    private val drafts: VoiceDrafts,
) : VoiceRecorderComponent.Factory {
    override fun invoke(
        componentContext: ComponentContext,
        chat: ChatId,
        handsFree: Boolean,
        onOutput: (Output) -> Unit,
    ): VoiceRecorderComponent =
        DefaultVoiceRecorderComponent(componentContext, recorder, player, joiner, microphone, drafts, handsFree, onOutput)
}
