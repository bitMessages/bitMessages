package com.yet1other.bit.messaging.group.model

import com.yet1other.bit.database.Group_chat
import com.yet1other.bit.database.Group_member
import com.yet1other.bit.database.group.model.GroupState
import com.yet1other.bit.transport.PeerId

/** A group as its rows are now. [people]: in the newest list, who left included. */
internal class GroupNow(val row: Group_chat, val people: List<Group_member>, val me: Int) {
    val chatId
        get() = row.chat_id

    val isMember
        get() = row.membership == GroupState.MEMBER

    val isMine
        get() = me == 0

    val creator: PeerId
        get() = PeerId.of(people.first().peer_id)

    private val byPeer = people.associateBy { PeerId.of(it.peer_id) }

    /** Null also for who left. */
    fun member(peer: PeerId): Group_member? = byPeer[peer]?.takeIf { it.left_epoch == null }

    /** The others an own text is for. */
    val joined: List<Group_member> = people.filter {
        it.idx.toInt() != me && it.joined_epoch != null && it.left_epoch == null
    }

    override fun toString(): String = "GroupNow(${people.size})"
}
