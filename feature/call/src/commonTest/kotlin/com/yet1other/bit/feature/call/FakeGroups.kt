package com.yet1other.bit.feature.call

import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.domain.group.GroupRepository
import com.yet1other.bit.domain.group.model.CreateGroupResult
import com.yet1other.bit.domain.group.model.Group
import com.yet1other.bit.domain.group.model.GroupCandidate
import com.yet1other.bit.domain.group.model.GroupChangeResult
import com.yet1other.bit.domain.group.model.GroupMember
import com.yet1other.bit.domain.group.model.GroupMembership
import com.yet1other.bit.domain.group.model.GroupSummary
import com.yet1other.bit.domain.peer.model.Avatar
import com.yet1other.bit.domain.peer.model.PeerId
import com.yet1other.bit.feature.call.FakeCallRepository.Companion.ANNA
import com.yet1other.bit.feature.call.FakeCallRepository.Companion.SAM
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

/** Every chat is the group "Hike" of Anna, Sam and you. */
internal object FakeGroups : GroupRepository {
    val YOU = PeerId(0x3333333333333333L)
    private val avatar = Avatar.Letter(color = 2)

    override fun group(chat: ChatId): Flow<Group?> =
        flowOf(
            Group(
                GroupSummary("Hike", members = 3, invited = 0, reachable = 2, GroupMembership.Member, avatar),
                yours = false,
                members =
                    listOf(ANNA, SAM, YOU).map {
                        GroupMember(FakePeers.of(it), you = it == YOU, creator = it == ANNA, joined = true, true)
                    },
                defaultAvatar = avatar,
            ),
        )

    override fun candidates(chat: ChatId?): Flow<List<GroupCandidate>> = error("not here")

    override suspend fun sharesGroupWith(peer: PeerId): Boolean = error("not here")

    override suspend fun create(name: String, avatar: Avatar?, members: Set<PeerId>): CreateGroupResult =
        error("not here")

    override suspend fun add(chat: ChatId, members: Set<PeerId>): GroupChangeResult = error("not here")

    override suspend fun remove(chat: ChatId, member: PeerId): GroupChangeResult = error("not here")

    override suspend fun rename(chat: ChatId, name: String): GroupChangeResult = error("not here")

    override suspend fun setAvatar(chat: ChatId, avatar: Avatar?): GroupChangeResult = error("not here")

    override suspend fun join(chat: ChatId): Boolean = error("not here")

    override suspend fun decline(chat: ChatId) = error("not here")

    override suspend fun leave(chat: ChatId) = error("not here")
}
