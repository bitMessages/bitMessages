package com.yet1other.bit.messaging.call.sound

import com.yet1other.bit.common.call.CallLimits
import com.yet1other.bit.common.state.MonotonicClock
import com.yet1other.bit.domain.audio.SpeechFormat
import com.yet1other.bit.domain.audio.call.CallAudio
import com.yet1other.bit.domain.audio.call.CallLine
import com.yet1other.bit.mesh.wire.TalkFrame
import com.yet1other.bit.messaging.call.TalkLeg
import com.yet1other.bit.transport.PeerId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * The sound of a call with one phone or several: each 20 ms of the microphone, every leg gives its next 20 ms, the
 * speaker plays all of them, and each leg gets everybody but itself (ADR-065). So the microphone is the one clock, and
 * nothing is decoded or encoded twice at a time. Every function is for any thread and runs in order in [scope], which
 * runs one coroutine at a time.
 */
internal class CallSound(
    private val scope: CoroutineScope,
    private val audio: CallAudio,
    private val clock: MonotonicClock,
    private val send: (PeerId, TalkFrame) -> Unit,
    private val report: (SoundReport) -> Unit,
) {
    private val legs = LinkedHashMap<TalkLeg, LegSound>()
    private val mixer = SpeechMixer()
    private val silence = ShortArray(SpeechFormat.FRAME_SAMPLES)
    private var line: CallLine? = null
    private var job: Job? = null
    private var muted = false
    private var speaker = false

    private val mutableLoudness = MutableStateFlow(0f)

    /** What the speaker plays now: 0 is silence, 1 is a loud voice. */
    val loudness: StateFlow<Float> = mutableLoudness.asStateFlow()

    /** Takes the microphone and the speaker. The legs can come before or after. */
    fun open(speaker: Boolean, muted: Boolean) {
        scope.launch {
            this@CallSound.speaker = speaker
            this@CallSound.muted = muted
            if (job == null) job = scope.launch { run() }
        }
    }

    /** [cipher] belongs to this object from now on. */
    fun add(leg: TalkLeg, cipher: TalkCipher) {
        scope.launch {
            val encoder = audio.encoder(CallLimits.CALL_BIT_RATE)
            val decoder = audio.decoder()
            if (encoder == null || decoder == null) {
                encoder?.close()
                decoder?.close()
                cipher.close()
                report(SoundReport.None)
            } else {
                legs.put(leg, LegSound(cipher, encoder, decoder, clock.nowMs()))?.close()
            }
        }
    }

    fun remove(leg: TalkLeg) {
        scope.launch { legs.remove(leg)?.close() }
    }

    fun close() {
        scope.launch {
            job?.cancel()
            job = null
            legs.values.forEach(LegSound::close)
            legs.clear()
        }
    }

    fun mute(on: Boolean) {
        scope.launch { muted = on }
    }

    fun speaker(on: Boolean) {
        scope.launch {
            speaker = on
            line?.setSpeaker(on)
        }
    }

    fun received(from: PeerId, frame: TalkFrame) {
        scope.launch {
            val leg = TalkLeg(from, frame.talkId)
            val sound = legs[leg] ?: return@launch
            val first = !sound.heard
            if (sound.received(frame, clock.nowMs()) && first) report(SoundReport.Heard(leg))
        }
    }

    private suspend fun run() {
        val watch = scope.launch { watch() }
        var taken: CallLine? = null
        try {
            val line = audio.open(listen = false, speaker) ?: return report(SoundReport.None)
            taken = line
            this.line = line
            line.setSpeaker(speaker)
            line.microphone.collect { line.play(tick(it)) }
            report(SoundReport.Taken)
        } finally {
            watch.cancel()
            taken?.close()
            this.line = null
            mutableLoudness.value = 0f
        }
    }

    /** What the speaker plays while the microphone heard [microphone]. */
    private fun tick(microphone: ShortArray): ShortArray {
        val own = if (muted) silence else microphone
        val heard = legs.mapValues { (_, leg) -> leg.pull() }
        mixer.clear()
        heard.values.forEach(mixer::add)
        val play = mixer.without(null)
        mixer.add(own)
        for ((leg, sound) in legs) {
            sound.push(mixer.without(heard[leg]))?.let { send(leg.peer, it) }
        }
        mutableLoudness.value = (SpeechMixer.level(play) / LOUD).coerceAtMost(1f)
        return play
    }

    private suspend fun watch() {
        while (true) {
            delay(WATCH_MS)
            val now = clock.nowMs()
            for ((leg, sound) in legs) {
                // Until the first sound, the time to connect counts.
                if (!sound.heard) continue
                val quiet = now - sound.heardAtMs
                if (quiet >= CallLimits.LOST_MS) report(SoundReport.Lost(leg))
                val weak = quiet >= CallLimits.WEAK_MS
                if (weak != sound.weak) {
                    sound.weak = weak
                    report(SoundReport.Weak(leg, weak))
                }
            }
        }
    }

    private companion object {
        const val WATCH_MS = 250L

        /** The level of a voice close to the microphone. */
        const val LOUD = 6_000f
    }
}
