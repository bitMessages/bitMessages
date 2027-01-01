package com.yet1other.bit.audio.call

import com.yet1other.bit.domain.audio.SpeechFormat

/**
 * Cuts a stream of mono samples of [rate] into frames of [SpeechFormat]. Each sample of a frame is the average of the
 * sound in its time, which also keeps what lies above the new limit from folding back. Not thread-safe.
 */
internal class SpeechFrames(private val rate: Int) {
    private val ready = ArrayDeque<ShortArray>()
    private var frame = ShortArray(SpeechFormat.FRAME_SAMPLES)
    private var size = 0

    /** The sample that is not full yet: a sample that comes weighs the new rate, a full one weighs [rate]. */
    private var sum = 0L
    private var weight = 0

    init {
        require(rate > 0)
    }

    fun add(sample: Short) {
        var left = SpeechFormat.SAMPLE_RATE
        while (left > 0) {
            val part = minOf(left, rate - weight)
            sum += sample.toLong() * part
            weight += part
            left -= part
            if (weight == rate) put((sum / rate).toShort())
        }
    }

    private fun put(sample: Short) {
        sum = 0
        weight = 0
        frame[size++] = sample
        if (size < frame.size) return
        if (ready.size == MAX_READY) ready.removeFirst()
        ready += frame
        frame = ShortArray(SpeechFormat.FRAME_SAMPLES)
        size = 0
    }

    /** The oldest whole frame; null: there is none yet. */
    fun next(): ShortArray? = ready.removeFirstOrNull()

    private companion object {
        /** 200 ms that nobody took: older sound is worth nothing in a call. */
        const val MAX_READY = 10
    }
}
