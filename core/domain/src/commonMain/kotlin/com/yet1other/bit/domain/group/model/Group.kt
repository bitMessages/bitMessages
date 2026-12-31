package com.yet1other.bit.domain.group.model

import com.yet1other.bit.domain.group.GroupRepository
import com.yet1other.bit.domain.peer.model.Avatar
import com.yet1other.bit.domain.peer.model.Peer

/** The members page. */
data class Group(
    val summary: GroupSummary,
    /**
     * You made it: only then [GroupRepository.add], [GroupRepository.remove], [GroupRepository.rename] and
     * [GroupRepository.setAvatar] do anything.
     */
    val yours: Boolean,
    /** The creator first, then by name; you included. */
    val members: List<GroupMember>,
    /** The avatar made from the group's id: "Use default" in the picker. */
    val defaultAvatar: Avatar,
    /**
     * The creator when they left, else null: nobody can be added or removed any more. They are not in [members] then.
     */
    val creatorWhoLeft: Peer? = null,
)
