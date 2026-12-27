package com.yet1other.bit.data.group

import com.yet1other.bit.common.AppDispatchers
import com.yet1other.bit.data.peer.toTransport
import com.yet1other.bit.data.storage.shown
import com.yet1other.bit.data.storage.stored
import com.yet1other.bit.database.group.GroupDao
import com.yet1other.bit.domain.chat.ChatId
import com.yet1other.bit.domain.group.CreateGroupResult
import com.yet1other.bit.domain.group.Group
import com.yet1other.bit.domain.group.GroupCandidate
import com.yet1other.bit.domain.group.GroupChangeResult
import com.yet1other.bit.domain.group.GroupRepository
import com.yet1other.bit.domain.peer.PeerId
import com.yet1other.bit.domain.storage.NotStoredException
import com.yet1other.bit.messaging.GroupMessaging
import com.yet1other.bit.transport.PeerId as TransportPeerId
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn

/** The groups beside their chats: lists from the tables, changes through the engine of the groups (ADR-061). It keeps no state. */
@Inject
internal class DefaultGroupRepository(
    private val groups: GroupDao,
    private val messaging: GroupMessaging,
    private val own: OwnPeer,
    private val dispatchers: AppDispatchers,
) : GroupRepository {

    /** Null also while the keys of this phone cannot be read: then it does not know which of the members it is. */
    override fun group(chat: ChatId): Flow<Group?> =
        combine(groups.header(chat.value), groups.members(chat.value), messaging.reachable, own.changes()) { header, members, near, own ->
            if (header == null || own == null) null else groupOf(header, members, near, own)
        }.distinctUntilChanged().flowOn(dispatchers.default).shown("read a group")

    override fun candidates(chat: ChatId?): Flow<List<GroupCandidate>> = combine(
        groups.candidates(), chat?.let { groups.members(it.value) } ?: flowOf(emptyList()), messaging.reachable, messaging.able,
    ) { people, members, near, able ->
        val here = members.mapTo(HashSet()) { TransportPeerId.of(it.peer_id) }
        people.map { it.toDomain(near, able, here) }
            .sortedWith(compareByDescending<GroupCandidate> { it.reachable }.thenBy { it.peer.nickname.orEmpty().lowercase() }.thenBy { it.peer.id.value })
    }.distinctUntilChanged().flowOn(dispatchers.default).shown("read who can be in a group")

    override suspend fun create(name: String, members: Set<PeerId>): CreateGroupResult =
        orElse(CreateGroupResult.NotStored) { messaging.create(name, members.toTransport()) }

    override suspend fun add(chat: ChatId, members: Set<PeerId>): GroupChangeResult = change { messaging.add(chat.value, members.toTransport()) }

    override suspend fun remove(chat: ChatId, member: PeerId): GroupChangeResult = change { messaging.remove(chat.value, member.toTransport()) }

    override suspend fun rename(chat: ChatId, name: String): GroupChangeResult = change { messaging.rename(chat.value, name) }

    override suspend fun join(chat: ChatId): Boolean = stored { messaging.join(chat.value) }

    override suspend fun decline(chat: ChatId) = stored { messaging.leave(chat.value) }

    override suspend fun leave(chat: ChatId) = stored { messaging.leave(chat.value) }

    private suspend fun change(call: suspend () -> GroupChangeResult) = orElse(GroupChangeResult.NotStored, call)

    private suspend fun <T> orElse(refused: T, call: suspend () -> T): T = try {
        stored(call)
    } catch (_: NotStoredException) {
        refused
    }

    private fun Set<PeerId>.toTransport(): Set<TransportPeerId> = mapTo(HashSet()) { it.toTransport() }
}
