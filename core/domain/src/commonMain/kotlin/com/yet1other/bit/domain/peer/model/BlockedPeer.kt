package com.yet1other.bit.domain.peer.model

import kotlin.time.Instant

data class BlockedPeer(val peer: Peer, val since: Instant) {
    /** As [Peer.toString]: logs may print it. */
    override fun toString(): String = "BlockedPeer(***)"
}
