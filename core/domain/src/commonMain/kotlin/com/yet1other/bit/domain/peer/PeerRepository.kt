package com.yet1other.bit.domain.peer

import com.yet1other.bit.domain.peer.model.Peer
import com.yet1other.bit.domain.peer.model.PeerId
import kotlinx.coroutines.flow.Flow

interface PeerRepository {
    /** The peer now and after every change. Somebody this phone knows nothing about has a name of the code alone. */
    fun peer(id: PeerId): Flow<Peer>

    /** One entry for each of [ids]. */
    fun peers(ids: Set<PeerId>): Flow<Map<PeerId, Peer>>
}
