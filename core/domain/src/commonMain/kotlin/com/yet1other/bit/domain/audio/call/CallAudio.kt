package com.yet1other.bit.domain.audio.call

/**
 * The microphone, the speaker and the codec of this phone for a call (ADR-047 §2 and §5). Nothing of it is recorded.
 * Frames are those of [com.yet1other.bit.domain.audio.SpeechFormat]: 20 ms, mono, 16 kHz.
 */
interface CallAudio {
    /** False without an echo canceller: a call then begins on the earpiece. */
    val startsOnSpeaker: Boolean

    /** Whether this phone's encoder makes frames of exactly the size that [bitRate] means. Tries it once; slow. */
    suspend fun supports(bitRate: Int): Boolean

    /** Null: the phone gave none. */
    fun encoder(bitRate: Int): FrameEncoder?

    /** Null: the phone gave none. */
    fun decoder(): FrameDecoder?

    /**
     * Takes the sound of the phone until [CallLine.close], for a call or only to [listen]. Null: another app has it, or
     * this app may not use the microphone. Main-safe.
     */
    suspend fun open(listen: Boolean, speaker: Boolean): CallLine?
}
