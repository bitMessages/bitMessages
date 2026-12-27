package com.yet1other.bit.feature.groups.invite.mapper

import com.yet1other.bit.domain.group.GroupCandidate
import com.yet1other.bit.domain.group.GroupLimits
import com.yet1other.bit.domain.peer.PeerName
import com.yet1other.bit.feature.groups.ByteLimit
import com.yet1other.bit.feature.groups.invite.InviteComponent
import com.yet1other.bit.feature.groups.invite.store.InviteStore
import com.yet1other.bit.feature.groups.invite.store.canFinish

/** The repository has those in reach first; those who cannot be chosen go under all the others. */
internal fun InviteStore.State.toModel(): InviteComponent.Model {
    val full = selected.size >= room
    return InviteComponent.Model(
        name = if (isNew) InviteComponent.Name(name, left = ByteLimit.charsLeft(name, GroupLimits.MAX_NAME_BYTES)) else null,
        query = query,
        people = candidates.orEmpty().filter { it.peer.name.matches(query.trim()) }.sortedBy { it.obstacle != null }.map { it.toPerson(it.peer.id in selected, full) },
        nobody = candidates?.isEmpty() == true,
        selected = selected.size,
        max = room,
        canFinish = canFinish,
    )
}

private fun GroupCandidate.toPerson(selected: Boolean, full: Boolean) = InviteComponent.Person(
    id = peer.id,
    name = peer.name,
    avatar = peer.avatar,
    verified = peer.verified,
    reachable = reachable,
    selected = selected,
    obstacle = obstacle,
    enabled = obstacle == null && (selected || !full),
)

/** By nickname or code, the code also as the screen shows it ("#3F2A"). */
private fun PeerName.matches(needle: String): Boolean =
    needle.isEmpty() || nickname?.contains(needle, ignoreCase = true) == true ||
        code.contains(if (needle.length > 1) needle.removePrefix("#") else needle, ignoreCase = true)
