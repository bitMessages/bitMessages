package com.yet1other.bit.domain.audio

/**
 * The codec byte a voice note's FILE_OFFER carries (ADR-040). An id never changes meaning: a better codec gets a new
 * id. 0 is invalid, and an id this build does not know reads as null, which the chat shows as a note that needs an
 * update rather than a failure.
 */
enum class VoiceCodec(val id: Int) {
    /** AAC-LC in an MPEG-4 (.m4a) file, recorded and played by both platforms' own APIs. */
    AacLcMp4(1),
    ;

    companion object {
        /** The codec for [id], or null when the id is 0 or one this build does not know. */
        fun of(id: Int): VoiceCodec? = entries.firstOrNull { it.id == id }
    }
}
