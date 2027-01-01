package com.yet1other.bit.feature.call.question

import com.yet1other.bit.domain.peer.model.PeerName

/** What a sheet about a call says and asks. */
sealed interface CallQuestion {
    /** Before the system asks for the microphone. */
    data object Microphone : CallQuestion

    /** Refused: only the settings of the phone can change it. */
    data object MicrophoneOff : CallQuestion

    data class NotInRange(val name: PeerName) : CallQuestion

    data object MeshOff : CallQuestion

    /** Their app does not know calls yet. */
    data class NeedsUpdate(val name: PeerName) : CallQuestion

    data object PhoneCannot : CallQuestion

    /** There is a call already. [endsForAll]: this phone hosts it. [joins]: the new one goes on without this phone. */
    data class Leave(val with: CallWith, val endsForAll: Boolean = false, val joins: Boolean = false) : CallQuestion

    /** The call is long, and ends soon without an answer. */
    data object StillTalking : CallQuestion

    /** [StillTalking] on the phone that hosts the call of a group. */
    data object StillHosting : CallQuestion

    /** Before this phone hosts a call of the group [name]. */
    data class StartGroup(val name: String, val lowBattery: Boolean) : CallQuestion {
        override fun toString(): String = "StartGroup(***)"
    }

    /** The host leaves a call with others in it. */
    data object EndForEveryone : CallQuestion

    /** A call of a group that takes nobody else. */
    data object Full : CallQuestion

    /** Before the user hears the Live call, where somebody speaks. */
    data object ListenLive : CallQuestion

    /** [ListenLive] while nobody speaks. */
    data object OpenLive : CallQuestion

    /** Once, before the user first speaks in Live: everybody nearby can hear, know and record the voice. */
    data object TalkLive : CallQuestion
}
