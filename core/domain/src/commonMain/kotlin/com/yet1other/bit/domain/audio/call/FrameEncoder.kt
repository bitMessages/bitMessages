package com.yet1other.bit.domain.audio.call

/** Opus for one person's sound, frame by frame. Used by one coroutine at a time. */
interface FrameEncoder {
    /** The oldest frame that is ready; null: none yet, or the encoder failed. An encoder may run a few frames late. */
    fun encode(pcm: ShortArray): ByteArray?

    /** Safe to repeat. */
    fun close()
}
