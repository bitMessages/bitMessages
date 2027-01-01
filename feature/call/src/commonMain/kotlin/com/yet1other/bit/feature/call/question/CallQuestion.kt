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

    /** There is a call with [name] already. */
    data class Leave(val name: PeerName) : CallQuestion

    /** The call is long, and ends soon without an answer. */
    data object StillTalking : CallQuestion
}
