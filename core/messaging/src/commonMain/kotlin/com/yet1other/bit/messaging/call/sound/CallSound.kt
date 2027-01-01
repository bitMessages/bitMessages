package com.yet1other.bit.messaging.call.sound

import com.yet1other.bit.common.call.CallLimits
import com.yet1other.bit.common.call.LossMeter
import com.yet1other.bit.common.state.MonotonicClock
import com.yet1other.bit.domain.audio.SpeechFormat
import com.yet1other.bit.domain.audio.call.CallAudio
import com.yet1other.bit.domain.audio.call.CallLine
import com.yet1other.bit.mesh.wire.TalkFrame
import com.yet1other.bit.messaging.call.TalkLeg
import com.yet1other.bit.transport.PeerId
import com.yet1other.bit.transport.SpeechSendResult
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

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
    private val send: (PeerId, TalkFrame) -> SpeechSendResult,
    private val report: (SoundReport) -> Unit,
) {
    private val legs = LinkedHashMap<TalkLeg, LegSound>()
    private val mixer = SpeechMixer()
    private val silence = ShortArray(SpeechFormat.FRAME_SAMPLES)
    private var line: CallLine? = null
    private var job: Job? = null
    private var muted = false
    private var speaker = false

    /** This phone hosts a call in a group: it has the first place, and says to each who speaks. */
    private var hosts = false
    private val places = SpeakingPlaces()
    private val loss = LossMeter(CallLimits.HOST_LOSS_WINDOW_MS, CallLimits.HOST_MAX_LOSS_PERCENT)
    private var crowded = false

    private val mutableLoudness = MutableStateFlow(0f)

    /** What the speaker plays now: 0 is silence, 1 is a loud voice. */
    val loudness: StateFlow<Float> = mutableLoudness.asStateFlow()

    private val mutableSpeaking = MutableStateFlow(0)

    /** Who speaks in the call of a group, one bit for each place. */
    val speaking: StateFlow<Int> = mutableSpeaking.asStateFlow()

    /** Takes the microphone and the speaker. The legs can come before or after. */
    fun open(speaker: Boolean, muted: Boolean, hosts: Boolean = false) {
        scope.launch {
            this@CallSound.hosts = hosts
            this@CallSound.speaker = speaker
            this@CallSound.muted = muted
            val before = job
            if (before?.isActive == true) return@launch
            job = scope.launch {
                // The phone gives its sound to one line at a time.
                withContext(NonCancellable) { before?.join() }
                ensureActive()
                run()
            }
        }
    }

    /**
     * [cipher] belongs to this object from now on. [place]: of the peer, in a call of a group that this phone hosts.
     */
    fun add(leg: TalkLeg, cipher: TalkCipher, place: Int? = null) {
        scope.launch {
            val encoder = audio.encoder(CallLimits.CALL_BIT_RATE)
            val decoder = audio.decoder()
            if (encoder == null || decoder == null) {
                encoder?.close()
                decoder?.close()
                cipher.close()
                report(SoundReport.None)
            } else {
                legs.put(leg, LegSound(cipher, encoder, decoder, place, clock.nowMs()))?.close()
            }
        }
    }

    fun remove(leg: TalkLeg) {
        scope.launch {
            val sound = legs.remove(leg) ?: return@launch
            sound.place?.let(places::left)
            sound.close()
        }
    }

    fun close() {
        scope.launch {
            job?.cancel()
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
            val line = audio.openToTheEnd(listen = false, speaker) ?: return report(SoundReport.None)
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
            mutableSpeaking.value = 0
        }
    }

    /** What the speaker plays while the microphone heard [microphone]. */
    private fun tick(microphone: ShortArray): ShortArray {
        val own = if (muted) silence else microphone
        val heard = legs.mapValues { (_, leg) -> leg.pull() }
        mutableSpeaking.value = speaking(own, heard)
        mixer.clear()
        heard.values.forEach(mixer::add)
        val play = mixer.without(null)
        mixer.add(own)
        for ((leg, sound) in legs) {
            val packet = sound.push(mixer.without(heard[leg]), if (hosts) mutableSpeaking.value else 0) ?: continue
            val sent = send(leg.peer, packet)
            if (sent != SpeechSendResult.LinkGone) loss.sent(sent == SpeechSendResult.DroppedOldest, clock.nowMs())
        }
        mutableLoudness.value = SpeechMixer.loudness(play)
        return play
    }

    private fun speaking(own: ShortArray, heard: Map<TalkLeg, ShortArray>): Int {
        if (!hosts) return legs.values.fold(0) { all, leg -> all or leg.speaking }
        val now = clock.nowMs()
        places.heard(HOST_PLACE, own, now)
        for ((leg, sound) in legs) sound.place?.let { places.heard(it, heard.getValue(leg), now) }
        return places.at(now)
    }

    private suspend fun watch() {
        while (true) {
            delay(WATCH_MS)
            val now = clock.nowMs()
            if (hosts && loss.isOver(now) != crowded) {
                crowded = !crowded
                report(SoundReport.Crowded(crowded))
            }
            for ((leg, sound) in legs) {
                // Until the first sound, the time to connect counts; a host gives nobody that.
                if (!sound.heard && sound.place == null) continue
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

    companion object {
        /** In a call of a group: of the phone that hosts it. */
        const val HOST_PLACE = 0

        private const val WATCH_MS = 250L
    }
}
