package com.yet1other.bit.data.peer

import com.yet1other.bit.common.AppDispatchers
import com.yet1other.bit.database.peer.PeerDao
import com.yet1other.bit.domain.peer.Peer
import com.yet1other.bit.domain.peer.PeerId
import com.yet1other.bit.domain.peer.PeerRepository
import com.yet1other.bit.transport.PeerId as TransportPeerId
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map

/**
 * Peers over the `peer` rows (ADR-055). The rows are read again after every write to any peer or chat, so only a
 * changed [Peer] is passed on. The mapping (the nickname, the default avatar) runs on the default dispatcher: a store
 * collects on the main thread.
 */
@Inject
internal class DefaultPeerRepository(
    private val peers: PeerDao,
    private val dispatchers: AppDispatchers,
) : PeerRepository {

    override fun peer(id: PeerId): Flow<Peer> =
        peers.peer(id.toTransport().toBytes()).map { it.toDomain(id) }.shown()

    override fun peers(ids: Set<PeerId>): Flow<Map<PeerId, Peer>> =
        peers.peers(ids.map { it.toTransport().toBytes() }).map { rows ->
            val byId = rows.associateBy { TransportPeerId.of(it.peer_id).toDomain() }
            ids.associateWith { byId[it].toDomain(it) }
        }.shown()

    private fun <T> Flow<T>.shown(): Flow<T> = distinctUntilChanged().flowOn(dispatchers.default)
}
