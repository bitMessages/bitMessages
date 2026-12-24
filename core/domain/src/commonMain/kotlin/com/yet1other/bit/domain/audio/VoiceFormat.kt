package com.yet1other.bit.domain.audio

/**
 * One voice-note format on both phones (ADR-040, draft amendment 1). The recorder writes a draft of mono 16-bit PCM
 * at 16 kHz in WAV, which both phones play and Record more joins by copying samples; when the note is sent it is
 * encoded to [CODEC], about 1.5 KB a second, at most 60 s.
 */
object VoiceFormat {
    /** The codec a note is sent in; its id goes in the MEDIA_MESSAGE. */
    val CODEC = VoiceCodec.OpusFrames
    const val SAMPLE_RATE = 16_000
    const val CHANNELS = 1
    const val BITS = 16
    const val MAX_MS = 60_000L
    const val EXTENSION = "wav"
}
