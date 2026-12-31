package com.yet1other.bit.domain.group.model

import com.yet1other.bit.domain.peer.model.Peer

/** Somebody for "New group" and "Add members". */
data class GroupCandidate(val peer: Peer, val reachable: Boolean, val obstacle: Obstacle? = null) {
    enum class Obstacle {
        /** Their version of the app knows no groups, or this phone has not heard yet which one they have. */
        NeedsUpdate,

        /** In the group, or invited. */
        AlreadyIn,
    }
}
