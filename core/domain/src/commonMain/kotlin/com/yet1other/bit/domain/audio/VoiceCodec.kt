package com.yet1other.bit.domain.audio

/**
 * The codec byte a voice note carries: in its MEDIA_MESSAGE (draft ADR-040 amendment 1), first planned for FILE_OFFER (ADR-040). An id never changes meaning: a better codec gets a new
 * id. 0 is invalid, and an id this build does not know reads as null, which the chat shows as a note that needs an
 * update rather than a failure.
 */
enum class VoiceCodec(val id: Int) {
    /** AAC-LC in an MPEG-4 (.m4a) file: the first plan of ADR-040, never sent. The id stays taken. */
    AacLcMp4(1),

    /**
     * Opus at 16 kHz, mono, 12 kbit/s constant, 20 ms frames (the settings of ADR-047 §2); the content is the frames in
     * order, each `length(1) ‖ frame`, with no container (draft ADR-040 amendment 1).
     */
    OpusFrames(2),
    ;

    companion object {
        /** The codec for [id], or null when the id is 0 or one this build does not know. */
        fun of(id: Int): VoiceCodec? = entries.firstOrNull { it.id == id }
    }
}
