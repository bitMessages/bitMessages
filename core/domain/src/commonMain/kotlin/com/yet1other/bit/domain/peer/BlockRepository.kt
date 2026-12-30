package com.yet1other.bit.domain.peer

import com.yet1other.bit.domain.peer.model.BlockedPeer
import com.yet1other.bit.domain.peer.model.Peer
import com.yet1other.bit.domain.peer.model.PeerId
import kotlinx.coroutines.flow.Flow

/**
 * Whom this phone blocks (ADR-060): nothing private from them is stored or answered, and what they wrote in the Live
 * area is not shown. They are not told. [Peer.blocked] says the same of one person.
 */
interface BlockRepository {
    /** The newest block first. */
    val blocked: Flow<List<BlockedPeer>>

    /**
     * Also cancels what waits for them. Blocking somebody twice changes nothing. False when it could not be stored:
     * then they are not blocked.
     */
    suspend fun block(id: PeerId): Boolean

    /** What was here before is shown again. False when it could not be stored: then they are still blocked. */
    suspend fun unblock(id: PeerId): Boolean
}
