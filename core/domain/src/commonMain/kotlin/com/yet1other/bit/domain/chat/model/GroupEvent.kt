package com.yet1other.bit.domain.chat.model

import com.yet1other.bit.domain.peer.model.Peer

/** Only the creator does the first four; a person says the others about themselves. */
sealed interface GroupEvent {
    /** The first line of every group. */
    data class Created(val name: String) : GroupEvent {
        override fun toString(): String = "Created(***)"
    }

    data class Invited(val people: List<Peer>) : GroupEvent

    /** [you]: it was you, and the group ends here on this phone. */
    data class Removed(val person: Peer, val you: Boolean) : GroupEvent

    data class Renamed(val name: String) : GroupEvent {
        override fun toString(): String = "Renamed(***)"
    }

    /** The creator chose another avatar, or went back to the default; the line does not say which. */
    data object AvatarChanged : GroupEvent

    data object Joined : GroupEvent

    /** Also who declined. */
    data object Left : GroupEvent

    /** And hosts it. */
    data object CallStarted : GroupEvent
}
