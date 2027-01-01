package com.yet1other.bit.domain.audio.call

import kotlinx.coroutines.flow.Flow

/** The sound of the phone while a call has it. [play], [setSpeaker] and [close] are for any thread. */
interface CallLine {
    /**
     * A frame of the microphone each 20 ms, and the clock of the call: for each one a frame is played. Silence when the
     * line only listens. It completes when the phone takes the sound away, as for a phone call. Collected once.
     */
    val microphone: Flow<ShortArray>

    /** Adds a frame to what the speaker plays. Never waits: a frame that finds no room is dropped. */
    fun play(frame: ShortArray)

    /** The loudspeaker, or the earpiece. Headphones, when there are some, stay in use either way. */
    fun setSpeaker(on: Boolean)

    /** Gives the sound back. Safe to repeat. */
    fun close()
}
