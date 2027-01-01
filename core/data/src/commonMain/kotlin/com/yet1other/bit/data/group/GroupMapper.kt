package com.yet1other.bit.data.group

import com.yet1other.bit.common.bytes.toHex
import com.yet1other.bit.crypto.DefaultAvatar
import com.yet1other.bit.data.peer.peerOf
import com.yet1other.bit.data.peer.toDomain
import com.yet1other.bit.database.Candidates
import com.yet1other.bit.database.GroupDetails
import com.yet1other.bit.database.GroupHeader
import com.yet1other.bit.database.GroupMessagesBetween
import com.yet1other.bit.database.GroupSummaries
import com.yet1other.bit.database.LinePeopleBetween
import com.yet1other.bit.database.MembersShown
import com.yet1other.bit.database.ReceiptsOf
import com.yet1other.bit.database.group.model.GroupMessageKind
import com.yet1other.bit.database.group.model.GroupMessageStatus
import com.yet1other.bit.database.group.model.GroupState
import com.yet1other.bit.domain.chat.model.ChatEntry
import com.yet1other.bit.domain.chat.model.ChatHeader
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.domain.chat.model.ChatKind
import com.yet1other.bit.domain.chat.model.ChatMessage
import com.yet1other.bit.domain.chat.model.ChatNote
import com.yet1other.bit.domain.chat.model.ChatSummary
import com.yet1other.bit.domain.chat.model.DeliveryStatus
import com.yet1other.bit.domain.chat.model.GroupEvent
import com.yet1other.bit.domain.chat.model.LastMessage
import com.yet1other.bit.domain.chat.model.MessageDetails
import com.yet1other.bit.domain.chat.model.MessageKey
import com.yet1other.bit.domain.chat.model.QuotedMessage
import com.yet1other.bit.domain.group.model.Group
import com.yet1other.bit.domain.group.model.GroupCandidate
import com.yet1other.bit.domain.group.model.GroupDelivery
import com.yet1other.bit.domain.group.model.GroupMember
import com.yet1other.bit.domain.group.model.GroupMembership
import com.yet1other.bit.domain.group.model.GroupReceipt
import com.yet1other.bit.domain.group.model.GroupSummary
import com.yet1other.bit.domain.peer.model.Avatar
import com.yet1other.bit.domain.peer.model.AvatarSeed
import com.yet1other.bit.domain.peer.model.Peer
import com.yet1other.bit.protocol.PeerCapabilities
import com.yet1other.bit.transport.PeerId
import kotlin.time.Instant

internal fun GroupSummaries.toDomain(reachable: Int): ChatSummary {
    val isAsked = membership == GroupState.INVITED
    return ChatSummary(
        id = ChatId(chat_id),
        peerCode = "",
        nearby = reachable > 0,
        // From before a removal, when this phone is asked anew: it shows again after Join.
        lastMessage =
            last_id
                ?.takeIf { !isAsked }
                ?.let { id ->
                    LastMessage(
                        key = MessageKey(id.toHex()),
                        text = last_body.orEmpty(),
                        mine = last_sender == null,
                        status = if (last_sender == null) statusOf(last_status, last_delivered, last_members) else null,
                        at = Instant.fromEpochMilliseconds(last_at ?: last_activity),
                        needsUpdate = last_kind == GroupMessageKind.UNKNOWN,
                        author =
                            last_sender?.let {
                                memberOf(
                                    it,
                                    last_sender_name,
                                    peer_nickname,
                                    peer_avatar_seed,
                                    peer_last_seen,
                                    peer_verified,
                                    peer_user_wrote,
                                )
                            },
                    )
                },
        lastActivity = Instant.fromEpochMilliseconds(last_activity),
        pinned = pinned == 1L,
        archived = archived == 1L,
        muted = muted == 1L,
        unread = unread.toInt(),
        group =
            GroupSummary(
                name,
                members.toInt(),
                invited.toInt(),
                reachable,
                membershipOf(membership),
                groupAvatarOf(group_id, avatar, name),
                inviter =
                    creator
                        ?.takeIf { isAsked }
                        ?.let {
                            memberOf(
                                it,
                                creator_name,
                                creator_nickname,
                                creator_avatar_seed,
                                creator_last_seen,
                                creator_verified,
                                creator_user_wrote,
                            )
                        },
            ),
    )
}

