package com.yet1other.bit.data.group

import com.yet1other.bit.common.AppDispatchers
import com.yet1other.bit.data.peer.toTransport
import com.yet1other.bit.data.storage.shown
import com.yet1other.bit.data.storage.stored
import com.yet1other.bit.database.group.GroupDao
import com.yet1other.bit.domain.chat.model.ChatId
import com.yet1other.bit.domain.group.GroupRepository
import com.yet1other.bit.domain.group.model.CreateGroupResult
import com.yet1other.bit.domain.group.model.Group
import com.yet1other.bit.domain.group.model.GroupCandidate
import com.yet1other.bit.domain.group.model.GroupChangeResult
import com.yet1other.bit.domain.peer.model.Avatar
import com.yet1other.bit.domain.peer.model.AvatarSeed
import com.yet1other.bit.domain.peer.model.PeerId
import com.yet1other.bit.domain.storage.NotStoredException
import com.yet1other.bit.messaging.GroupMessaging
import com.yet1other.bit.transport.PeerId as TransportPeerId
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch

/**
 * The groups beside their chats: lists from the tables, changes through the engine of the groups (ADR-061). It keeps no
 * state.
 */
@Inject
internal class DefaultGroupRepository(
    private val groups: GroupDao,
    private val messaging: GroupMessaging,
    private val own: OwnPeer,
    private val dispatchers: AppDispatchers,
) : GroupRepository {

    /** Null also while the keys of this phone cannot be read: then it does not know which of the members it is. */
    override fun group(chat: ChatId): Flow<Group?> =
        combine(groups.header(chat.value), groups.members(chat.value), messaging.reachable, own.changes()) {
                header,
                members,
                near,
                own ->
                if (header == null || own == null) null else groupOf(header, members, near, own)
            }
            .distinctUntilChanged()
            .flowOn(dispatchers.default)
            .shown("read a group")

    /**
     * While somebody looks at it, this phone asks those in reach whose app did not know groups, or did not say, for a
     * session.
     */
    override fun candidates(chat: ChatId?): Flow<List<GroupCandidate>> = channelFlow {
        launch {
            combine(groups.candidates(), messaging.reachable) { people, near ->
                    people
                        .filterNot { it.knowsGroups }
                        .mapTo(HashSet()) { TransportPeerId.of(it.peer_id) }
                        .apply { retainAll(near) }
                }
                .distinctUntilChanged()
                .conflate()
                .collect { if (it.isNotEmpty()) messaging.meet(it) }
        }
        shownTo(chat).collect(::send)
    }
        .distinctUntilChanged()
        .flowOn(dispatchers.default)
        .shown("read who can be in a group")

    private fun shownTo(chat: ChatId?) =
        combine(
            groups.candidates(),
            chat?.let { groups.members(it.value) } ?: flowOf(emptyList()),
            messaging.reachable,
        ) { people, members, near ->
            val here = members.mapTo(HashSet()) { TransportPeerId.of(it.peer_id) }
            people
                .map { it.toDomain(near, here) }
                .sortedWith(
                    compareByDescending<GroupCandidate> { it.reachable }
                        .thenBy { it.peer.nickname.orEmpty().lowercase() }
                        .thenBy { it.peer.id.value },
                )
        }

    override suspend fun sharesGroupWith(peer: PeerId): Boolean = stored {
        groups.sharesGroupWith(peer.toTransport().toBytes())
    }

    override suspend fun create(name: String, avatar: Avatar?, members: Set<PeerId>): CreateGroupResult =
        orElse(CreateGroupResult.NotStored) { messaging.create(name, members.toTransport(), avatar?.bits()) }

    override suspend fun add(chat: ChatId, members: Set<PeerId>): GroupChangeResult = change {
        messaging.add(chat.value, members.toTransport())
    }

    override suspend fun remove(chat: ChatId, member: PeerId): GroupChangeResult = change {
        messaging.remove(chat.value, member.toTransport())
    }

    override suspend fun rename(chat: ChatId, name: String): GroupChangeResult = change {
        messaging.rename(chat.value, name)
    }

    override suspend fun setAvatar(chat: ChatId, avatar: Avatar?): GroupChangeResult = change {
        messaging.setAvatar(chat.value, avatar?.bits())
    }

    override suspend fun join(chat: ChatId): Boolean = stored { messaging.join(chat.value) }

    override suspend fun decline(chat: ChatId) = stored { messaging.leave(chat.value) }

    override suspend fun leave(chat: ChatId) = stored { messaging.leave(chat.value) }

    private suspend fun change(call: suspend () -> GroupChangeResult) = orElse(GroupChangeResult.NotStored, call)

    private suspend fun <T> orElse(refused: T, call: suspend () -> T): T =
        try {
            stored(call)
        } catch (_: NotStoredException) {
            refused
        }

    private fun Avatar.bits(): Int = AvatarSeed.of(this).bits

    private fun Set<PeerId>.toTransport(): Set<TransportPeerId> = mapTo(HashSet()) { it.toTransport() }
}
