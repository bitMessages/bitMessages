package com.yet1other.bit.feature.call

import com.yet1other.bit.domain.peer.PeerRepository
import com.yet1other.bit.domain.peer.model.Avatar
import com.yet1other.bit.domain.peer.model.Peer
import com.yet1other.bit.domain.peer.model.PeerId
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

/** Everybody has the nickname Sam. */
internal object FakePeers : PeerRepository {
    override fun peer(id: PeerId): Flow<Peer> =
        flowOf(
            Peer(
                id = id,
                nickname = "Sam",
                avatar = Avatar.Letter(color = 1),
                verified = false,
                favorite = false,
                blocked = false,
                lastSeen = null,
                known = true,
            ),
        )

    override fun peers(ids: Set<PeerId>): Flow<Map<PeerId, Peer>> = error("not here")
}