private fun GroupHeader.creatorPeer(): Peer? = creator?.let {
    memberOf(
        it,
        creator_name,
        creator_nickname,
        creator_avatar_seed,
        creator_last_seen,
        creator_verified,
        creator_user_wrote,
        creator_blocked,
    )
}

private fun GroupHeader.summary(reachable: Int) =
    GroupSummary(
        name,
        members.toInt(),
        invited.toInt(),
        reachable,
        membershipOf(membership),
        groupAvatarOf(group_id, avatar, name),
        inviter = if (membership == GroupState.INVITED) creatorPeer() else null,
    )

internal fun GroupHeader.toDomain(reachable: Int) =
    ChatHeader(
        id = ChatId(chat_id),
        kind = ChatKind.Group,
        nearby = reachable > 0,
        muted = muted == 1L,
        group = summary(reachable),
    )

/** The creator first, then by name. [own]: this phone; without it the list waits. */
internal fun groupOf(header: GroupHeader, members: List<MembersShown>, near: Set<PeerId>, own: Peer): Group {
    val yours = members.any { it.you && it.idx == 0L }
    val shown = members.map { row ->
        val peer =
            if (row.you) own
            else
                memberOf(
                    row.peer_id,
                    row.nickname,
                    row.peer_nickname,
                    row.peer_avatar_seed,
                    row.peer_last_seen,
                    row.peer_verified,
                    row.peer_user_wrote,
                    row.blocked,
                )
        GroupMember(
            peer,
            you = row.you,
            creator = row.idx == 0L,
            joined = row.joined,
            reachable = row.you || PeerId.of(row.peer_id) in near,
            invitationArrived = if (yours && !row.joined) row.confirmed else null,
        )
    }
    return Group(
        summary = header.summary(shown.count { it.reachable && !it.you }),
        yours = yours,
        members =
            shown.sortedWith(
                compareByDescending<GroupMember> { it.creator }
                    .thenBy { it.peer.nickname.orEmpty().lowercase() }
                    .thenBy { it.peer.id.value },
            ),
        defaultAvatar = defaultGroupAvatar(header.group_id),
        creatorWhoLeft = if (header.creator_left) header.creatorPeer() else null,
    )
}

/** As their app said in the last session. */
internal val Candidates.knowsGroups: Boolean
    get() = capabilities?.let { PeerCapabilities(it.toInt()).has(PeerCapabilities.GROUPS) } == true

internal fun Candidates.toDomain(near: Set<PeerId>, members: Set<PeerId>): GroupCandidate {
    val id = PeerId.of(peer_id)
    return GroupCandidate(
        peerOf(
            id.toDomain(),
            nickname,
            avatar_seed,
            last_seen,
            known = user_wrote == 1L,
            blocked = false,
            verified = verified,
        ),
        reachable = id in near,
        obstacle =
            when (id) {
                in members -> GroupCandidate.Obstacle.AlreadyIn
                else -> if (knowsGroups) null else GroupCandidate.Obstacle.NeedsUpdate
            },
    )
}

/** What this build can draw of the [seed] in the list, else the default of the group (ADR-055 §9). */
private fun groupAvatarOf(groupId: ByteArray, seed: Long, name: String): Avatar =
    AvatarSeed(seed.toInt()).avatarOrNull(name) ?: defaultGroupAvatar(groupId)

private fun defaultGroupAvatar(groupId: ByteArray): Avatar =
    checkNotNull(AvatarSeed(DefaultAvatar.groupSeed(groupId)).avatarOrNull(nickname = null)) {
        "the default avatar is always a shape"
    }

private fun membershipOf(state: String): GroupMembership =
    when (state) {
        GroupState.INVITED -> GroupMembership.Invited
        GroupState.MEMBER -> GroupMembership.Member
        else -> GroupMembership.Removed
    }

