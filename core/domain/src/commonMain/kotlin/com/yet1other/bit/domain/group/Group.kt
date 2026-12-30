package com.yet1other.bit.domain.group

import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.domain.peer.Avatar
import com.yet1other.bit.domain.peer.InvisibleText
import com.yet1other.bit.domain.peer.Peer
import com.yet1other.bit.domain.peer.PeerId
import kotlinx.coroutines.flow.Flow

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

enum class GroupMembership {
    /** The question Join or Decline is open. No message of the group shows, and nothing can be written. */
    Invited,
    Member,

    /** The creator removed you: what you have stays to read, until [GroupRepository.leave]. */
    Removed,
}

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

/** Somebody for "New group" and "Add members". */
data class GroupCandidate(val peer: Peer, val reachable: Boolean, val obstacle: Obstacle? = null) {
    enum class Obstacle {
        /** Their version of the app knows no groups, or this phone has not heard yet which one they have. */
        NeedsUpdate,

        /** In the group, or invited. */
        AlreadyIn,
    }
}

/** How far an own message of a group got: [delivered] of [members], the others who had joined when it was sent. */
data class GroupDelivery(val delivered: Int, val members: Int)

/** Message info of an own message of a group: whether [peer] has it. */
data class GroupReceipt(val peer: Peer, val delivered: Boolean)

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

sealed interface CreateGroupResult {
    data class Created(val chat: ChatId) : CreateGroupResult

    /** The name, too many people, or one of them is no [GroupCandidate] without an obstacle. */
    data object Invalid : CreateGroupResult

    data object NotStored : CreateGroupResult
}

enum class GroupChangeResult {
    Done,

    /** As [CreateGroupResult.Invalid]. */
    Invalid,

    /** The group is not yours, or you are out of it. */
    NotAllowed,
    NotStored,
}

object GroupLimits {
    /** You included (ADR-061). A list of up to [MAX_LIST] from a later version is taken as it is. */
    const val MAX_MEMBERS = 50
    const val MAX_LIST = 255
    const val MAX_NAME_BYTES = 48

    /** They reorder what stands around the name. */
    private val DIRECTION = ('\u200E'..'\u200F') + ('\u202A'..'\u202E') + ('\u2066'..'\u2069') + '\u061C'

    /**
     * The name to store, or null when nothing visible is left of it or it is over [MAX_NAME_BYTES]. Line breaks and
     * controls become spaces, direction characters go. A list is taken only when its name is what this makes of it, so
     * every phone must come to the same: fixed tables only, nothing that depends on the Unicode version of the system
     * (no NFKC as in [com.yet1other.bit.domain.identity.Nickname]).
     */
    fun normalizeName(raw: String): String? {
        val name =
            raw.filterNot { it in DIRECTION }
                .map { if (it.isISOControl() || it == '\u2028' || it == '\u2029') ' ' else it }
                .joinToString("")
                .trim()
        return name.takeIf { hasVisible(it) && it.encodeToByteArray().size <= MAX_NAME_BYTES }
    }

    private fun hasVisible(name: String): Boolean {
        var i = 0
        while (i < name.length) {
            val pair = name[i].isHighSurrogate() && i + 1 < name.length && name[i + 1].isLowSurrogate()
            val point =
                if (pair) 0x10000 + ((name[i].code - 0xD800) shl 10) + (name[i + 1].code - 0xDC00) else name[i].code
            if (!name[i].isWhitespace() && !InvisibleText.contains(point)) return true
            i += if (pair) 2 else 1
        }
        return false
    }
}
