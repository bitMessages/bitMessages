package com.yet1other.bit.domain.group

import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.domain.group.model.CreateGroupResult
import com.yet1other.bit.domain.group.model.Group
import com.yet1other.bit.domain.group.model.GroupCandidate
import com.yet1other.bit.domain.group.model.GroupChangeResult
import com.yet1other.bit.domain.group.model.GroupMembership
import com.yet1other.bit.domain.peer.model.Avatar
import com.yet1other.bit.domain.peer.model.PeerId
import kotlinx.coroutines.flow.Flow

/**
 * Groups beside their chats, as [com.yet1other.bit.domain.live.LiveAreaRepository] for the Live area. Each call returns
 * when it is stored; the other phones hear of it as they come into reach.
 */
interface GroupRepository {
    /** Null when [chat] is no group or is gone. */
    fun group(chat: ChatId): Flow<Group?>

    /**
     * People this phone has the keys of and who are not blocked, those in reach first. [chat]: to add to it; null for a
     * new group.
     */
    fun candidates(chat: ChatId?): Flow<List<GroupCandidate>>

    /**
     * You are a member of some group with [peer] in it, who has not left: then they see what you write there, blocked
     * or not. Also when they have not answered the invitation yet, as they can read from it on. Your own open
     * invitations do not count. Throws when it cannot be read.
     */
    suspend fun sharesGroupWith(peer: PeerId): Boolean

    /**
     * Makes the group and invites [members], who may be empty. [avatar]: null when nothing was chosen, then it has the
     * one made from its id.
     */
    suspend fun create(name: String, avatar: Avatar?, members: Set<PeerId>): CreateGroupResult

    /** Invites [members] together: one new key for the group, however many they are. */
    suspend fun add(chat: ChatId, members: Set<PeerId>): GroupChangeResult

    /** Also takes back an invitation that nobody answered. */
    suspend fun remove(chat: ChatId, member: PeerId): GroupChangeResult

    suspend fun rename(chat: ChatId, name: String): GroupChangeResult

    /**
     * Null: back to the one made from the group's id. Like a new name it needs no new key, and the chat gets a line of
     * it.
     */
    suspend fun setAvatar(chat: ChatId, avatar: Avatar?): GroupChangeResult

    /**
     * The answer to [GroupMembership.Invited]. What was written since the invitation shows then. False when it is over:
     * the creator took it back.
     */
    suspend fun join(chat: ChatId): Boolean

    /**
     * The chat goes from this phone; when you had been in the group before, it is back at [GroupMembership.Removed]
     * with what you have of it.
     */
    suspend fun decline(chat: ChatId)

    /**
     * You are out and the chat goes from this phone, with its messages. A group of yours stays for the others, but
     * nobody can add or remove any more. After [GroupMembership.Removed] it only clears the chat away.
     */
    suspend fun leave(chat: ChatId)
}
