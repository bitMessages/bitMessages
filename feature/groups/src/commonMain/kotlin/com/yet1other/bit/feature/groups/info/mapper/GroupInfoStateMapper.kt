package com.yet1other.bit.feature.groups.info.mapper

import com.yet1other.bit.domain.group.GroupLimits
import com.yet1other.bit.domain.group.model.GroupMember
import com.yet1other.bit.feature.groups.info.GroupInfoComponent.Member
import com.yet1other.bit.feature.groups.info.GroupInfoComponent.Model
import com.yet1other.bit.feature.groups.info.store.GroupInfoStore
import com.yet1other.bit.feature.groups.person.PersonReach
import kotlin.time.Instant
import kotlinx.datetime.TimeZone

internal fun GroupInfoStore.State.toModel(zone: TimeZone, now: Instant): Model {
    val summary = group?.summary
    val [you, others] = group?.members.orEmpty().partition { it.you }
    val [joined, invited] = others.partition { it.joined }
    val [near, far] = joined.partition { it.reachable }
    fun List<GroupMember>.rows() = map { it.toRow(zone, now) }
    return Model(
        name = summary?.name.orEmpty(),
        avatar = summary?.avatar,
        members = summary?.let { it.members - it.invited } ?: 0,
        muted = muted,
        yours = group?.yours == true,
        full = (summary?.members ?: 0) >= GroupLimits.MAX_MEMBERS,
        creatorWhoLeft = group?.creatorWhoLeft?.name,
        invited = invited.rows(),
        you = you.rows().firstOrNull(),
        inArea = near.rows(),
        outOfRange = far.rows(),
    )
}

private fun GroupMember.toRow(zone: TimeZone, now: Instant) =
    Member(
        id = peer.id,
        name = peer.name,
        avatar = peer.avatar,
        // Blocked wins, as in the profile.
        verified = peer.verified && !peer.blocked,
        blocked = peer.blocked,
        creator = creator,
        state =
            if (joined) Member.State.Joined(PersonReach.of(peer, reachable && !you, zone, now))
            else Member.State.Invited(invitationArrived),
    )
