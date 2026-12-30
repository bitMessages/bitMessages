package com.yet1other.bit.data.peer

import com.yet1other.bit.common.AppDispatchers
import com.yet1other.bit.data.storage.shown
import com.yet1other.bit.database.block.BlockDao
import com.yet1other.bit.database.peer.PeerDao
import com.yet1other.bit.domain.peer.PeerRepository
import com.yet1other.bit.domain.peer.model.Peer
import com.yet1other.bit.domain.peer.model.PeerId
import com.yet1other.bit.transport.PeerId as TransportPeerId
import dev.zacsweers.metro.Inject
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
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
    private val blocks: BlockDao,
    private val dispatchers: AppDispatchers,
) : PeerRepository {

    override fun peer(id: PeerId): Flow<Peer> =
        combine(peers.peer(id.toTransport().toBytes()), blocked()) { row, blocked -> row.toDomain(id, id in blocked) }
            .toShow()

    override fun peers(ids: Set<PeerId>): Flow<Map<PeerId, Peer>> =
        combine(peers.peers(ids.map { it.toTransport().toBytes() }), blocked()) { rows, blocked ->
                val byId = rows.associateBy { TransportPeerId.of(it.peer_id).toDomain() }
                ids.associateWith { byId[it].toDomain(it, it in blocked) }
            }
            .toShow()

    /** Also those without a row: an author of the Live area. */
    private fun blocked(): Flow<Set<PeerId>> =
        blocks.blockedIds().map { ids -> ids.mapTo(HashSet()) { TransportPeerId.of(it).toDomain() } }

    private fun <T> Flow<T>.toShow(): Flow<T> = distinctUntilChanged().flowOn(dispatchers.default).shown("read a peer")
}
