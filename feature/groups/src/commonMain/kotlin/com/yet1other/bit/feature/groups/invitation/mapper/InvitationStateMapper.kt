package com.yet1other.bit.feature.groups.invitation.mapper

import com.yet1other.bit.feature.groups.invitation.InvitationComponent
import com.yet1other.bit.feature.groups.invitation.store.InvitationStore

internal fun InvitationStore.State.toModel(): InvitationComponent.Model =
    InvitationComponent.Model(
        name = group?.summary?.name.orEmpty(),
        avatar = group?.summary?.avatar,
        members = group?.summary?.let { it.members - it.invited } ?: 0,
        inviter =
            group
                ?.members
                ?.firstOrNull { it.creator && !it.you }
                ?.peer
                ?.let { InvitationComponent.Person(it.id, it.name, it.avatar, it.verified) },
        answering = answering,
        gone = gone,
    )
