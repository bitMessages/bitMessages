package com.yet1other.bit.messaging.call.sound

import com.yet1other.bit.domain.audio.SpeechFormat
import kotlin.math.sqrt

/** Adds the sound of several people up. What is too loud for a sample stays at the loudest one. */
internal class SpeechMixer {
    private val sum = IntArray(SpeechFormat.FRAME_SAMPLES)

    fun clear() = sum.fill(0)

    fun add(frame: ShortArray) {
        for (i in 0 until minOf(sum.size, frame.size)) sum[i] += frame[i]
    }

    /** Everybody who was added, without [frame]: a person does not hear themselves. */
    fun without(frame: ShortArray?): ShortArray =
        ShortArray(sum.size) { i ->
            (sum[i] - (frame?.getOrNull(i) ?: 0)).coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }

    companion object {
        /** How loud a frame is: the root of its mean square, 0 to 32 768. */
        fun level(frame: ShortArray): Int {
            if (frame.isEmpty()) return 0
            var squares = 0L
            for (sample in frame) squares += sample * sample
            return sqrt(squares.toDouble() / frame.size).toInt()
        }
    }
}
