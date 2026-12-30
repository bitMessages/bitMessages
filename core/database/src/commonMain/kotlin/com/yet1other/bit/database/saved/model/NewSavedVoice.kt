package com.yet1other.bit.database.saved.model

/**
 * The voice of a Saved note (ADR-052 amendment 1): [data] is the whole note in [codec], at most [MAX_BYTES]; [waveform]
 * its 1..64 bars. It stays on this phone and an emergency wipe always erases it.
 */
class NewSavedVoice(val codec: Long, val durationMs: Long, val waveform: ByteArray, val data: ByteArray) {
    companion object {
        /**
         * The CHECK of `saved_voice.data`: 93 KiB, 60 s of Opus at 12 kbit/s with its length bytes and room to spare.
         */
        const val MAX_BYTES = 93 * 1024
    }
}
