package com.yet1other.bit.audio.call

import com.yet1other.bit.domain.audio.SpeechFormat
import kotlin.concurrent.Volatile
import kotlinx.cinterop.CPointer
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.FloatVar
import kotlinx.cinterop.get
import kotlinx.cinterop.pointed
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.set
import platform.AVFAudio.AVAudioEngine
import platform.AVFAudio.AVAudioFormat
import platform.AVFAudio.AVAudioSinkNode
import platform.AVFAudio.AVAudioSourceNode
import platform.AVFAudio.rate
import platform.AVFAudio.sampleRate
import platform.AVFAudio.startAndReturnError
import platform.AVFAudio.stop
import platform.CoreAudioTypes.AudioBufferList

/**
 * AVAudioEngine with the phone's voice processing, which takes the echo out. The microphone and the speaker meet the
 * rest of the app in two [SampleRing]s, since the engine asks for samples on the phone's sound thread. Without
 * [listensOnly] it takes the microphone. Used by one thread at a time; [play] and [next] are for any.
 */
@OptIn(ExperimentalForeignApi::class)
internal class SpeechEngine(private val listensOnly: Boolean) {

    /** The microphone as the phone gives it, which changes with the headphones. */
    private class Heard(rate: Int) {
        val ring = SampleRing(RING)
        val frames = SpeechFrames(rate)
    }

    private val engine = AVAudioEngine()
    private val output = SampleRing(RING)
    private val format =
        AVAudioFormat(standardFormatWithSampleRate = SpeechFormat.SAMPLE_RATE.toDouble(), channels = 1u)
    private val source =
        AVAudioSourceNode(
            format = format,
            renderBlock = { _, _, count, buffers ->
                render(count.toInt(), buffers)
                0
            },
        )
    private var sink: AVAudioSinkNode? = null
    @Volatile private var heard: Heard? = null

    init {
        // A little silence first, so that a frame that comes late is not missed.
        output.write(FIRST) { 0 }
        engine.attachNode(source)
        engine.connect(source, to = engine.mainMixerNode, format = format)
    }

    /** Also again, after the phone stopped the engine because headphones came or went. False: it does not run. */
    fun start(): Boolean {
        if (!listensOnly && !connectMicrophone()) return false
        engine.prepare()
        return engine.startAndReturnError(null)
    }

    private fun connectMicrophone(): Boolean {
        val input = engine.inputNode
        if (!input.voiceProcessingEnabled && !input.setVoiceProcessingEnabled(true, error = null)) return false
        val given = input.outputFormatForBus(0u)
        if (given.sampleRate <= 0.0 || given.channelCount == 0u) return false
        sink?.let(engine::detachNode)
        val now = Heard(given.sampleRate.toInt())
        val node =
            AVAudioSinkNode(
                receiverBlock = { _, count, buffers ->
                    capture(now.ring, count.toInt(), buffers)
                    0
                },
            )
        engine.attachNode(node)
        engine.connect(input, to = node, format = given)
        sink = node
        heard = now
        return true
    }

    /** On the sound thread: nothing here waits. */
    private fun capture(ring: SampleRing, count: Int, buffers: CPointer<AudioBufferList>?) {
        val samples = buffers?.samples() ?: return
        ring.write(count) { (samples[it] * SCALE).toInt().coerceIn(MIN, MAX).toShort() }
    }

    /** On the sound thread: nothing here waits. */
    private fun render(count: Int, buffers: CPointer<AudioBufferList>?) {
        val samples = buffers?.samples() ?: return
        val given = output.read(count) { i, sample -> samples[i] = sample / SCALE }
        for (i in given until count) samples[i] = 0f
    }

    private fun CPointer<AudioBufferList>.samples(): CPointer<FloatVar>? = pointed.mBuffers[0].mData?.reinterpret()

    /** Never waits: a frame is dropped when too many are ahead of it. */
    fun play(frame: ShortArray) {
        if (output.size <= AHEAD) output.write(frame.size) { frame[it] }
    }

    /** The next 20 ms of the microphone; null: not there yet. */
    fun next(): ShortArray? {
        val heard = heard ?: return null
        heard.ring.read(RING) { _, sample -> heard.frames.add(sample) }
        return heard.frames.next()
    }

    fun owns(notified: Any?): Boolean = notified == engine

    fun stop() = engine.stop()

    private companion object {
        /** More than 80 ms at 48 kHz. */
        const val RING = 4_096
        const val FIRST = 2 * SpeechFormat.FRAME_SAMPLES
        const val AHEAD = 6 * SpeechFormat.FRAME_SAMPLES
        const val SCALE = 32_768f
        const val MIN = Short.MIN_VALUE.toInt()
        const val MAX = Short.MAX_VALUE.toInt()
    }
}
