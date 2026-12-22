package com.yet1other.bit.audio.wav

import kotlin.math.roundToInt

/** Changes the rate of mono samples; the Android Opus decoder gives 48 kHz and a note is kept at 16 kHz. */
object Resample {
    fun of(samples: ShortArray, from: Int, to: Int): ShortArray {
        require(from > 0 && to > 0)
        if (from == to || samples.isEmpty()) return samples
        // A whole step down averages each group, which also keeps what lies above the new limit from folding back.
        if (from > to && from % to == 0) {
            val step = from / to
            return ShortArray(samples.size / step) { i ->
                var sum = 0
                for (k in 0 until step) sum += samples[i * step + k]
                (sum.toDouble() / step).roundToInt().toShort()
            }
        }
        val count = (samples.size.toLong() * to / from).toInt()
        return ShortArray(count) { i ->
            val at = i.toDouble() * from / to
            val left = at.toInt().coerceAtMost(samples.size - 1)
            val right = (left + 1).coerceAtMost(samples.size - 1)
            val weight = at - left
            (samples[left] * (1 - weight) + samples[right] * weight).roundToInt().toShort()
        }
    }
}
