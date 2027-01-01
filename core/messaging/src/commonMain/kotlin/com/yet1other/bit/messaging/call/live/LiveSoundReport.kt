package com.yet1other.bit.messaging.call.live

/** What the sound of the Live call tells its rules. */
internal sealed interface LiveSoundReport {
    /** The microphone is on: the turn can begin. */
    data object Microphone : LiveSoundReport

    /** There is no microphone or no codec for the turn. */
    data object NoMicrophone : LiveSoundReport

    /** How the talk [id] is heard. */
    data class Heard(val id: Long, val quality: Quality) : LiveSoundReport

    /** The phone took the sound away. */
    data object Taken : LiveSoundReport

    enum class Quality {
        Good,
        Weak,
        Lost,
    }
}
