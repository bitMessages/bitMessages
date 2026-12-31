package com.yet1other.bit.messaging

import com.yet1other.bit.transport.PeerId

/** Whom this phone blocks (ADR-060). */
interface PeerBlocks {
    /**
     * From now on nothing private of [peer] is stored or acked and nothing goes to it; what waits for it is cancelled,
     * files on their way too. It is not told. Blocked already: nothing changes. False when it was not stored, or [peer]
     * is this phone: then it is not blocked.
     */
    suspend fun block(peer: PeerId): Boolean

    /** What the block cancelled does not start again. False when it was not stored: then [peer] is still blocked. */
    suspend fun unblock(peer: PeerId): Boolean
}
