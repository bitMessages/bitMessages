package com.yet1other.bit.mesh

import com.yet1other.bit.mesh.wire.Announce
import com.yet1other.bit.mesh.wire.LiveMessage
import com.yet1other.bit.mesh.wire.PacketId
import com.yet1other.bit.transport.LinkId
import com.yet1other.bit.transport.PeerId

/** A verified broadcast (see [MeshRouter.broadcasts]). */
sealed interface ReceivedBroadcast {
    val sender: PeerId
    val packetId: PacketId

    /**
     * The hop count as received. Not authenticated: `ttl` is outside the signature (relays change it, ADR-032), so any
     * phone in range can present a packet with any hop count, and a relay could raise the initial TTL. 0 means "nearby"
     * only as a hint, never as a security signal (not for verification, not for trust).
     */
    val hops: Int
    val ingress: LinkId
    val sentAtEpochMs: Long

    /** [announce]'s keys name [sender] and its signing key signed the packet. */
    data class AnnounceReceived(
        override val sender: PeerId,
        override val packetId: PacketId,
        override val hops: Int,
        override val ingress: LinkId,
        override val sentAtEpochMs: Long,
        val announce: Announce,
    ) : ReceivedBroadcast

    /** Signed by the signing key of [author], the latest ANNOUNCE this router verified from [sender]. */
    data class LiveReceived(
        override val sender: PeerId,
        override val packetId: PacketId,
        override val hops: Int,
        override val ingress: LinkId,
        override val sentAtEpochMs: Long,
        val message: LiveMessage,
        val author: Announce,
    ) : ReceivedBroadcast
}
