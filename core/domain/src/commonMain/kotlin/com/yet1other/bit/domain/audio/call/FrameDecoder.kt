package com.yet1other.bit.domain.audio.call

/** The other way of [FrameEncoder]. Used by one coroutine at a time. */
interface FrameDecoder {
    /** 20 ms of sound; null: none yet, or [frame] is broken. A decoder may run a few frames late. */
    fun decode(frame: ByteArray): ShortArray?

    /** Safe to repeat. */
    fun close()
}
