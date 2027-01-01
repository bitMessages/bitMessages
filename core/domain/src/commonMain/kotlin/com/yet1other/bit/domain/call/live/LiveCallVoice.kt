package com.yet1other.bit.domain.call.live

import com.yet1other.bit.domain.peer.model.PeerId

/** What goes on in the Live call: one person speaks at a time. */
sealed interface LiveCallVoice {
    /** [pauseUntilMs]: after a turn others go first, until then (monotonic clock). */
    data class Nobody(val pauseUntilMs: Long, val noMicrophone: Boolean = false) : LiveCallVoice

    /** The user wants to speak, and the microphone comes on. */
    data object Starting : LiveCallVoice

    /** The user speaks. It ends by itself at [untilMs] (monotonic clock). */
    data class Mine(val untilMs: Long) : LiveCallVoice

    /** [wasFirst]: the user began to speak at the same time and gave way. */
    data class Theirs(val peer: PeerId, val sound: LiveCallSound, val wasFirst: Boolean) : LiveCallVoice
}
