package com.yet1other.bit.domain.audio

/**
 * One voice-note format on both phones, so each plays the other's files (ADR-040): [CODEC], mono speech at 16 kHz
 * and 16 kbit/s, at most 60 s, so a note stays near 120 KB.
 */
object VoiceFormat {
    /** The codec these settings record; its id goes in the FILE_OFFER. */
    val CODEC = VoiceCodec.AacLcMp4
    const val SAMPLE_RATE = 16_000
    const val CHANNELS = 1
    const val BIT_RATE = 16_000
    const val MAX_MS = 60_000L
    const val EXTENSION = "m4a"
}
