package com.yet1other.bit.messaging.call.live

import com.yet1other.bit.common.call.CallLimits
import com.yet1other.bit.common.call.LossMeter
import com.yet1other.bit.common.state.MonotonicClock
import com.yet1other.bit.domain.audio.SpeechFormat
import com.yet1other.bit.domain.audio.call.CallAudio
import com.yet1other.bit.domain.audio.call.CallLine
import com.yet1other.bit.domain.audio.call.FrameDecoder
import com.yet1other.bit.domain.audio.call.FrameEncoder
import com.yet1other.bit.mesh.live.LiveSound
import com.yet1other.bit.mesh.wire.LiveVoice
import com.yet1other.bit.messaging.call.live.LiveSoundReport.Quality
import com.yet1other.bit.messaging.call.sound.GapFiller
import com.yet1other.bit.messaging.call.sound.JitterBuffer
import com.yet1other.bit.messaging.call.sound.SpeechMixer
import com.yet1other.bit.messaging.call.sound.openToTheEnd
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * The sound of the Live call: the microphone or the speaker, never both, and neither while nobody speaks. Every
 * function is for any thread and runs in order in [scope], which runs one coroutine at a time.
 */
internal class LiveCallAudio(
    private val scope: CoroutineScope,
    private val audio: CallAudio,
    private val clock: MonotonicClock,
    private val send: (ByteArray) -> Unit,
    private val report: (LiveSoundReport) -> Unit,
) {
    private var job: Job? = null
    private var ear: Ear? = null
    private var line: CallLine? = null
    private var onSpeaker = true

    private val mutableLoudness = MutableStateFlow(0f)
    val loudness: StateFlow<Float> = mutableLoudness.asStateFlow()

    fun change(line: LiveLine) {
        scope.launch {
            val before = job
            val new = (line as? LiveLine.Hear)?.let { Ear(it.id, clock.nowMs()) }
            if (line != LiveLine.Pause) ear = new
            val hasLastWords = line == LiveLine.Pause && ear != null
            job = scope.launch {
                try {
                    if (hasLastWords) withTimeoutOrNull(LAST_WORDS_MS) { before?.join() }
                } finally {
                    // The phone gives its sound to one line at a time. Also when the next change comes meanwhile.
                    withContext(NonCancellable) { before?.cancelAndJoin() }
                }
                ensureActive()
                if (new != null) hear(new) else if (line == LiveLine.Speak) speak()
            }
        }
    }

    fun speaker(on: Boolean) {
        scope.launch {
            onSpeaker = on
            line?.setSpeaker(on)
        }
    }

    fun received(sound: LiveSound) {
        scope.launch { ear?.takeIf { it.id == sound.talkId }?.received(sound, clock.nowMs()) }
    }

    private suspend fun speak() {
        val line = if (audio.supports(CallLimits.LIVE_BIT_RATE)) audio.openToTheEnd(listen = false, onSpeaker) else null
        val encoder = line?.let { audio.encoder(CallLimits.LIVE_BIT_RATE) }
        try {
            if (line == null || encoder == null) return report(LiveSoundReport.NoMicrophone)
            // The turn can be over before the microphone is there.
            currentCoroutineContext().ensureActive()
            report(LiveSoundReport.Microphone)
            val mouth = Mouth(encoder)
            line.microphone.collect { frame ->
                showLoudness(frame)
                mouth.take(frame)?.let(send)
            }
            report(LiveSoundReport.Taken)
        } finally {
            encoder?.close()
            line?.close()
            mutableLoudness.value = 0f
        }
    }

    private suspend fun hear(ear: Ear) {
        val decoder = audio.decoder() ?: return
        var taken: CallLine? = null
        try {
            val line = openToHear()
            taken = line
            this.line = line
            // It could be changed while the line opened.
            line.setSpeaker(onSpeaker)
            line.microphone.collect {
                val frame = ear.next(decoder)
                showLoudness(frame)
                line.play(frame)
                ear.judge(clock.nowMs())?.let { report(LiveSoundReport.Heard(ear.id, it)) }
            }
            report(LiveSoundReport.Taken)
        } finally {
            decoder.close()
            taken?.close()
            line = null
            mutableLoudness.value = 0f
        }
    }

    private suspend fun openToHear(): CallLine {
        while (true) {
            audio.openToTheEnd(listen = true, onSpeaker)?.let {
                return it
            }
            // Another app has the sound for the moment.
            delay(AGAIN_MS)
        }
    }

    private fun showLoudness(frame: ShortArray) {
        mutableLoudness.value = SpeechMixer.loudness(frame)
    }

    /** Puts the frames of the microphone into packets. */
    private class Mouth(private val encoder: FrameEncoder) {
        private val ready = ArrayList<ByteArray>(CallLimits.FRAMES_PER_PACKET)

        /** Not null each time a packet is full. */
        fun take(frame: ShortArray): ByteArray? {
            ready += encoder.encode(frame)?.takeIf { it.size == FRAME_SIZE } ?: return null
            if (ready.size < CallLimits.FRAMES_PER_PACKET) return null
            val packet = ByteArray(LiveVoice.SOUND_SIZE)
            ready.forEachIndexed { i, bytes -> bytes.copyInto(packet, i * FRAME_SIZE) }
            ready.clear()
            return packet
        }
    }

    /** The talk [id] on its way to the speaker. */
    private class Ear(val id: Long, now: Long) {
        private val buffer =
            JitterBuffer(CallLimits.LIVE_JITTER_START_MS, CallLimits.JITTER_START_MS, CallLimits.LIVE_JITTER_MAX_MS)
        private val gaps = GapFiller()
        private val loss = LossMeter(CallLimits.LIVE_LOSS_WINDOW_MS, CallLimits.LIVE_WEAK_LOSS_PERCENT)
        private var heardAtMs = now
        private var hasBegun = false
        private var missed = false
        private var quality = Quality.Good

        fun received(sound: LiveSound, now: Long) {
            heardAtMs = now
            val frames =
                List(CallLimits.FRAMES_PER_PACKET) { i ->
                    sound.sound.copyOfRange(i * FRAME_SIZE, (i + 1) * FRAME_SIZE)
                }
            buffer.put(sound.number.toLong(), frames)
        }

        /** The next 20 ms. */
        fun next(decoder: FrameDecoder): ShortArray {
            val taken = buffer.next() as? JitterBuffer.Taken.Frame
            val pcm = taken?.let { decoder.decode(it.bytes) }?.takeIf { it.size == SpeechFormat.FRAME_SAMPLES }
            if (pcm == null) return gaps.fill().also { missed = true }
            missed = false
            hasBegun = true
            gaps.heard(pcm)
            return pcm
        }

        /** After [next]. Null: as before. */
        fun judge(now: Long): Quality? {
            if (hasBegun) loss.sent(dropped = missed, now)
            val new =
                when {
                    now - heardAtMs >= CallLimits.WEAK_MS -> Quality.Lost
                    loss.isOver(now) -> Quality.Weak
                    else -> Quality.Good
                }
            if (new == quality) return null
            quality = new
            return new
        }
    }

    private companion object {
        const val FRAME_SIZE = LiveVoice.SOUND_SIZE / CallLimits.FRAMES_PER_PACKET

        const val AGAIN_MS = 500L

        /** What the buffer holds at the end of a talk. */
        const val LAST_WORDS_MS = CallLimits.LIVE_JITTER_MAX_MS.toLong()
    }
}
