package com.yet1other.bit.domain.audio

/** The Opus settings of ADR-047 §2, shared by voice notes and live talk. */
object SpeechFormat {
    const val SAMPLE_RATE = 16_000
    const val FRAME_MS = 20
    const val FRAME_SAMPLES = SAMPLE_RATE * FRAME_MS / 1_000

    /** Constant, so a frame is 30 B and its size tells nothing of what is said. */
    const val BIT_RATE = 12_000
}
