package com.yet1other.bit.audio.wav

/** Mono 16-bit samples at [sampleRate]. */
class Pcm(val samples: ShortArray, val sampleRate: Int) {
    val durationMs: Long
        get() = samples.size * 1_000L / sampleRate
}
