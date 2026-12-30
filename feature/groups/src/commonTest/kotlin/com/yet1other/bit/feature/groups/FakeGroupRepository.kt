package com.yet1other.bit.feature.groups

import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.domain.group.GroupRepository
import com.yet1other.bit.domain.group.model.CreateGroupResult
import com.yet1other.bit.domain.group.model.Group
import com.yet1other.bit.domain.group.model.GroupCandidate
import com.yet1other.bit.domain.group.model.GroupChangeResult
import com.yet1other.bit.domain.peer.model.Avatar
import com.yet1other.bit.domain.peer.model.Peer
import com.yet1other.bit.domain.peer.model.PeerId
import com.yet1other.bit.domain.storage.NotStoredException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow

/** Answers what the test sets and notes what it was asked to do. */
internal class FakeGroupRepository : GroupRepository {
    val group = MutableStateFlow<Group?>(null)
    val candidates = MutableStateFlow<List<GroupCandidate>>(emptyList())
    var created: CreateGroupResult = CreateGroupResult.Created(ChatId(9))
    var changed: GroupChangeResult = GroupChangeResult.Done
    var fails = false
    var joins = true

    /** Holds an answer to an invitation, a new group and an addition until it is completed. */
    var gate: CompletableDeferred<Unit>? = null
    var onLeave: () -> Unit = {}
    val calls = mutableListOf<String>()

    override fun group(chat: ChatId): Flow<Group?> = group

    override fun candidates(chat: ChatId?): Flow<List<GroupCandidate>> = candidates

    override suspend fun create(name: String, avatar: Avatar?, people: Set<PeerId>): CreateGroupResult {
        calls += "create $name $avatar ${people.codes()}"
        gate?.await()
        return created
    }

    override suspend fun add(chat: ChatId, people: Set<PeerId>): GroupChangeResult {
        calls += "add ${people.codes()}"
        gate?.await()
        return changed
    }

    override suspend fun remove(chat: ChatId, member: PeerId): GroupChangeResult = changed.also {
        calls += "remove ${member.code}"
    }

    override suspend fun rename(chat: ChatId, name: String): GroupChangeResult = changed.also {
        calls += "rename $name"
    }

    override suspend fun setAvatar(chat: ChatId, avatar: Avatar?): GroupChangeResult = changed.also {
        calls += "avatar $avatar"
    }

    override suspend fun sharesGroupWith(peer: PeerId): Boolean = error("not here")

    override suspend fun join(chat: ChatId): Boolean {
        answer("join")
        return joins
    }

    override suspend fun decline(chat: ChatId) = answer("decline")

    private suspend fun answer(what: String) {
        calls += what
        gate?.await()
        if (fails) throw NotStoredException(IllegalStateException())
    }

    override suspend fun leave(chat: ChatId) {
        calls += "leave ${chat.value}"
        if (fails) throw NotStoredException(IllegalStateException())
        onLeave()
    }

    private fun Set<PeerId>.codes() = map { it.code }
}

/** Somebody whose code is [code] in hex. */
internal fun peer(code: Long, nickname: String): Peer =
    PeerId(code shl 48).let {
        Peer(
            it,
            nickname,
            Avatar.Letter(color = it.colorIndex),
            verified = false,
            favorite = false,
            blocked = false,
            lastSeen = null,
            known = true,
        )
    }
