package com.yet1other.bit.domain.audio

/**
 * The phone's own Opus (ADR-047 §2): `MediaCodec` `audio/opus` on Android, `AVAudioConverter` with `kAudioFormatOpus` on
 * iOS; kopus stays in reserve and would replace only the implementations in core:audio. Voice notes encode and decode a
 * whole note at once; live talk (ADR-047, W7) adds a frame-by-frame form beside these.
 */
interface SpeechCodec {
    /**
     * The Opus frames of [pcm] (mono 16-bit at [SpeechFormat.SAMPLE_RATE]): one per [SpeechFormat.FRAME_SAMPLES]
     * samples, the last padded with silence, and on some encoders one more for the end of the sound (Apple's gives 51
     * for one second); null when this phone's encoder failed.
     */
    suspend fun encode(pcm: ShortArray): List<ByteArray>?

    /** The samples of [frames], mono 16-bit at [SpeechFormat.SAMPLE_RATE]; null when the decoder failed. */
    suspend fun decode(frames: List<ByteArray>): ShortArray?
}

/** The Opus settings of ADR-047 §2, shared by voice notes and live talk. */
object SpeechFormat {
    const val SAMPLE_RATE = 16_000
    const val FRAME_MS = 20
    const val FRAME_SAMPLES = SAMPLE_RATE * FRAME_MS / 1_000

    /** Constant, so a frame is 30 B and its size tells nothing of what is said. */
    const val BIT_RATE = 12_000
}
