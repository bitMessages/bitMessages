package com.yet1other.bit.domain.group.model

import com.yet1other.bit.domain.peer.model.Peer

/**
 * [you]: this phone; [peer] is then your own name and avatar. [invitationArrived]: their phone has the invitation, so
 * "No answer yet" and not "Not reached yet"; null when they joined, or the group is not yours, as only its creator's
 * phone knows it.
 */
data class GroupMember(
    val peer: Peer,
    val you: Boolean,
    val creator: Boolean,
    val joined: Boolean,
    val reachable: Boolean,
    val invitationArrived: Boolean? = null,
)
