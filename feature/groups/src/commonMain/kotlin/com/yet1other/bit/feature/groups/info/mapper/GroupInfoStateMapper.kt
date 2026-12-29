package com.yet1other.bit.feature.groups.info.mapper

import com.yet1other.bit.domain.chat.ChatId
import com.yet1other.bit.domain.group.GroupLimits
import com.yet1other.bit.feature.groups.info.GroupInfoComponent.Member
import com.yet1other.bit.feature.groups.info.GroupInfoComponent.Model
import com.yet1other.bit.feature.groups.info.store.GroupInfoStore

internal fun GroupInfoStore.State.toModel(chat: ChatId): Model {
    val summary = group?.summary
    return Model(
        name = summary?.name.orEmpty(),
        colorIndex = chat.value.mod(8),
        members = summary?.members ?: 0,
        reachable = summary?.reachable ?: 0,
        muted = muted,
        yours = group?.yours == true,
        full = (summary?.members ?: 0) >= GroupLimits.MAX_MEMBERS,
        people = group?.members.orEmpty().map {
            Member(
                id = it.peer.id,
                name = it.peer.name,
                avatar = it.peer.avatar,
                // Blocked wins, as in the profile.
                verified = it.peer.verified && !it.peer.blocked,
                blocked = it.peer.blocked,
                you = it.you,
                creator = it.creator,
                joined = it.joined,
                reachable = it.reachable && !it.you,
            )
        },
    )
}
