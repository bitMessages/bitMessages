package com.yet1other.bit.feature.groups.people.mapper

import com.yet1other.bit.domain.group.model.GroupCandidate
import com.yet1other.bit.feature.groups.people.GroupPeopleComponent
import com.yet1other.bit.feature.groups.people.store.GroupPeopleStore
import com.yet1other.bit.feature.groups.person.PersonReach
import com.yet1other.bit.feature.groups.person.matches
import com.yet1other.bit.feature.groups.person.personOrder
import kotlin.time.Instant
import kotlinx.datetime.TimeZone

internal fun GroupPeopleStore.State.toModel(zone: TimeZone, now: Instant): GroupPeopleComponent.Model {
    val full = chosen.size >= room
    val shown = candidates.orEmpty().filter { it.peer.verified || it.peer.id in met || it.peer.id in chosen }
    val rows = shown.filter { it.peer.name.matches(query.trim()) }.sortedWith(Order)
    fun rows(verified: Boolean) =
        rows
            .filter { it.peer.verified == verified }
            .map { candidate ->
                val isChosen = candidate.peer.id in chosen
                GroupPeopleComponent.Person(
                    id = candidate.peer.id,
                    name = candidate.peer.name,
                    avatar = candidate.peer.avatar,
                    verified = verified,
                    reach = PersonReach.of(candidate.peer, candidate.reachable, zone, now),
                    chosen = isChosen,
                    needsUpdate = candidate.obstacle == GroupCandidate.Obstacle.NeedsUpdate,
                    enabled = candidate.obstacle == null && (isChosen || !full),
                )
            }
    val byId = shown.associateBy { it.peer.id }
    return GroupPeopleComponent.Model(
        isNew = isNew,
        query = query,
        verified = rows(verified = true),
        inArea = rows(verified = false),
        chosen =
            chosen.mapNotNull { id -> byId[id]?.let { GroupPeopleComponent.Chosen(id, it.peer.name, it.peer.avatar) } },
        max = room,
        nobody = candidates != null && shown.isEmpty(),
        canFinish = canFinish,
    )
}

private val Order = personOrder<GroupCandidate>(near = { it.reachable }, peer = { it.peer })