/** [people]: those of this line, in their order. [own]: this phone. Null: a line that says nothing to this version. */
internal fun GroupMessagesBetween.toDomain(people: List<LinePeopleBetween>, own: Peer?): ChatEntry? {
    val key = MessageKey(message_id.toHex())
    val at = Instant.fromEpochMilliseconds(sort_key)
    val author = sender?.let {
        memberOf(it, sender_name, peer_nickname, peer_avatar_seed, peer_last_seen, peer_verified, peer_user_wrote)
    }
    if (kind == GroupMessageKind.TEXT || kind == GroupMessageKind.UNKNOWN) {
        return ChatMessage(
            key = key,
            text = body,
            mine = sender == null,
            status = if (sender == null) statusOf(status, delivered, members) else null,
            at = at,
            replyTo =
                reply_to?.let { id ->
                    QuotedMessage(
                        key = MessageKey(id.toHex()),
                        text = reply_body,
                        mine = if (reply_body == null) null else reply_sender == null,
                        author =
                            reply_sender?.let {
                                memberOf(
                                    it,
                                    reply_sender_name,
                                    reply_peer_nickname,
                                    reply_peer_avatar_seed,
                                    reply_peer_last_seen,
                                    reply_peer_verified,
                                    reply_peer_user_wrote,
                                )
                            },
                    )
                },
            author = author,
            needsUpdate = kind == GroupMessageKind.UNKNOWN,
            groupDelivery = if (sender == null) GroupDelivery(delivered.toInt(), members.toInt()) else null,
        )
    }
    val what =
        when (kind) {
            GroupMessageKind.CREATED -> GroupEvent.Created(body)
            GroupMessageKind.RENAMED -> GroupEvent.Renamed(body)
            GroupMessageKind.AVATAR -> GroupEvent.AvatarChanged
            GroupMessageKind.JOINED -> GroupEvent.Joined
            GroupMessageKind.LEFT -> GroupEvent.Left
            GroupMessageKind.CALL -> GroupEvent.CallStarted
            GroupMessageKind.INVITED -> GroupEvent.Invited(people.mapNotNull { it.toPeer() ?: own })
            GroupMessageKind.REMOVED ->
                people.firstOrNull()?.let { row ->
                    (row.toPeer() ?: own)?.let { GroupEvent.Removed(it, you = row.person == null) }
                }
            else -> null
        } ?: return null
    return ChatNote.InGroup(key, at, by = author, what)
}

/** Null: this phone. */
private fun LinePeopleBetween.toPeer(): Peer? = person?.let {
    memberOf(it, name, peer_nickname, peer_avatar_seed, peer_last_seen, peer_verified, peer_user_wrote, blocked)
}

internal fun GroupDetails.toDomain(receipts: List<ReceiptsOf>) =
    MessageDetails(
        sentAt = Instant.fromEpochMilliseconds(sent_at),
        receivedAt = received_at?.let(Instant::fromEpochMilliseconds),
        receipts =
            receipts.map {
                GroupReceipt(
                    memberOf(
                        it.peer_id,
                        it.nickname,
                        it.peer_nickname,
                        it.peer_avatar_seed,
                        it.peer_last_seen,
                        it.peer_verified,
                        it.peer_user_wrote,
                        it.blocked,
                    ),
                    it.delivered,
                )
            },
    )

/**
 * A member as this phone knows them now, else under the name in the list or beside the text (ADR-055 §7). [fingerprint]
 * or its start. [blocked]: a text of somebody blocked is in no row.
 */
internal fun memberOf(
    fingerprint: ByteArray,
    listed: String?,
    announced: String?,
    seed: Long?,
    lastSeen: Long?,
    verified: Boolean,
    userWrote: Long?,
    blocked: Boolean = false,
): Peer =
    peerOf(
        id = PeerId.of(fingerprint.copyOf(PeerId.SIZE)).toDomain(),
        received = announced ?: listed,
        seed = seed,
        lastSeen = lastSeen,
        known = userWrote == 1L,
        blocked = blocked,
        verified = verified,
    )

private fun statusOf(stored: String?, delivered: Long, members: Long): DeliveryStatus =
    when {
        members > 0 && delivered >= members -> DeliveryStatus.Delivered
        // Somebody has it, so a link took it, whatever the row says yet.
        stored == GroupMessageStatus.SENT || delivered > 0 -> DeliveryStatus.Sent
        else -> DeliveryStatus.Queued
    }
