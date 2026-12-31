package com.yet1other.bit.domain.group.model

import com.yet1other.bit.domain.group.GroupLimits
import com.yet1other.bit.domain.peer.model.Avatar
import com.yet1other.bit.domain.peer.model.Peer

/**
 * A group for its rows and its header (ADR-061). It is a chat, so everything else goes through
 * [com.yet1other.bit.domain.chat.ChatRepository].
 */
data class GroupSummary(
    /** Within [GroupLimits.normalizeName]; the creator's words, so safe to show and nothing more. */
    val name: String,
    /** Everybody in the list, you and those who have not joined yet included. */
    val members: Int,
    /** Those of [members] whose invitation is open: "1 member · 3 invited". */
    val invited: Int,
    /** Other members this phone can reach now, over any number of hops. */
    val reachable: Int,
    val membership: GroupMembership,
    /**
     * The one its creator chose, else the one made from the group's id; always one this build can draw. Of
     * [Avatar.Letter] the letter is the first of [name].
     */
    val avatar: Avatar,
    /**
     * Who asks, while [membership] is [GroupMembership.Invited]; else null. The name of a group is its creator's words,
     * so whoever shows an invitation says whose it is.
     */
    val inviter: Peer? = null,
) {
    /** Without the name: logs may print it. */
    override fun toString(): String = "GroupSummary(***)"
}
