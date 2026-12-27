package com.yet1other.bit.feature.chat.invitation.mapper

import com.yet1other.bit.domain.chat.ChatId
import com.yet1other.bit.domain.group.GroupMember
import com.yet1other.bit.feature.chat.invitation.InvitationComponent
import com.yet1other.bit.feature.chat.invitation.store.InvitationStore
import com.yet1other.bit.feature.chat.mapper.groupColorOf

internal fun InvitationStore.State.toModel(chat: ChatId): InvitationComponent.Model {
    val people = group?.members.orEmpty().filterNot { it.you }
    return InvitationComponent.Model(
        name = group?.summary?.name.orEmpty(),
        colorIndex = groupColorOf(chat),
        inviter = people.firstOrNull { it.creator }?.toPerson(),
        others = people.filterNot { it.creator }.map { it.toPerson() },
        members = people.size,
        answering = answering,
        gone = gone,
    )
}

private fun GroupMember.toPerson() = InvitationComponent.Person(peer.id, peer.name, peer.avatar, peer.verified, joined)
