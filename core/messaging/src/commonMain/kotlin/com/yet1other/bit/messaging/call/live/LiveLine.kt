package com.yet1other.bit.messaging.call.live

/** What the Live call needs of the microphone and the speaker. */
internal sealed interface LiveLine {
    /** No sound, from this moment on. */
    data object Silence : LiveLine

    /** Nobody speaks. The last words of a talk that just ended are still heard. */
    data object Pause : LiveLine

    /** The sound of the talk [id] of somebody else. */
    data class Hear(val id: Long) : LiveLine

    /** The turn of the user. Nothing is heard meanwhile. */
    data object Speak : LiveLine
}
