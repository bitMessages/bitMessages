package com.yet1other.bit.messaging.call.sound

import com.yet1other.bit.messaging.call.TalkLeg

/** What the sound of a call tells its rules. */
internal sealed interface SoundReport {
    /** The first sound of the leg. */
    data class Heard(val leg: TalkLeg) : SoundReport

    data class Weak(val leg: TalkLeg, val on: Boolean) : SoundReport

    data class Lost(val leg: TalkLeg) : SoundReport

    /** There is no microphone, speaker or codec for the call. */
    data object None : SoundReport

    /** The phone took them away. */
    data object Taken : SoundReport
}
