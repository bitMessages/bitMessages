package com.yet1other.bit.domain.audio

/**
 * Between a recorder's WAV draft and the content a voice note carries (draft ADR-040 amendment 1), through this phone's
 * Opus ([SpeechCodec]).
 */
interface VoiceNoteFiles {
    /** The note in the draft at [draft]; null when it is not a recording this phone made, is too long or does not encode. */
    suspend fun encode(draft: String): EncodedVoice?

    /**
     * Writes [content], or the whole frames at its start (the parts that have arrived), as a WAV file at [target] for the
     * [AudioPlayer]. False when nothing could be decoded or written.
     */
    suspend fun decode(content: ByteArray, target: String): Boolean
}
