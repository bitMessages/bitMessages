package com.yet1other.bit.mesh

import com.yet1other.bit.mesh.wire.PacketId
import com.yet1other.bit.transport.LinkId

sealed interface MeshSendResult {
    /**
     * Queued on [link] toward the peer. [packetIds]: every packet of this attempt (one unless fragmented); the attempt
     * is hop-acked when all of them are (ADR-028). [links]: every link that took the whole attempt, [link] first; one
     * when the peer has a bound link ([MeshRouter.setBound]). The hop ack of a relay has epoch 0.
     */
    data class Sent(val packetIds: List<PacketId>, val link: LinkId, val links: List<LinkId> = listOf(link)) :
        MeshSendResult

    /** No Ready link at all. Sent does not mean that a route to the peer exists: only its session knows. */
    data object NoRoute : MeshSendResult

    data object Backpressure : MeshSendResult
}
