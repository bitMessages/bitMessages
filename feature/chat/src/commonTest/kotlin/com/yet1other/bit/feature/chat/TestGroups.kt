package com.yet1other.bit.feature.chat

import com.yet1other.bit.domain.chat.ChatId
import com.yet1other.bit.domain.group.CreateGroupResult
import com.yet1other.bit.domain.group.Group
import com.yet1other.bit.domain.group.GroupCandidate
import com.yet1other.bit.domain.group.GroupChangeResult
import com.yet1other.bit.domain.group.GroupRepository
import com.yet1other.bit.domain.peer.Avatar
import com.yet1other.bit.domain.peer.PeerId
import com.yet1other.bit.domain.storage.NotStoredException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.emptyFlow

/** The invitation of one group. [onAnswer] does what the core does with the chat when an answer is stored. */
internal class TestGroups(private val onAnswer: (joined: Boolean) -> Unit = {}) : GroupRepository {
    val group = MutableStateFlow<Group?>(null)
    var joins = true
    var fails = false
    var gate: CompletableDeferred<Unit>? = null
    val answers = mutableListOf<String>()

    override fun group(chat: ChatId): Flow<Group?> = group

    override suspend fun join(chat: ChatId): Boolean {
        answer("join")
        if (joins) onAnswer(true)
        return joins
    }

    override suspend fun decline(chat: ChatId) {
        answer("decline")
        onAnswer(false)
    }

    private suspend fun answer(what: String) {
        answers += what
        gate?.await()
        if (fails) throw NotStoredException(IllegalStateException())
    }

    override fun candidates(chat: ChatId?): Flow<List<GroupCandidate>> = emptyFlow()
    override suspend fun create(name: String, avatar: Avatar?, members: Set<PeerId>): CreateGroupResult = CreateGroupResult.Invalid
    override suspend fun add(chat: ChatId, members: Set<PeerId>) = GroupChangeResult.NotAllowed
    override suspend fun remove(chat: ChatId, member: PeerId) = GroupChangeResult.NotAllowed
    override suspend fun rename(chat: ChatId, name: String) = GroupChangeResult.NotAllowed
    override suspend fun setAvatar(chat: ChatId, avatar: Avatar?) = GroupChangeResult.NotAllowed
    override suspend fun sharesGroupWith(peer: PeerId): Boolean = false
    override suspend fun leave(chat: ChatId) = Unit
}
